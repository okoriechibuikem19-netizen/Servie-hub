package ng.servicehub.backend.security;

import java.nio.ByteBuffer;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.OptionalLong;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Time-based one-time passwords (RFC 6238), the 6-digit codes shown by
 * authenticator apps: HMAC-SHA1 over the 30-second time step, truncated as in
 * RFC 4226. Secrets are 20 random bytes, written in Base32 for the app.
 */
public final class Totp {

	static final int STEP_SECONDS = 30;
	private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
	private static final SecureRandom RANDOM = new SecureRandom();

	private Totp() {
	}

	public static String newSecret() {
		byte[] bytes = new byte[20];
		RANDOM.nextBytes(bytes);
		return base32(bytes);
	}

	public static long step(Instant at) {
		return at.getEpochSecond() / STEP_SECONDS;
	}

	/** The 6-digit code for one time step (public for tests). */
	public static String code(String base32Secret, long step) {
		try {
			Mac mac = Mac.getInstance("HmacSHA1");
			mac.init(new SecretKeySpec(fromBase32(base32Secret), "HmacSHA1"));
			byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
			int offset = hash[hash.length - 1] & 0x0F;
			int binary = ((hash[offset] & 0x7F) << 24) | ((hash[offset + 1] & 0xFF) << 16) | ((hash[offset + 2] & 0xFF) << 8) | (hash[offset + 3] & 0xFF);
			return String.format("%06d", binary % 1_000_000);
		}
		catch (NoSuchAlgorithmException | InvalidKeyException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/**
	 * Checks a code against the current step and one step either side (phone
	 * clocks drift). Returns the matching step, which must be newer than the
	 * last one used, so a code can't be replayed.
	 */
	public static OptionalLong verify(String base32Secret, String code, Instant now, long lastUsedStep) {
		if (code == null || !code.strip().matches("\\d{6}")) return OptionalLong.empty();
		String given = code.strip();
		long current = step(now);
		for (long s = current - 1; s <= current + 1; s++) {
			if (s > lastUsedStep && java.security.MessageDigest.isEqual(code(base32Secret, s).getBytes(), given.getBytes())) return OptionalLong.of(s);
		}
		return OptionalLong.empty();
	}

	/** otpauth:// link that authenticator apps read (typed in or as a QR code). */
	public static String otpauthUri(String base32Secret, String accountLabel) {
		String label = java.net.URLEncoder.encode("Service Hub:" + accountLabel, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20");
		return "otpauth://totp/" + label + "?secret=" + base32Secret + "&issuer=Service%20Hub&algorithm=SHA1&digits=6&period=30";
	}

	static String base32(byte[] data) {
		StringBuilder out = new StringBuilder();
		int buffer = 0;
		int bits = 0;
		for (byte b : data) {
			buffer = (buffer << 8) | (b & 0xFF);
			bits += 8;
			while (bits >= 5) {
				out.append(BASE32.charAt((buffer >> (bits - 5)) & 31));
				bits -= 5;
			}
		}
		if (bits > 0) out.append(BASE32.charAt((buffer << (5 - bits)) & 31));
		return out.toString();
	}

	static byte[] fromBase32(String text) {
		String clean = text.replace("=", "").replace(" ", "").toUpperCase();
		ByteBuffer out = ByteBuffer.allocate(clean.length() * 5 / 8);
		int buffer = 0;
		int bits = 0;
		for (char c : clean.toCharArray()) {
			int value = BASE32.indexOf(c);
			if (value < 0) throw new IllegalArgumentException("Not Base32");
			buffer = (buffer << 5) | value;
			bits += 5;
			if (bits >= 8) {
				out.put((byte) ((buffer >> (bits - 8)) & 0xFF));
				bits -= 8;
			}
		}
		return out.array();
	}
}
