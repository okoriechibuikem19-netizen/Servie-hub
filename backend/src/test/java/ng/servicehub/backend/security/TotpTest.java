package ng.servicehub.backend.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.junit.jupiter.api.Test;

/** RFC 6238 (TOTP) with the RFC's own SHA-1 test vectors. */
class TotpTest {

	// RFC 6238 appendix B uses the ASCII secret "12345678901234567890".
	private static final String RFC_SECRET = Totp.base32("12345678901234567890".getBytes(StandardCharsets.US_ASCII));

	@Test
	void matchesTheRfcTestVectors() {
		assertThat(RFC_SECRET).isEqualTo("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
		// The RFC lists 8-digit codes; authenticator apps show the last 6.
		assertThat(Totp.code(RFC_SECRET, Totp.step(Instant.ofEpochSecond(59)))).isEqualTo("287082");          // 94287082
		assertThat(Totp.code(RFC_SECRET, Totp.step(Instant.ofEpochSecond(1111111109)))).isEqualTo("081804");  // 07081804
		assertThat(Totp.code(RFC_SECRET, Totp.step(Instant.ofEpochSecond(2000000000)))).isEqualTo("279037");  // 69279037
	}

	@Test
	void acceptsOneStepOfClockDriftButNeverTheSameCodeTwice() {
		String secret = Totp.newSecret();
		Instant now = Instant.ofEpochSecond(1_800_000_000L);
		long step = Totp.step(now);
		assertThat(Totp.verify(secret, Totp.code(secret, step - 1), now, 0)).hasValue(step - 1);
		assertThat(Totp.verify(secret, Totp.code(secret, step + 1), now, 0)).hasValue(step + 1);
		assertThat(Totp.verify(secret, Totp.code(secret, step - 2), now, 0)).as("too old").isEmpty();
		assertThat(Totp.verify(secret, Totp.code(secret, step), now, step)).as("already used").isEmpty();
		assertThat(Totp.verify(secret, "12345", now, 0)).isEmpty();
		assertThat(Totp.verify(secret, null, now, 0)).isEmpty();
	}

	@Test
	void base32RoundTripsAndTheAppLinkNamesTheService() {
		String secret = Totp.newSecret();
		assertThat(secret).hasSize(32).matches("[A-Z2-7]+");
		assertThat(Totp.base32(Totp.fromBase32(secret))).isEqualTo(secret);
		assertThat(Totp.otpauthUri(secret, "staff@example.com")).startsWith("otpauth://totp/Service%20Hub%3Astaff%40example.com?secret=" + secret)
				.contains("issuer=Service%20Hub");
	}
}
