package ng.servicehub.backend.payment;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.mongodb.MongoException;
import com.mongodb.client.result.UpdateResult;
import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import ng.servicehub.backend.notification.Notifications;
import ng.servicehub.backend.notification.OutboxEvent;
import ng.servicehub.backend.payment.PaymentProvider.CheckoutRequest;
import ng.servicehub.backend.payment.PaymentProvider.CheckoutSession;
import ng.servicehub.backend.payment.PaymentProvider.GatewayException;
import ng.servicehub.backend.payment.PaymentProvider.Split;
import ng.servicehub.backend.payment.PaymentProvider.Status;
import ng.servicehub.backend.payment.PaymentProvider.Verification;
import ng.servicehub.backend.payment.PaymentProvider.WebhookEvent;
import ng.servicehub.backend.payment.PaymentRecords.Attempt;
import ng.servicehub.backend.payment.PaymentRecords.PaymentOrder;
import ng.servicehub.backend.payment.PaymentRecords.PaymentTransaction;
import ng.servicehub.backend.payment.PaymentRecords.RequestConnection;
import ng.servicehub.backend.payment.PaymentRecords.Settlement;
import ng.servicehub.backend.payment.PaymentRecords.WebhookRecord;
import ng.servicehub.backend.request.ServiceRequest;
import ng.servicehub.backend.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The connection fee, from "Connect for ₦1,000" to a granted connection.
 *
 * Both gateways (simulated and Paystack) go through this class, so the rules
 * are the same for demo and real money:
 * <ol>
 *   <li>The price comes from the server settings (100,000 kobo), copied onto the order.</li>
 *   <li>Only the request's own customer can pay, and only while the artisan is "available".</li>
 *   <li>One payment order per request (unique index); each attempt gets a unique reference.</li>
 *   <li>Success is only believed after asking the gateway (verifyPayment), never from the browser.</li>
 *   <li>The amount and currency the gateway reports must match the order exactly.</li>
 *   <li>The connection is granted inside one MongoDB transaction, at most once:
 *       each gateway transaction id is recorded once, the order moves to
 *       "confirmed" once, and the request moves from "available" to
 *       "connected" once. Any repeat (refresh, duplicate webhook, double
 *       click, two servers) finds the work already done and changes nothing.</li>
 * </ol>
 */
@Service
public class PaymentService {

	private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
	private static final String ORDER_NEW = "created";
	private static final String CONNECTION_CONFIRMED = "confirmed";
	private static final FindAndModifyOptions RETURN_NEW = FindAndModifyOptions.options().returnNew(true);

	private final MongoTemplate mongo;
	private final PaymentProvider provider;
	private final UserRepository users;
	private final Notifications notifications;
	private final TransactionTemplate tx;
	private final Clock clock;
	private final long feeKobo;
	private final String currency;
	private final String publicUrl;

	public PaymentService(MongoTemplate mongo, PaymentProvider provider, UserRepository users, Notifications notifications,
			MongoTransactionManager transactions, Clock clock, @Value("${app.connection-fee.kobo}") long feeKobo,
			@Value("${app.connection-fee.currency}") String currency, @Value("${app.public-url}") String publicUrl) {
		this.mongo = mongo;
		this.provider = provider;
		this.users = users;
		this.notifications = notifications;
		this.tx = new TransactionTemplate(transactions);
		this.clock = clock;
		this.feeKobo = feeKobo;
		this.currency = currency;
		this.publicUrl = publicUrl.replaceAll("/+$", "");
	}

	public PaymentProvider provider() {
		return provider;
	}

	// ----- responses ------------------------------------------------------------

	public record CheckoutResult(String orderId, String reference, String checkoutUrl, long amountKobo, String currency, String provider,
			boolean demoMode) {
	}

	/** state: unpaid, checkout_pending, confirmed, failed, review_required, refund_pending, refunded. */
	public record ConnectionStatus(String requestId, String state, long amountKobo, String currency, String provider, boolean demoMode,
			Instant confirmedAt, String reference, String checkoutUrl) {
	}

