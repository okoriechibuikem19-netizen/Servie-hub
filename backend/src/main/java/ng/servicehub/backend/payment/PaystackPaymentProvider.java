package ng.servicehub.backend.payment;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The real Paystack gateway (https://paystack.com/docs/api/). Off by default;
 * turned on with PAYMENTS_PROVIDER=paystack.
 *
 * Keys come only from environment variables:
 * <ul>
 *   <li>PAYSTACK_SECRET_KEY (sk_test_… for testing). Required when this provider is on.</li>
 *   <li>PAYSTACK_WEBHOOK_SECRET (whsec_…), optional. When set, webhooks must carry the
 *       current Paystack-Signature header; otherwise the legacy x-paystack-signature is checked.</li>
 * </ul>
 * Live keys (sk_live_) are refused unless PAYSTACK_ALLOW_LIVE=true, so a test
 * setup can never charge real cards by accident.
 */
@Component
@ConditionalOnProperty(name = "payments.provider", havingValue = "paystack")
public class PaystackPaymentProvider implements PaymentProvider {

	private static final Logger log = LoggerFactory.getLogger(PaystackPaymentProvider.class);

	private final RestClient http;
	private final JsonMapper json;
	private final Clock clock;
	private final String secretKey;
	private final String webhookSecret;

	public PaystackPaymentProvider(JsonMapper json, Clock clock, @Value("${payments.paystack.secret-key:}") String secretKey,
			@Value("${payments.paystack.webhook-secret:}") String webhookSecret, @Value("${payments.paystack.base-url}") String baseUrl,
			@Value("${payments.paystack.allow-live:false}") boolean allowLive) {
		if (secretKey == null || secretKey.isBlank()) {
			throw new IllegalStateException("PAYMENTS_PROVIDER=paystack needs PAYSTACK_SECRET_KEY (use a sk_test_ key from the Paystack dashboard).");
		}
		if (secretKey.startsWith("sk_live_") && !allowLive) {
			throw new IllegalStateException("A live Paystack key was given. Set PAYSTACK_ALLOW_LIVE=true only when you really mean to take real money.");
		}
		this.json = json;
		this.clock = clock;
		this.secretKey = secretKey;
		this.webhookSecret = webhookSecret == null ? "" : webhookSecret;
		this.http = RestClient.builder().baseUrl(baseUrl).defaultHeader("Authorization", "Bearer " + secretKey).build();
	}

	@Override
	public String name() {
		return "paystack";
	}

	/** Paystack test keys move no real money, but this is a real gateway; no demo banner. */
	@Override
	public boolean demoMode() {
		return false;
	}

	/** POST /transaction/initialize. Amount is in kobo, as Paystack expects. */
	@Override
	public CheckoutSession createCheckout(CheckoutRequest request) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("email", request.customerEmail());
		body.put("amount", String.valueOf(request.amountKobo()));
		body.put("currency", request.currency());
		body.put("reference", request.reference());
		body.put("callback_url", request.callbackUrl());
		body.put("metadata", json.writeValueAsString(request.metadata()));
		// Split payments, ready for later: send the artisan's subaccount and our share.
		if (request.split() != null && request.split().subaccountCode() != null) {
			body.put("subaccount", request.split().subaccountCode());
			if (request.split().platformShareKobo() != null) body.put("transaction_charge", request.split().platformShareKobo());
			body.put("bearer", "account");
		}
		JsonNode data = call(() -> http.post().uri("/transaction/initialize").contentType(MediaType.APPLICATION_JSON).body(body)
				.retrieve().body(String.class), "initialize");
		return new CheckoutSession(data.path("reference").asString(request.reference()), data.path("authorization_url").asString());
	}

	/** GET /transaction/verify/{reference}: the source of truth for whether money was paid. */
	@Override
	public Verification verifyPayment(String reference) {
		JsonNode data = call(() -> http.get().uri("/transaction/verify/{reference}", reference).retrieve().body(String.class), "verify");
		String status = data.path("status").asString("");
		Status result = switch (status) {
			case "success" -> Status.SUCCESS;
			case "failed", "abandoned", "reversed" -> Status.FAILED;
			default -> Status.PENDING; // ongoing, pending, processing, queued
		};
		String paidAt = data.path("paid_at").asString("");
		return new Verification(data.path("reference").asString(reference), result, data.path("amount").asLong(0), data.path("currency").asString(null),
				// Paystack transaction ids are unsigned 64-bit numbers: keep them as text.
				data.path("id").isMissingNode() ? null : data.path("id").asString(), paidAt.isBlank() ? null : Instant.parse(paidAt),
				data.path("gateway_response").asString(null));
	}

	@Override
	public Optional<WebhookEvent> handleWebhook(byte[] rawBody, Map<String, String> headers) {
		boolean genuine = webhookSecret.isBlank()
				? PaystackSignature.verifyLegacy(rawBody, header(headers, "x-paystack-signature"), secretKey)
				: PaystackSignature.verifyTimestamped(rawBody, header(headers, "paystack-signature"), webhookSecret, clock.instant().getEpochSecond());
		if (!genuine) throw new InvalidSignatureException("Webhook signature did not match.");

		JsonNode event = json.readTree(rawBody);
		String type = event.path("event").asString("");
		if (!type.equals("charge.success")) return Optional.empty(); // other events are not used yet
		JsonNode data = event.path("data");
		String reference = data.path("reference").asString(null);
		if (reference == null) return Optional.empty();
		// Resent events are delivered again, so we remember which ones we handled.
		String eventId = event.hasNonNull("id") ? "paystack:" + event.path("id").asString() : "paystack:" + type + ":" + data.path("id").asString(reference);
		return Optional.of(new WebhookEvent(eventId, type, reference));
	}

	/** POST /refund with our own refund reference, so a retry cannot refund twice. */
	@Override
	public RefundResult refund(RefundRequest request) {
		Map<String, Object> body = Map.of("transaction", request.transactionId(), "amount", request.amountKobo(),
				"reference", request.refundReference(), "merchant_note", request.reason());
		JsonNode data = call(() -> http.post().uri("/refund").contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(String.class), "refund");
		return new RefundResult(data.path("reference").asString(request.refundReference()), refundState(data.path("status").asString("")));
	}

	/** GET /refund?reference=… (our own refund reference). */
	@Override
	public RefundResult refundStatus(String refundReference) {
		JsonNode data = call(() -> http.get().uri(u -> u.path("/refund").queryParam("reference", refundReference).build()).retrieve().body(String.class), "refund status");
		JsonNode first = data.isArray() && !data.isEmpty() ? data.get(0) : data;
		return new RefundResult(refundReference, refundState(first.path("status").asString("")));
	}

	/** Paystack refund statuses: pending, processing, needs-attention, failed, processed. Only "processed" means the money went back. */
	private static String refundState(String paystackStatus) {
		return switch (paystackStatus) {
			case "processed" -> RefundResult.PROCESSED;
			case "failed" -> RefundResult.FAILED;
			default -> RefundResult.PENDING;
		};
	}

	private JsonNode call(java.util.function.Supplier<String> request, String what) {
		try {
			JsonNode response = json.readTree(request.get());
			if (!response.path("status").asBoolean(false)) {
				throw new GatewayException("Paystack " + what + " failed: " + response.path("message").asString(""), null);
			}
			return response.path("data");
		}
		catch (RestClientException ex) {
			// Never log the key or the customer's details; the status and Paystack's message are enough.
			log.warn("Paystack {} call failed: {}", what, ex.getMessage());
			throw new GatewayException("Could not reach Paystack (" + what + ").", ex);
		}
	}

	private static String header(Map<String, String> headers, String name) {
		return headers.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase(name)).map(Map.Entry::getValue).findFirst().orElse(null);
	}
}
