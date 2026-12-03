package ng.servicehub.backend.payment;

import java.time.Instant;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** The payment collections. Indexes are created by migration V007. */
public final class PaymentRecords {

	private PaymentRecords() {
	}

	/**
	 * One per request (unique index on requestId). The price is copied in from
	 * the server's settings when the order is created, never from the browser.
	 *
	 * Each checkout attempt gets its own unique reference (unique index on
	 * "references"); after a failed attempt the customer can try again on the
	 * same order with a new reference.
	 */
	@Document("payment_orders")
	public record PaymentOrder(@Id String id, String requestId, String customerAccountId, String providerId, String providerOwnerAccountId,
			long amountKobo, String currency, String provider, String status, String currentReference, List<String> references,
			List<Attempt> attempts, String transactionId, Settlement settlement, String problem, Instant confirmedAt, Instant createdAt,
			Instant updatedAt) {

		public static final String CHECKOUT_PENDING = "checkout_pending";
		public static final String CONFIRMED = "confirmed";
		public static final String FAILED = "failed";
		/** Paid, but the amount or currency was not what we asked for: a person must look. */
		public static final String REVIEW_REQUIRED = "review_required";
		/** Paid after the request was cancelled (or otherwise no longer available): owe a refund. */
		public static final String REFUND_PENDING = "refund_pending";
		public static final String REFUNDED = "refunded";

		public Attempt attempt(String reference) {
			return attempts == null ? null : attempts.stream().filter(a -> a.reference().equals(reference)).findFirst().orElse(null);
		}
	}

	/** One checkout attempt. idempotencyKey: the customer's key that started it. */
	public record Attempt(String reference, String idempotencyKey, String checkoutUrl, Instant createdAt) {
	}

	/**
	 * Where the money goes. Today the platform keeps the whole connection fee
	 * ("platform", payout "not_applicable"). Split payments later fill
	 * subaccountCode and use payoutStatus held → released after the job, with
	 * no change to the order's own states.
	 */
	public record Settlement(String mode, String subaccountCode, String payoutStatus) {
		public static Settlement platformOnly() {
			return new Settlement("platform", null, "not_applicable");
		}
	}

	/**
	 * A verified payment at the gateway. _id = provider + ":" + transactionId,
	 * so the same transaction is only ever counted once. duplicate=true marks
	 * money received for an order that was already paid (owe a refund).
	 */
	@Document("payment_transactions")
	public record PaymentTransaction(@Id String id, String orderId, String reference, long amountKobo, String currency, boolean matched,
			boolean duplicate, Instant paidAt, Instant recordedAt) {
	}

	/**
	 * One refund per order (_id = orderId), so it can never be paid out twice.
	 * reference is fixed when the record is created and reused on every retry.
	 * status: requested → processing → processed, or failed (can be retried).
	 * Only "processed" (confirmed by the gateway) ever marks anything refunded.
	 */
	@Document("refunds")
	public record RefundRecord(@Id String orderId, String requestId, String caseId, String transactionId, long amountKobo, String currency,
			String reference, String status, int attempts, String lastError, String requestedBy, Instant createdAt, Instant updatedAt,
			Instant processedAt) {
		public static final String REQUESTED = "requested";
		public static final String PROCESSING = "processing";
		public static final String PROCESSED = "processed";
		public static final String FAILED = "failed";
	}

	/** Webhook events already handled (_id = the gateway's event id), so repeats are ignored. */
	@Document("payment_webhook_events")
	public record WebhookRecord(@Id String id, String type, String reference, String status, Instant receivedAt, Instant processedAt) {
	}

	/**
	 * The paid introduction: customer and artisan may now see each other's
	 * contacts and chat (stage 5). _id = requestId, so it exists at most once.
	 */
	@Document("request_connections")
	public record RequestConnection(@Id String requestId, String customerAccountId, String providerOwnerAccountId, String orderId,
			String transactionId, boolean communicationEnabled, Instant grantedAt) {
	}
}