	public record DemoCheckout(String reference, String requestId, long amountKobo, String currency, String providerName, String service,
			String area, String orderStatus, boolean current) {
	}

	// ----- 1. start a checkout ---------------------------------------------------

	public CheckoutResult checkout(String requestId, String idempotencyKey, String customerId) {
		String key = requireKey(idempotencyKey);
		ServiceRequest request = mongo.findOne(Query.query(Criteria.where("_id").is(requestId).and("customerAccountId").is(customerId)), ServiceRequest.class);
		if (request == null) throw new ApiException(ErrorCode.NOT_FOUND, "Request not found.");

		PaymentOrder order = findOrder(requestId);
		// The same key again (a retry): the same answer, nothing new.
		if (order != null && order.attempts() != null) {
			Optional<Attempt> same = order.attempts().stream().filter(a -> key.equals(a.idempotencyKey())).findFirst();
			if (same.isPresent()) return result(order, same.get());
		}
		requirePayable(request, order);
		if (order != null && PaymentOrder.CHECKOUT_PENDING.equals(order.status())) {
			return result(order, order.attempt(order.currentReference())); // one open checkout per request: reuse it
		}
		if (order == null) order = createOrder(request);

		// Reserve a new attempt first, so the reference is ours before the gateway hears of it.
		String reference = "SH-" + UUID.randomUUID();
		Instant now = clock.instant();
		PaymentOrder reserved = mongo.findAndModify(
				Query.query(Criteria.where("_id").is(order.id()).and("status").in(ORDER_NEW, PaymentOrder.FAILED)),
				new Update().set("status", PaymentOrder.CHECKOUT_PENDING).set("currentReference", reference).push("references", reference)
						.push("attempts", new Attempt(reference, key, null, now)).set("updatedAt", now).unset("problem"),
				RETURN_NEW, PaymentOrder.class);
		if (reserved == null) {
			// Someone else started a checkout at the same moment: return theirs.
			PaymentOrder current = findOrder(requestId);
			if (PaymentOrder.CHECKOUT_PENDING.equals(current.status())) return result(current, current.attempt(current.currentReference()));
			throw new ApiException(ErrorCode.PAYMENT_NOT_ALLOWED, "This request has already been paid.");
		}

		CheckoutSession session;
		try {
			session = provider.createCheckout(new CheckoutRequest(order.id(), reference, order.amountKobo(), order.currency(), customerEmail(customerId),
					publicUrl + "/payment-return", Map.of("requestId", requestId, "orderId", order.id()), Split.platformOnly()));
		}
		catch (GatewayException ex) {
			mongo.updateFirst(Query.query(Criteria.where("_id").is(order.id()).and("currentReference").is(reference).and("status").is(PaymentOrder.CHECKOUT_PENDING)),
					new Update().set("status", PaymentOrder.FAILED).set("problem", "Checkout could not be started").set("updatedAt", clock.instant()), PaymentOrder.class);
			throw new ApiException(ErrorCode.PAYMENT_GATEWAY_ERROR, "The payment page could not be opened. Nothing was charged. Try again in a moment.");
		}
		mongo.updateFirst(Query.query(Criteria.where("_id").is(order.id()).and("attempts.reference").is(reference)),
				new Update().set("attempts.$.checkoutUrl", session.checkoutUrl()), PaymentOrder.class);
		return new CheckoutResult(order.id(), reference, session.checkoutUrl(), order.amountKobo(), order.currency(), order.provider(), provider.demoMode());
	}

