package ng.servicehub.backend.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import com.mongodb.MongoException;
import ng.servicehub.backend.audit.AuditLog;
import ng.servicehub.backend.conversation.ConnectionAccess;
import ng.servicehub.backend.conversation.ConnectionAccess.Participant;
import ng.servicehub.backend.conversation.RequestMessage;
import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import ng.servicehub.backend.notification.Notifications;
import ng.servicehub.backend.notification.OutboxEvent;
import ng.servicehub.backend.payment.PaymentRecords.PaymentOrder;
import ng.servicehub.backend.payment.PaymentRecords.RefundRecord;
import ng.servicehub.backend.payment.RefundService;
import ng.servicehub.backend.request.ServiceRequest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.annotation.Id;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * "The artisan never got back to me": the customer asks for a review of a
 * paid connection, support staff look at the evidence and decide.
 *
 * Policy (also shown in the app): if the artisan does not engage after you
 * paid, you can ask for a review. Staff see how long it has been since you
 * connected and whether the artisan sent any message. While the review is
 * open, chat stays available so the two of you can still sort it out.
 * Decisions: refund (through the payment gateway, see RefundService) or no
 * refund (the request goes back to "connected").
 */
@Service
public class SupportService {

	/** One per request (unique index on requestId). */
	@Document("support_cases")
	public record SupportCase(@Id String id, String requestId, String orderId, String customerAccountId, String providerOwnerAccountId,
			String reason, long hoursSinceConnected, long artisanMessages, String status, String decisionNote, String decidedBy,
			Instant createdAt, Instant updatedAt) {
		public static final String OPEN = "open";
		public static final String NO_REFUND = "resolved_no_refund";
		public static final String REFUND_PROCESSING = "refund_processing";
		public static final String REFUND_FAILED = "refund_failed";
		public static final String REFUNDED = "refunded";
	}

	/** What the customer and artisan see. reason is the customer's own words. */
	public record CaseView(String id, String requestId, String status, String reason, String decisionNote, String refundStatus,
			Instant createdAt, Instant updatedAt) {
	}

	/** What staff see: the case plus the evidence and the refund. */
	public record StaffCaseView(String id, String requestId, String orderId, String status, String reason, long hoursSinceConnected,
			long artisanMessages, String decisionNote, RefundRecord refund, Instant createdAt) {
	}

	private static final FindAndModifyOptions RETURN_NEW = FindAndModifyOptions.options().returnNew(true);

	private final MongoTemplate mongo;
	private final ConnectionAccess access;
	private final RefundService refunds;
	private final Notifications notifications;
	private final AuditLog audit;
	private final TransactionTemplate tx;
	private final Clock clock;

	public SupportService(MongoTemplate mongo, ConnectionAccess access, RefundService refunds, Notifications notifications, AuditLog audit,
			MongoTransactionManager transactions, Clock clock) {
		this.mongo = mongo;
		this.access = access;
		this.refunds = refunds;
		this.notifications = notifications;
		this.audit = audit;
		this.tx = new TransactionTemplate(transactions);
		this.clock = clock;
	}

	// ----- customer ---------------------------------------------------------------

	/** Opens a review. Asking again returns the same case. */
	public CaseView open(String requestId, String customerId, String reason) {
		String text = reason == null ? "" : reason.strip();
		if (text.length() < 10 || text.length() > 1000) throw ApiException.field("reason", "Explain what happened in 10 to 1,000 characters.");
		Participant p = access.require(requestId, customerId); // paid pair only
		if (p.isProvider()) throw new ApiException(ErrorCode.FORBIDDEN, "Only the customer can ask for a review of the fee.");

		SupportCase existing = byRequest(requestId);
		if (existing != null) return view(existing);
		if (!ServiceRequest.CONNECTED.equals(p.request().status())) {
			throw new ApiException(ErrorCode.REQUEST_STATE_CONFLICT, "A review can only be opened for a connected request.");
		}
		PaymentOrder order = mongo.findOne(Query.query(Criteria.where("requestId").is(requestId).and("status").is(PaymentOrder.CONFIRMED)), PaymentOrder.class);
		if (order == null) throw new ApiException(ErrorCode.REQUEST_STATE_CONFLICT, "There is no confirmed payment for this request.");

		Instant now = clock.instant();
		long artisanMessages = mongo.count(Query.query(Criteria.where("requestId").is(requestId).and("senderRole").is("provider")), RequestMessage.class);
		long hours = Duration.between(p.connection().grantedAt(), now).toHours();
		SupportCase created = new SupportCase(UUID.randomUUID().toString(), requestId, order.id(), customerId, p.connection().providerOwnerAccountId(),
				text, hours, artisanMessages, SupportCase.OPEN, null, null, now, now);
		try {
			inTransaction(() -> {
				mongo.insert(created);
				mongo.updateFirst(Query.query(Criteria.where("_id").is(requestId).and("status").is(ServiceRequest.CONNECTED)),
						new Update().set("status", "refund_required").set("updatedAt", now), ServiceRequest.class);
				notifications.enqueue(OutboxEvent.SUPPORT_CASE, "support-case:" + created.id(), OutboxEvent.SUPPORT_MAILBOX,
						Map.of("caseId", created.id(), "requestId", requestId, "hours", String.valueOf(hours), "artisanMessages", String.valueOf(artisanMessages)));
				audit.record(customerId, "support.opened", "request", requestId, Map.of("caseId", created.id()));
				return null;
			});
		}
		catch (DuplicateKeyException sameMoment) {
			// two clicks at once: the unique index kept one case
		}
		return view(byRequest(requestId));
	}

