package ng.servicehub.backend.payment;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import com.mongodb.MongoException;
import ng.servicehub.backend.audit.AuditLog;
import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import ng.servicehub.backend.notification.Notifications;
import ng.servicehub.backend.notification.OutboxEvent;
import ng.servicehub.backend.payment.PaymentProvider.RefundRequest;
import ng.servicehub.backend.payment.PaymentProvider.RefundResult;
import ng.servicehub.backend.payment.PaymentRecords.PaymentOrder;
import ng.servicehub.backend.payment.PaymentRecords.RefundRecord;
import ng.servicehub.backend.payment.PaymentRecords.RequestConnection;
import ng.servicehub.backend.request.ServiceRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Giving the connection fee back, through the same PaymentProvider.
 *
 * Rules:
 * <ul>
 *   <li>One refund per order (refunds._id = orderId), for at most the amount paid.</li>
 *   <li>The refund reference is fixed once and reused on every retry, so the
 *       gateway can never refund twice.</li>
 *   <li>Nothing is shown as "refunded" until the gateway says "processed".
 *       A failed call leaves the refund "failed" (staff can retry); a pending
 *       one stays "processing" until a later check confirms it.</li>
 *   <li>When it is confirmed, in one transaction: the order and request become
 *       refunded, chat and contacts are switched off, the support case closes,
 *       and the customer is emailed.</li>
 * </ul>
 */
@Service
public class RefundService {

	private static final Logger log = LoggerFactory.getLogger(RefundService.class);
	private static final FindAndModifyOptions RETURN_NEW = FindAndModifyOptions.options().returnNew(true);

	private final MongoTemplate mongo;
	private final PaymentProvider provider;
	private final Notifications notifications;
	private final AuditLog audit;
	private final TransactionTemplate tx;
	private final Clock clock;

	public RefundService(MongoTemplate mongo, PaymentProvider provider, Notifications notifications, AuditLog audit,
			MongoTransactionManager transactions, Clock clock) {
		this.mongo = mongo;
		this.provider = provider;
		this.notifications = notifications;
		this.audit = audit;
		this.tx = new TransactionTemplate(transactions);
		this.clock = clock;
	}

	/** Starts (or retries) the refund for this order. Safe to call any number of times. */
	public RefundRecord refund(String orderId, String caseId, String staffAccountId, String reason) {
		PaymentOrder order = mongo.findById(orderId, PaymentOrder.class);
		if (order == null) throw new ApiException(ErrorCode.NOT_FOUND, "Payment not found.");
		RefundRecord existing = mongo.findById(orderId, RefundRecord.class);
		if (existing != null && RefundRecord.PROCESSED.equals(existing.status())) return existing;
		if (existing != null && RefundRecord.PROCESSING.equals(existing.status())) return check(orderId, staffAccountId);
		if (existing == null && !List.of(PaymentOrder.CONFIRMED, PaymentOrder.REFUND_PENDING).contains(order.status())) {
			throw new ApiException(ErrorCode.PAYMENT_NOT_ALLOWED, "Only a confirmed payment can be refunded.");
		}

		Instant now = clock.instant();
		// Never more than was actually paid (the verified amount from the gateway).
		long refundable = Math.min(order.amountKobo(), capturedKobo(order));
		mongo.upsert(Query.query(Criteria.where("_id").is(orderId)), new Update()
				.setOnInsert("requestId", order.requestId()).setOnInsert("transactionId", order.transactionId())
				.setOnInsert("amountKobo", refundable).setOnInsert("currency", order.currency())
				.setOnInsert("reference", "RF-" + UUID.randomUUID()).setOnInsert("status", RefundRecord.REQUESTED)
				.setOnInsert("attempts", 0).setOnInsert("requestedBy", staffAccountId).setOnInsert("createdAt", now),
				RefundRecord.class);

		// Claim it: only one caller at a time sends it to the gateway.
		Update claim = new Update().set("status", RefundRecord.PROCESSING).inc("attempts", 1).set("updatedAt", now).unset("lastError");
		if (caseId != null) claim.set("caseId", caseId);
		RefundRecord claimed = mongo.findAndModify(Query.query(Criteria.where("_id").is(orderId).and("status").in(RefundRecord.REQUESTED, RefundRecord.FAILED)),
				claim, RETURN_NEW, RefundRecord.class);
		if (claimed == null) return mongo.findById(orderId, RefundRecord.class);
		audit.record(staffAccountId, "refund.requested", "order", orderId, Map.of("attempt", String.valueOf(claimed.attempts()), "reference", claimed.reference()));

		RefundResult result;
		try {
			result = provider.refund(new RefundRequest(claimed.transactionId(), claimed.reference(), claimed.amountKobo(),
					reason == null || reason.isBlank() ? "Service Hub connection fee refund" : reason));
		}
		catch (RuntimeException ex) {
			return fail(orderId, staffAccountId, ex.getMessage());
		}
		return apply(orderId, staffAccountId, result.status());
	}