	private void requirePayable(ServiceRequest request, PaymentOrder order) {
		if (order != null && List.of(PaymentOrder.CONFIRMED, PaymentOrder.REFUND_PENDING, PaymentOrder.REFUNDED).contains(order.status())) {
			throw new ApiException(ErrorCode.PAYMENT_NOT_ALLOWED, "This request has already been paid.");
		}
		if (order != null && PaymentOrder.REVIEW_REQUIRED.equals(order.status())) {
			throw new ApiException(ErrorCode.PAYMENT_NOT_ALLOWED, "A payment for this request is being checked by our team. You won't be charged again.");
		}
		if (!ServiceRequest.AVAILABLE.equals(request.status())) {
			throw new ApiException(ErrorCode.PAYMENT_NOT_ALLOWED, switch (request.status()) {
				case ServiceRequest.PENDING -> "Wait until the artisan says they are available. No fee is due before that.";
				case ServiceRequest.CONNECTED -> "You are already connected with this artisan.";
				default -> "This request is " + request.status() + ". No fee is due.";
			});
		}
	}

	private PaymentOrder createOrder(ServiceRequest request) {
		Instant now = clock.instant();
		PaymentOrder order = new PaymentOrder(UUID.randomUUID().toString(), request.id(), request.customerAccountId(), request.providerId(),
				request.providerOwnerAccountId(), feeKobo, currency, provider.name(), ORDER_NEW, null, List.of(), List.of(), null,
				Settlement.platformOnly(), null, null, now, now);
		try {
			return mongo.insert(order);
		}
		catch (DuplicateKeyException alreadyThere) {
			return findOrder(request.id()); // created by a parallel click; the unique index kept it to one
		}
	}

	// ----- 2. confirm: after the redirect back, the demo page, or a webhook --------

	/** Ask the gateway what happened to this reference, then apply it. Only the order's customer may ask. */
	public ConnectionStatus verify(String reference, String customerId) {
		PaymentOrder order = orderByReference(reference);
		if (order == null || !order.customerAccountId().equals(customerId)) throw new ApiException(ErrorCode.NOT_FOUND, "Payment not found.");
		apply(order.id(), reference, verifyAtGateway(reference));
		return status(order.requestId(), customerId);
	}

	/** Webhook: signature checked by the provider, repeats ignored, then verified with the gateway. */
	public void webhook(byte[] rawBody, Map<String, String> headers) {
		Optional<WebhookEvent> parsed;
		try {
			parsed = provider.handleWebhook(rawBody, headers);
		}
		catch (PaymentProvider.InvalidSignatureException ex) {
			throw new ApiException(ErrorCode.INVALID_SIGNATURE, "Signature check failed.");
		}
		if (parsed.isEmpty()) return;
		WebhookEvent event = parsed.get();
		Instant now = clock.instant();
		mongo.upsert(Query.query(Criteria.where("_id").is(event.eventId())), new Update().setOnInsert("type", event.type())
				.setOnInsert("reference", event.reference()).setOnInsert("status", "received").setOnInsert("receivedAt", now), WebhookRecord.class);
		WebhookRecord record = mongo.findById(event.eventId(), WebhookRecord.class);
		if (record != null && "processed".equals(record.status())) return; // seen and handled before

		PaymentOrder order = orderByReference(event.reference());
		if (order == null) {
			log.warn("Webhook {} for unknown reference; ignored", event.eventId());
		}
		else {
			apply(order.id(), event.reference(), verifyAtGateway(event.reference()));
		}
		mongo.updateFirst(Query.query(Criteria.where("_id").is(event.eventId())), new Update().set("status", "processed").set("processedAt", clock.instant()),
				WebhookRecord.class);
	}

	private Verification verifyAtGateway(String reference) {
		try {
			return provider.verifyPayment(reference);
		}
		catch (GatewayException ex) {
			throw new ApiException(ErrorCode.PAYMENT_GATEWAY_ERROR, "We could not check the payment just now. If you paid, it will be confirmed shortly.");
		}
	}

