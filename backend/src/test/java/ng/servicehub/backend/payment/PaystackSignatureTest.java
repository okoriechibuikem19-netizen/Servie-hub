package ng.servicehub.backend.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Paystack webhook signatures, with fake secrets and no network.
 * Rules: https://paystack.com/docs/payments/webhooks/#verify-event-origin
 */
class PaystackSignatureTest {

	private static final String SECRET_KEY = "sk_test_fake_secret_for_tests";
	private static final String WEBHOOK_SECRET = "whsec_fake_signing_secret";
	private static final byte[] BODY = "{\"event\":\"charge.success\",\"data\":{\"id\":4099260516,\"reference\":\"SH-abc\",\"amount\":100000}}"
			.getBytes(StandardCharsets.UTF_8);
	private static final long NOW = 1_800_000_000L;

	private static String timestamped(long t, String secret, byte[] body) {
		byte[] signed = (t + "." + new String(body, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8);
		return "t=" + t + ",v1=whk_test:" + PaystackSignature.sign(secret, signed);
	}

	// --- legacy x-paystack-signature ---------------------------------------------

	@Test
	void legacySignatureOfTheRawBodyIsAccepted() {
		assertThat(PaystackSignature.verifyLegacy(BODY, PaystackSignature.sign(SECRET_KEY, BODY), SECRET_KEY)).isTrue();
	}

	@Test
	void legacySignatureFailsForAChangedBodyWrongSecretOrBadHeader() {
		String good = PaystackSignature.sign(SECRET_KEY, BODY);
		byte[] tampered = new String(BODY, StandardCharsets.UTF_8).replace("100000", "100").getBytes(StandardCharsets.UTF_8);
		assertThat(PaystackSignature.verifyLegacy(tampered, good, SECRET_KEY)).isFalse();
		assertThat(PaystackSignature.verifyLegacy(BODY, PaystackSignature.sign("sk_test_other", BODY), SECRET_KEY)).isFalse();
		assertThat(PaystackSignature.verifyLegacy(BODY, null, SECRET_KEY)).isFalse();
		assertThat(PaystackSignature.verifyLegacy(BODY, "", SECRET_KEY)).isFalse();
		assertThat(PaystackSignature.verifyLegacy(BODY, good.toUpperCase(), SECRET_KEY)).as("must be lowercase hex").isFalse();
		assertThat(PaystackSignature.verifyLegacy(BODY, good.substring(2), SECRET_KEY)).as("must be 128 hex chars").isFalse();
		assertThat(PaystackSignature.verifyLegacy(BODY, good, "")).as("no secret configured").isFalse();
	}

	@Test
	void reSerialisedJsonDoesNotMatchSoTheRawBodyMustBeUsed() {
		String good = PaystackSignature.sign(SECRET_KEY, BODY);
		byte[] reformatted = new String(BODY, StandardCharsets.UTF_8).replace(":", ": ").getBytes(StandardCharsets.UTF_8);
		assertThat(PaystackSignature.verifyLegacy(reformatted, good, SECRET_KEY)).isFalse();
	}

	// --- current Paystack-Signature: t=…,v1=… --------------------------------------

	@Test
	void timestampedSignatureIsAcceptedWithinFiveMinutes() {
		assertThat(PaystackSignature.verifyTimestamped(BODY, timestamped(NOW, WEBHOOK_SECRET, BODY), WEBHOOK_SECRET, NOW)).isTrue();
		assertThat(PaystackSignature.verifyTimestamped(BODY, timestamped(NOW - 299, WEBHOOK_SECRET, BODY), WEBHOOK_SECRET, NOW)).isTrue();
	}

	@Test
	void oldOrFutureEventsAreRejectedSoTheyCannotBeReplayed() {
		assertThat(PaystackSignature.verifyTimestamped(BODY, timestamped(NOW - 301, WEBHOOK_SECRET, BODY), WEBHOOK_SECRET, NOW)).isFalse();
		assertThat(PaystackSignature.verifyTimestamped(BODY, timestamped(NOW + 301, WEBHOOK_SECRET, BODY), WEBHOOK_SECRET, NOW)).isFalse();
	}

	@Test
	void timestampedSignatureFailsForChangedBodyWrongSecretOrMovedTimestamp() {
		String header = timestamped(NOW, WEBHOOK_SECRET, BODY);
		byte[] tampered = new String(BODY, StandardCharsets.UTF_8).replace("SH-abc", "SH-xyz").getBytes(StandardCharsets.UTF_8);
		assertThat(PaystackSignature.verifyTimestamped(tampered, header, WEBHOOK_SECRET, NOW)).isFalse();
		assertThat(PaystackSignature.verifyTimestamped(BODY, header, "whsec_other", NOW)).isFalse();
		// Changing t without re-signing breaks it: t is part of what is signed.
		assertThat(PaystackSignature.verifyTimestamped(BODY, header.replace("t=" + NOW, "t=" + (NOW + 10)), WEBHOOK_SECRET, NOW)).isFalse();
		assertThat(PaystackSignature.verifyTimestamped(BODY, "v1=whk_test:" + "a".repeat(128), WEBHOOK_SECRET, NOW)).as("no t").isFalse();
		assertThat(PaystackSignature.verifyTimestamped(BODY, "t=" + NOW + ",t=" + NOW + ",v1=x:y", WEBHOOK_SECRET, NOW)).as("two t").isFalse();
	}

	@Test
	void duringSecretRotationAnyMatchingV1IsEnough() {
		String oldOne = "v1=whk_old:" + "0".repeat(128);
		String header = "t=" + NOW + "," + oldOne + "," + timestamped(NOW, WEBHOOK_SECRET, BODY).substring(("t=" + NOW + ",").length());
		assertThat(PaystackSignature.verifyTimestamped(BODY, header, WEBHOOK_SECRET, NOW)).isTrue();
	}

	// --- the provider's webhook handling, still without any network ---------------

	private static PaystackPaymentProvider provider(String webhookSecret) {
		Clock clock = Clock.fixed(Instant.ofEpochSecond(NOW), ZoneOffset.UTC);
		return new PaystackPaymentProvider(JsonMapper.builder().build(), clock, SECRET_KEY, webhookSecret, "https://api.paystack.co", false);
	}

	@Test
	void providerReadsAGenuineChargeSuccessEvent() {
		var event = provider("").handleWebhook(BODY, Map.of("X-Paystack-Signature", PaystackSignature.sign(SECRET_KEY, BODY))).orElseThrow();
		assertThat(event.reference()).isEqualTo("SH-abc");
		assertThat(event.type()).isEqualTo("charge.success");
		assertThat(event.eventId()).isEqualTo("paystack:charge.success:4099260516");

		var viaNewHeader = provider(WEBHOOK_SECRET).handleWebhook(BODY, Map.of("Paystack-Signature", timestamped(NOW, WEBHOOK_SECRET, BODY)));
		assertThat(viaNewHeader).isPresent();
	}

	@Test
	void providerRejectsForgedEventsAndIgnoresOtherEventTypes() {
		assertThatThrownBy(() -> provider("").handleWebhook(BODY, Map.of("x-paystack-signature", PaystackSignature.sign("sk_test_wrong", BODY))))
				.isInstanceOf(PaymentProvider.InvalidSignatureException.class);
		// With a webhook secret configured, the legacy header alone is not enough.
		assertThatThrownBy(() -> provider(WEBHOOK_SECRET).handleWebhook(BODY, Map.of("x-paystack-signature", PaystackSignature.sign(SECRET_KEY, BODY))))
				.isInstanceOf(PaymentProvider.InvalidSignatureException.class);
		byte[] transfer = "{\"event\":\"transfer.success\",\"data\":{\"id\":1}}".getBytes(StandardCharsets.UTF_8);
		assertThat(provider("").handleWebhook(transfer, Map.of("x-paystack-signature", PaystackSignature.sign(SECRET_KEY, transfer)))).isEmpty();
	}

	@Test
	void theAppRefusesToStartPaystackWithoutAKeyOrWithALiveKey() {
		Clock clock = Clock.systemUTC();
		JsonMapper json = JsonMapper.builder().build();
		assertThatThrownBy(() -> new PaystackPaymentProvider(json, clock, "", "", "https://api.paystack.co", false))
				.hasMessageContaining("PAYSTACK_SECRET_KEY");
		assertThatThrownBy(() -> new PaystackPaymentProvider(json, clock, "sk_live_xyz", "", "https://api.paystack.co", false))
				.hasMessageContaining("PAYSTACK_ALLOW_LIVE");
	}
}