	/** For a refund still "processing": ask the gateway again. */
	public RefundRecord check(String orderId, String staffAccountId) {
		RefundRecord current = mongo.findById(orderId, RefundRecord.class);
		if (current == null) throw new ApiException(ErrorCode.NOT_FOUND, "No refund for this payment.");
		if (!RefundRecord.PROCESSING.equals(current.status())) return current;
		RefundResult result;
		try {
			result = provider.refundStatus(current.reference());
		}
		catch (RuntimeException ex) {
			return current; // could not ask; nothing changes
		}
		return apply(orderId, staffAccountId, result.status());
	}

	private RefundRecord apply(String orderId, String staffAccountId, String gatewayStatus) {
		return switch (gatewayStatus) {
			case RefundResult.PROCESSED -> complete(orderId, staffAccountId);
			case RefundResult.FAILED -> fail(orderId, staffAccountId, "The gateway reported the refund as failed");
			default -> mongo.findById(orderId, RefundRecord.class); // still pending: stays "processing"
		};
	}

	private RefundRecord fail(String orderId, String staffAccountId, String why) {
		String reason = why == null ? "unknown error" : why.length() > 300 ? why.substring(0, 300) : why;
		RefundRecord failed = mongo.findAndModify(Query.query(Criteria.where("_id").is(orderId).and("status").is(RefundRecord.PROCESSING)),
				new Update().set("status", RefundRecord.FAILED).set("lastError", reason).set("updatedAt", clock.instant()), RETURN_NEW, RefundRecord.class);
		if (failed != null && failed.caseId() != null) {
			mongo.updateFirst(Query.query(Criteria.where("_id").is(failed.caseId())), new Update().set("status", "refund_failed").set("updatedAt", clock.instant()),
					"support_cases");
		}
		audit.record(staffAccountId, "refund.failed", "order", orderId, Map.of("error", reason));
		log.warn("Refund for order {} failed: {}", orderId, reason);
		return mongo.findById(orderId, RefundRecord.class);
	}

	/** The gateway confirmed: everything that depends on it changes together. */
	private RefundRecord complete(String orderId, String staffAccountId) {
		inTransaction(() -> {
			Instant now = clock.instant();
			RefundRecord done = mongo.findAndModify(Query.query(Criteria.where("_id").is(orderId).and("status").is(RefundRecord.PROCESSING)),
					new Update().set("status", RefundRecord.PROCESSED).set("processedAt", now).set("updatedAt", now), RETURN_NEW, RefundRecord.class);
			if (done == null) return null; // already completed by another call
			mongo.updateFirst(Query.query(Criteria.where("_id").is(orderId).and("status").in(PaymentOrder.CONFIRMED, PaymentOrder.REFUND_PENDING)),
					new Update().set("status", PaymentOrder.REFUNDED).set("updatedAt", now), PaymentOrder.class);
			// A cancelled request stays "cancelled"; a disputed or connected one becomes "refunded".
			mongo.updateFirst(Query.query(Criteria.where("_id").is(done.requestId()).and("status").in(ServiceRequest.CONNECTED, "refund_required")),
					new Update().set("status", "refunded").set("updatedAt", now), ServiceRequest.class);
			// Contacts already seen can't be "unseen", but chat and contact access stop now.
			mongo.updateFirst(Query.query(Criteria.where("_id").is(done.requestId())), new Update().set("communicationEnabled", false).set("disabledAt", now),
					RequestConnection.class);
			if (done.caseId() != null) {
				mongo.updateFirst(Query.query(Criteria.where("_id").is(done.caseId())), new Update().set("status", "refunded").set("updatedAt", now), "support_cases");
			}
			PaymentOrder order = mongo.findById(orderId, PaymentOrder.class);
			notifications.enqueue(OutboxEvent.REFUNDED, "refunded:" + orderId, order.customerAccountId(),
					Map.of("requestId", done.requestId(), "amountKobo", String.valueOf(done.amountKobo())));
			audit.record(staffAccountId, "refund.processed", "order", orderId, Map.of("reference", done.reference(), "amountKobo", String.valueOf(done.amountKobo())));
			return null;
		});
		return mongo.findById(orderId, RefundRecord.class);
	}

	private long capturedKobo(PaymentOrder order) {
		var paid = mongo.findById(order.provider() + ":" + order.transactionId(), PaymentRecords.PaymentTransaction.class);
		return paid == null ? 0 : paid.amountKobo();
	}

	private <T> T inTransaction(Supplier<T> work) {
		for (int attempt = 1; ; attempt++) {
			try {
				return tx.execute(status -> work.get());
			}
			catch (RuntimeException ex) {
				if (attempt < 5 && isTransient(ex)) continue;
				throw ex;
			}
		}
	}

	private static boolean isTransient(Throwable error) {
		for (Throwable t = error; t != null; t = t.getCause()) {
			if (t instanceof MongoException m && (m.hasErrorLabel(MongoException.TRANSIENT_TRANSACTION_ERROR_LABEL) || m.getCode() == 112)) return true;
		}
		return false;
	}
}