	/** The review's status, for the request's customer or artisan (also after a refund closed the chat). */
	public CaseView status(String requestId, String accountId) {
		ServiceRequest request = mongo.findById(requestId, ServiceRequest.class);
		boolean party = request != null && (accountId.equals(request.customerAccountId()) || accountId.equals(request.providerOwnerAccountId()));
		SupportCase found = party ? byRequest(requestId) : null;
		if (found == null) throw new ApiException(ErrorCode.NOT_FOUND, "No review for this request.");
		return view(found);
	}

	// ----- staff ------------------------------------------------------------------

	public record StaffQueue(List<StaffCaseView> cases, List<PaymentOrder> refundsDue) {
	}

	/** Open and unfinished cases first, plus payments that arrived after a cancellation. */
	public StaffQueue queue() {
		List<StaffCaseView> cases = mongo.find(new Query().with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(200), SupportCase.class)
				.stream().map(this::staffView).toList();
		List<PaymentOrder> due = mongo.find(Query.query(Criteria.where("status").is(PaymentOrder.REFUND_PENDING)), PaymentOrder.class);
		return new StaffQueue(cases, due);
	}

	/** decision: "refund" or "no_refund". Repeating a decision is harmless. */
	public StaffCaseView decide(String caseId, String decision, String note, String staffId) {
		SupportCase found = mongo.findById(caseId, SupportCase.class);
		if (found == null) throw new ApiException(ErrorCode.NOT_FOUND, "Case not found.");
		String cleanNote = note == null ? null : note.strip();
		Instant now = clock.instant();

		if ("no_refund".equals(decision)) {
			if (SupportCase.NO_REFUND.equals(found.status())) return staffView(found);
			if (!SupportCase.OPEN.equals(found.status())) throw new ApiException(ErrorCode.REQUEST_STATE_CONFLICT, "This case is already being refunded.");
			inTransaction(() -> {
				SupportCase closed = mongo.findAndModify(Query.query(Criteria.where("_id").is(caseId).and("status").is(SupportCase.OPEN)),
						new Update().set("status", SupportCase.NO_REFUND).set("decisionNote", cleanNote).set("decidedBy", staffId).set("updatedAt", now),
						RETURN_NEW, SupportCase.class);
				if (closed == null) return null;
				mongo.updateFirst(Query.query(Criteria.where("_id").is(found.requestId()).and("status").is("refund_required")),
						new Update().set("status", ServiceRequest.CONNECTED).set("updatedAt", now), ServiceRequest.class);
				notifications.enqueue(OutboxEvent.SUPPORT_DECISION, "support-decision:" + caseId, found.customerAccountId(),
						Map.of("requestId", found.requestId(), "note", cleanNote == null ? "" : cleanNote));
				audit.record(staffId, "support.no_refund", "support_case", caseId, Map.of());
				return null;
			});
			return staffView(mongo.findById(caseId, SupportCase.class));
		}
		if (!"refund".equals(decision)) throw ApiException.field("decision", "Choose refund or no_refund.");
		if (SupportCase.NO_REFUND.equals(found.status())) throw new ApiException(ErrorCode.REQUEST_STATE_CONFLICT, "This case was closed without a refund.");
		mongo.updateFirst(Query.query(Criteria.where("_id").is(caseId).and("status").in(SupportCase.OPEN, SupportCase.REFUND_FAILED)),
				new Update().set("status", SupportCase.REFUND_PROCESSING).set("decisionNote", cleanNote).set("decidedBy", staffId).set("updatedAt", now),
				SupportCase.class);
		audit.record(staffId, "support.refund", "support_case", caseId, Map.of());
		refunds.refund(found.orderId(), caseId, staffId, cleanNote);
		return staffView(mongo.findById(caseId, SupportCase.class));
	}

	// ----- helpers ----------------------------------------------------------------

	private SupportCase byRequest(String requestId) {
		return mongo.findOne(Query.query(Criteria.where("requestId").is(requestId)), SupportCase.class);
	}

	private CaseView view(SupportCase c) {
		RefundRecord refund = mongo.findById(c.orderId(), RefundRecord.class);
		return new CaseView(c.id(), c.requestId(), c.status(), c.reason(), c.decisionNote(), refund == null ? null : refund.status(), c.createdAt(), c.updatedAt());
	}

	private StaffCaseView staffView(SupportCase c) {
		return new StaffCaseView(c.id(), c.requestId(), c.orderId(), c.status(), c.reason(), c.hoursSinceConnected(), c.artisanMessages(), c.decisionNote(),
				mongo.findById(c.orderId(), RefundRecord.class), c.createdAt());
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
