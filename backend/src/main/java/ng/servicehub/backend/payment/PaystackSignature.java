package ng.servicehub.backend.payment;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Checks that a webhook really came from Paystack, following
 * https://paystack.com/docs/payments/webhooks/#verify-event-origin
 *
 * Two headers exist:
 * <ul>
 *   <li>{@code Paystack-Signature: t=<unix seconds>,v1=<key id>:<hex>} (current).
 *       The hex is HMAC-SHA512 of {@code t + "." + rawBody}, keyed with the
 *       webhook signing secret (whsec_…). Events older or newer than 300 s are
 *       rejected, so a captured event cannot be replayed later. During a secret
 *       rotation an event carries several v1 values; any match is enough.</li>
 *   <li>{@code x-paystack-signature: <hex>} (legacy): HMAC-SHA512 of the raw
 *       body keyed with the secret key, no timestamp.</li>
 * </ul>
 * Always on the raw bytes (re-serialising JSON changes them), and always with
 * a constant-time comparison so timing does not leak how much matched.
 */
public final class PaystackSignature {

	static final long TOLERANCE_SECONDS = 300;

	private PaystackSignature() {
	}

	/** The current Paystack-Signature header. */
	public static boolean verifyTimestamped(byte[] rawBody, String header, String webhookSecret, long nowEpochSeconds) {
		if (rawBody == null || header == null || webhookSecret == null || webhookSecret.isBlank()) return false;
		Long t = null;
		List<String> signatures = new ArrayList<>();
		for (String part : header.split(",")) {
			int eq = part.indexOf('=');
			if (eq < 0) continue;
			String key = part.substring(0, eq).trim();
			String value = part.substring(eq + 1).trim();
			if (key.equals("t")) {
				if (t != null || !value.matches("[0-9]{1,12}")) return false; // two t values, or not a number
				t = Long.parseLong(value);
			}
			else if (key.equals("v1")) {
				int colon = value.indexOf(':');
				if (colon >= 0) signatures.add(value.substring(colon + 1));
			}
		}
		if (t == null || signatures.isEmpty() || Math.abs(nowEpochSeconds - t) > TOLERANCE_SECONDS) return false;

		byte[] prefix = (t + ".").getBytes(StandardCharsets.UTF_8);
		byte[] signed = new byte[prefix.length + rawBody.length];
		System.arraycopy(prefix, 0, signed, 0, prefix.length);
		System.arraycopy(rawBody, 0, signed, prefix.length, rawBody.length);
		byte[] expected = hmacSha512(webhookSecret, signed);
		for (String hex : signatures) {
			if (matches(expected, hex)) return true;
		}
		return false;
	}

	/** The legacy x-paystack-signature header. */
	public static boolean verifyLegacy(byte[] rawBody, String header, String secretKey) {
		if (rawBody == null || header == null || secretKey == null || secretKey.isBlank()) return false;
		return matches(hmacSha512(secretKey, rawBody), header.trim());
	}

	/** Used by tests (and handy when debugging): the hex signature Paystack would send. */
	public static String sign(String secret, byte[] data) {
		return HexFormat.of().formatHex(hmacSha512(secret, data));
	}

	private static boolean matches(byte[] expected, String hex) {
		if (!hex.matches("[0-9a-f]{128}")) return false; // lowercase hex, 64 bytes
		return MessageDigest.isEqual(expected, HexFormat.of().parseHex(hex)); // constant time
	}

	private static byte[] hmacSha512(String secret, byte[] data) {
		try {
			Mac mac = Mac.getInstance("HmacSHA512");
			mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
			return mac.doFinal(data);
		}
		catch (NoSuchAlgorithmException | InvalidKeyException ex) {
			throw new IllegalStateException("HMAC-SHA512 unavailable", ex);
		}
	}
}
