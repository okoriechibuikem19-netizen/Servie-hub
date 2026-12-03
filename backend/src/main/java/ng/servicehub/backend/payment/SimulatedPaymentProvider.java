package ng.servicehub.backend.payment;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/**
 * A pretend payment gateway that lives inside Service Hub (the default).
 *
 * It plays the part Paystack would: it keeps its own record of each charge
 * (collection simulated_charges), shows a checkout page (our /demo-checkout
 * page), and answers verifyPayment from that record. The demo page's
 * "Simulate success / failure" buttons only change the gateway's record, like
 * a customer paying or failing at Paystack. Whether the request becomes
 * connected is still decided by PaymentService after verifyPayment, exactly
 * as with the real gateway.
 */
@Component
@ConditionalOnProperty(name = "payments.provider", havingValue = "simulated", matchIfMissing = true)
public class SimulatedPaymentProvider implements PaymentProvider {

	/** The simulated gateway's own record of a charge. */
	@Document("simulated_charges")
	public record SimulatedCharge(@Id String reference, long amountKobo, String currency, String outcome, String transactionId,
			Instant createdAt, Instant completedAt, String refundReference, String refundStatus, int refundCount, String refundBehaviour) {
		public static final String PENDING = "pending";
		public static final String SUCCESS = "success";
		public static final String FAILED = "failed";
	}

	private final MongoTemplate mongo;
	private final Clock clock;
	private final String publicUrl;

	public SimulatedPaymentProvider(MongoTemplate mongo, Clock clock, @Value("${app.public-url}") String publicUrl) {
		this.mongo = mongo;
		this.clock = clock;
		this.publicUrl = publicUrl.replaceAll("/+$", "");
	}

	@Override
	public String name() {
		return "simulated";
	}

	@Override
	public boolean demoMode() {
		return true;
	}

	@Override
	public CheckoutSession createCheckout(CheckoutRequest request) {
		mongo.insert(new SimulatedCharge(request.reference(), request.amountKobo(), request.currency(), SimulatedCharge.PENDING,
				"SIM-" + UUID.randomUUID(), clock.instant(), null, null, null, 0, null));
		return new CheckoutSession(request.reference(), publicUrl + "/demo-checkout/" + request.reference());
	}

	/**
	 * The demo checkout page's buttons. Only the first choice counts (like a real
	 * payment, it cannot be paid and then "un-paid"). Returns the charge as it now is.
	 */
	public SimulatedCharge complete(String reference, boolean success) {
		SimulatedCharge updated = mongo.findAndModify(
				Query.query(Criteria.where("_id").is(reference).and("outcome").is(SimulatedCharge.PENDING)),
				new Update().set("outcome", success ? SimulatedCharge.SUCCESS : SimulatedCharge.FAILED).set("completedAt", clock.instant()),
				FindAndModifyOptions.options().returnNew(true), SimulatedCharge.class);
		return updated != null ? updated : mongo.findById(reference, SimulatedCharge.class);
	}

	@Override
	public Verification verifyPayment(String reference) {
		SimulatedCharge charge = mongo.findById(reference, SimulatedCharge.class);
		if (charge == null) return new Verification(reference, Status.FAILED, 0, null, null, null, "unknown reference");
		Status status = switch (charge.outcome()) {
			case SimulatedCharge.SUCCESS -> Status.SUCCESS;
			case SimulatedCharge.FAILED -> Status.FAILED;
			default -> Status.PENDING;
		};
		return new Verification(reference, status, charge.amountKobo(), charge.currency(), charge.transactionId(), charge.completedAt(),
				status == Status.FAILED ? "Simulated failure" : null);
	}

	/** The demo gateway never calls our webhook; the demo page drives it instead. */
	@Override
	public Optional<WebhookEvent> handleWebhook(byte[] rawBody, Map<String, String> headers) {
		throw new InvalidSignatureException("The simulated gateway does not send webhooks.");
	}

	/**
	 * Simulated refund. Like Paystack, the same refund reference twice is one
	 * refund (refundCount shows how many really happened). Tests can set
	 * refundBehaviour on the charge to "fail" (gateway error) or "pending".
	 */
	@Override
	public RefundResult refund(RefundRequest request) {
		SimulatedCharge charge = mongo.findOne(Query.query(Criteria.where("transactionId").is(request.transactionId())), SimulatedCharge.class);
		if (charge == null || !SimulatedCharge.SUCCESS.equals(charge.outcome())) {
			throw new GatewayException("Simulated gateway: no successful payment to refund", null);
		}
		if (request.refundReference().equals(charge.refundReference()) && charge.refundStatus() != null) {
			return new RefundResult(request.refundReference(), charge.refundStatus()); // same reference: same refund
		}
		if ("fail".equals(charge.refundBehaviour())) throw new GatewayException("Simulated refund failure", null);
		String status = "pending".equals(charge.refundBehaviour()) ? RefundResult.PENDING : RefundResult.PROCESSED;
		mongo.updateFirst(Query.query(Criteria.where("_id").is(charge.reference())), new Update().set("refundReference", request.refundReference())
				.set("refundStatus", status).inc("refundCount", 1), SimulatedCharge.class);
		return new RefundResult(request.refundReference(), status);
	}

	@Override
	public RefundResult refundStatus(String refundReference) {
		SimulatedCharge charge = mongo.findOne(Query.query(Criteria.where("refundReference").is(refundReference)), SimulatedCharge.class);
		return new RefundResult(refundReference, charge == null || charge.refundStatus() == null ? RefundResult.FAILED : charge.refundStatus());
	}
}
