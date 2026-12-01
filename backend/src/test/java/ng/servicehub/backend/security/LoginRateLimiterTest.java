package ng.servicehub.backend.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

/** Unit tests with a controllable clock: no Spring, no database. */
class LoginRateLimiterTest {

	private static final class MutableClock extends Clock {
		private Instant now = Instant.parse("2026-12-01T09:00:00Z");

		void advance(Duration duration) {
			now = now.plus(duration);
		}

		@Override
		public Instant instant() {
			return now;
		}

		@Override
		public java.time.ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(java.time.ZoneId zone) {
			return this;
		}
	}

	private final MutableClock clock = new MutableClock();
	private final LoginRateLimiter limiter = new LoginRateLimiter(new LoginRateLimitProperties(3, 10, Duration.ofMinutes(15)), clock);

	@Test
	void blocksAnEmailAfterTooManyFailuresUntilTheWindowPasses() {
		for (int i = 0; i < 3; i++) limiter.recordFailure("ada@example.com");

		assertThat(limiter.blockedFor("1.1.1.1", "ADA@example.com")).hasValue(Duration.ofMinutes(15));
		clock.advance(Duration.ofMinutes(10));
		assertThat(limiter.blockedFor("1.1.1.1", "ada@example.com")).hasValue(Duration.ofMinutes(5));
		clock.advance(Duration.ofMinutes(5));
		assertThat(limiter.blockedFor("1.1.1.1", "ada@example.com")).isEmpty();
	}

	@Test
	void successClearsFailuresForThatEmail() {
		limiter.recordFailure("ada@example.com");
		limiter.recordFailure("ada@example.com");
		limiter.recordSuccess("ada@example.com");
		limiter.recordFailure("ada@example.com");

		assertThat(limiter.blockedFor("1.1.1.1", "ada@example.com")).isEmpty();
	}

	@Test
	void blocksAnIpThatTriesTooManyLogins() {
		for (int i = 0; i < 10; i++) limiter.recordAttempt("2.2.2.2");

		assertThat(limiter.blockedFor("2.2.2.2", "anyone@example.com")).isPresent();
		assertThat(limiter.blockedFor("3.3.3.3", "anyone@example.com")).isEmpty();
	}
}