	/** The heart of it: one transaction, safe to run any number of times for the same payment. */
	void apply(String orderId, String reference, Verification v) {
		inTransaction(() -> {
			PaymentOrder order = mongo.findById(orderId, PaymentOrder.class);
			if (order == null || v.status() == Status.PENDING) return null;
			Instant now = clock.instant();

			if (v.status() == Status.FAILED) {
				mongo.updateFirst(Query.query(Criteria.where("_id").is(orderId).and("currentReference").is(reference).and("status").is(PaymentOrder.CHECKOUT_PENDING)),
						new Update().set("status", PaymentOrder.FAILED).set("problem", v.message() == null ? "Payment failed" : v.message()).set("updatedAt", now),
						PaymentOrder.class);
				return null;
			}

			// SUCCESS. 1) Count each gateway transaction once (the _id is the transaction id).
			if (v.transactionId() == null) throw new IllegalStateException("Gateway reported success without a transaction id");
			boolean matches = v.amountKobo() == order.amountKobo() && order.currency().equalsIgnoreCase(String.valueOf(v.currency()))
					&& order.references().contains(reference);
			UpdateResult recorded = mongo.upsert(Query.query(Criteria.where("_id").is(order.provider() + ":" + v.transactionId())),
					new Update().setOnInsert("orderId", orderId).setOnInsert("reference", reference).setOnInsert("amountKobo", v.amountKobo())
							.setOnInsert("currency", v.currency()).setOnInsert("matched", matches).setOnInsert("duplicate", false)
							.setOnInsert("paidAt", v.paidAt()).setOnInsert("recordedAt", now),
					PaymentTransaction.class);
			if (recorded.getUpsertedId() == null) return null; // this payment was already handled

			// 2) Wrong amount or currency: never grant; a person checks it.
			if (!matches) {
				mongo.updateFirst(Query.query(Criteria.where("_id").is(orderId).and("status").in(ORDER_NEW, PaymentOrder.CHECKOUT_PENDING, PaymentOrder.FAILED)),
						new Update().set("status", PaymentOrder.REVIEW_REQUIRED).set("updatedAt", now)
								.set("problem", "Gateway reported " + v.amountKobo() + " " + v.currency() + ", expected " + order.amountKobo() + " " + order.currency()),
						PaymentOrder.class);
				log.warn("Payment {} amount/currency mismatch; order {} needs review", reference, orderId);
				return null;
			}

			// 3) The order becomes confirmed once.
			PaymentOrder confirmed = mongo.findAndModify(
					Query.query(Criteria.where("_id").is(orderId).and("status").in(ORDER_NEW, PaymentOrder.CHECKOUT_PENDING, PaymentOrder.FAILED)),
					new Update().set("status", PaymentOrder.CONFIRMED).set("transactionId", v.transactionId()).set("confirmedAt", now).set("updatedAt", now),
					RETURN_NEW, PaymentOrder.class);
			if (confirmed == null) {
				// Money arrived for an order that was already settled (e.g. paid twice): flag it for a refund.
				mongo.updateFirst(Query.query(Criteria.where("_id").is(order.provider() + ":" + v.transactionId())), new Update().set("duplicate", true),
						PaymentTransaction.class);
				log.warn("Second payment {} for already-settled order {}; flagged for refund", reference, orderId);
				return null;
			}

			// 4) The request moves available → connected once. If it was cancelled meanwhile, we owe a refund instead.
			ServiceRequest connected = mongo.findAndModify(
					Query.query(Criteria.where("_id").is(order.requestId()).and("status").is(ServiceRequest.AVAILABLE).and("connectionState").is(ServiceRequest.UNPAID)),
					new Update().set("status", ServiceRequest.CONNECTED).set("connectionState", CONNECTION_CONFIRMED).set("updatedAt", now),
					RETURN_NEW, ServiceRequest.class);
			if (connected == null) {
				mongo.updateFirst(Query.query(Criteria.where("_id").is(orderId)), new Update().set("status", PaymentOrder.REFUND_PENDING)
						.set("problem", "Paid after the request was cancelled or declined").set("updatedAt", now), PaymentOrder.class);
				return null;
			}

			// 5) The grant itself (_id = request id, so it can only exist once), and tell the artisan.
			mongo.insert(new RequestConnection(order.requestId(), order.customerAccountId(), order.providerOwnerAccountId(), orderId, v.transactionId(), true, now));
			notifications.enqueue(OutboxEvent.CONNECTED, "connected:" + order.requestId(), order.providerOwnerAccountId(),
					Map.of("requestId", order.requestId(), "category", connected.category(), "area", connected.area()));
			return null;
		});
	}

