package ng.servicehub.backend.payment;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

/**
 * A payment gateway, seen from Service Hub. Two implementations, chosen by
 * the {@code payments.provider} setting:
 * <ul>
 *   <li>{@link SimulatedPaymentProvider} (default): a demo gateway inside our app. No money moves.</li>
 *   <li>{@link PaystackPaymentProvider}: the real Paystack API, switched off until keys are set.</li>
 * </ul>
 *
 * The provider only talks to the gateway. Every business rule (price, who may
 * pay, one order per request, granting the connection exactly once) lives in
 * {@link PaymentService}, so both providers go through the same checks.
 */
public interface PaymentProvider {

	/** "simulated" or "paystack"; stored on each payment order. */
	String name();

	/** True when no real money can move (shown as a banner in the app). */
	boolean demoMode();

	/** Starts a checkout. The reference is ours and unique; the gateway must use it. */
	CheckoutSession createCheckout(CheckoutRequest request);

	/** Asks the gateway what really happened to this payment. Never trusts the browser. */
	Verification verifyPayment(String reference);

	/**
	 * Checks the webhook's signature on the raw body and reads the event.
	 * Throws {@link InvalidSignatureException} if it is not genuinely from the gateway.
	 * Empty if the event is not about a payment we care about.
	 */
	Optional<WebhookEvent> handleWebhook(byte[] rawBody, Map<String, String> headers);

	/**
	 * Returns money to the customer. The refundReference is ours and is reused on
	 * every retry, so the gateway never refunds the same thing twice.
	 */
	RefundResult refund(RefundRequest request);

	/** Asks the gateway how a refund is going (for refunds that were still pending). */
	RefundResult refundStatus(String refundReference);

	// ----- the data that crosses the boundary --------------------------------

	/**
	 * @param split how the money is shared. {@link Split#platformOnly()} today
	 *              (Service Hub keeps the whole connection fee). Later, artisan
	 *              subaccounts are added here without changing the interface.
	 */
	record CheckoutRequest(String orderId, String reference, long amountKobo, String currency, String customerEmail, String callbackUrl,
			Map<String, String> metadata, Split split) {
	}

	/**
	 * Who gets the money. Ready for later: an artisan subaccount (Paystack
	 * "subaccount" + "transaction_charge"), and a delayed "protected" release
	 * after the job, which PaymentOrder.settlement tracks.
	 */
	record Split(String subaccountCode, Long platformShareKobo, boolean releaseAfterJob) {
		public static Split platformOnly() {
			return new Split(null, null, false);
		}
	}

	record CheckoutSession(String reference, String checkoutUrl) {
	}

	enum Status { SUCCESS, FAILED, PENDING }

	/** What the gateway says. amountKobo/currency are what was actually paid. */
	record Verification(String reference, Status status, long amountKobo, String currency, String transactionId, Instant paidAt, String message) {
	}

	/** eventId is used to ignore repeats; reference says which payment it is about. */
	record WebhookEvent(String eventId, String type, String reference) {
	}

	record RefundRequest(String transactionId, String refundReference, long amountKobo, String reason) {
	}

	/** status: "processed" (money returned), "failed", or "pending" (still in progress). */
	record RefundResult(String refundReference, String status) {
		public static final String PROCESSED = "processed";
		public static final String FAILED = "failed";
		public static final String PENDING = "pending";
	}

	class InvalidSignatureException extends RuntimeException {
		public InvalidSignatureException(String message) {
			super(message);
		}
	}

	/** The gateway could not be reached or said no; nothing was changed on our side. */
	class GatewayException extends RuntimeException {
		public GatewayException(String message, Throwable cause) {
			super(message, cause);
		}
	}
}