	// ----- 3. status and the demo checkout page ----------------------------------

	/** For the request's customer or artisan. The checkout link is only shown to the customer. */
	public ConnectionStatus status(String requestId, String accountId) {
		ServiceRequest request = mongo.findById(requestId, ServiceRequest.class);
		boolean customer = request != null && request.customerAccountId().equals(accountId);
		if (request == null || !(customer || accountId.equals(request.providerOwnerAccountId()))) {
			throw new ApiException(ErrorCode.NOT_FOUND, "Request not found.");
		}
		PaymentOrder order = findOrder(requestId);
		if (order == null) return new ConnectionStatus(requestId, "unpaid", feeKobo, currency, provider.name(), provider.demoMode(), null, null, null);
		Attempt current = order.currentReference() == null ? null : order.attempt(order.currentReference());
		boolean showLink = customer && PaymentOrder.CHECKOUT_PENDING.equals(order.status()) && current != null;
		return new ConnectionStatus(requestId, order.status(), order.amountKobo(), order.currency(), order.provider(), provider.demoMode(),
				order.confirmedAt(), customer ? order.currentReference() : null, showLink ? current.checkoutUrl() : null);
	}

	public DemoCheckout demoCheckout(String reference, String customerId) {
		PaymentOrder order = ownedOrder(reference, customerId);
		ServiceRequest request = mongo.findById(order.requestId(), ServiceRequest.class);
		return new DemoCheckout(reference, order.requestId(), order.amountKobo(), order.currency(), request.providerName(), request.serviceName(),
				request.area(), order.status(), reference.equals(order.currentReference()));
	}

	/**
	 * The demo page's "Simulate success / failure". This only tells the
	 * simulated GATEWAY what happened; the result is then checked exactly like
	 * a real payment (verify → apply). Not available with Paystack.
	 */
	public ConnectionStatus completeDemo(String reference, boolean success, String customerId) {
		if (!(provider instanceof SimulatedPaymentProvider simulated)) throw new ApiException(ErrorCode.NOT_FOUND, "Not found.");
		ownedOrder(reference, customerId);
		simulated.complete(reference, success);
		return verify(reference, customerId);
	}

	// ----- helpers ----------------------------------------------------------------

	private PaymentOrder ownedOrder(String reference, String customerId) {
		PaymentOrder order = orderByReference(reference);
		if (order == null || !order.customerAccountId().equals(customerId)) throw new ApiException(ErrorCode.NOT_FOUND, "Payment not found.");
		return order;
	}

	private PaymentOrder findOrder(String requestId) {
		return mongo.findOne(Query.query(Criteria.where("requestId").is(requestId)), PaymentOrder.class);
	}

	private PaymentOrder orderByReference(String reference) {
		return reference == null ? null : mongo.findOne(Query.query(Criteria.where("references").is(reference)), PaymentOrder.class);
	}

	private CheckoutResult result(PaymentOrder order, Attempt attempt) {
		return new CheckoutResult(order.id(), attempt.reference(), attempt.checkoutUrl(), order.amountKobo(), order.currency(), order.provider(),
				provider.demoMode());
	}

	private String customerEmail(String customerId) {
		return users.findById(customerId).map(u -> u.getEmail()).orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED, "Log in again."));
	}

	private static String requireKey(String key) {
		if (key == null || !key.matches("[A-Za-z0-9_.:-]{8,100}")) {
			throw ApiException.field("Idempotency-Key", "Send an Idempotency-Key header (8–100 letters, digits, - or _), new for each checkout.");
		}
		return key;
	}

	/** Same retry rule as RequestService: rerun on MongoDB's temporary write conflicts. */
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
