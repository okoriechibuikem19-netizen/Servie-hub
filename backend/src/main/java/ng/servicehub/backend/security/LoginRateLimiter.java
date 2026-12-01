package ng.servicehub.backend.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import ng.servicehub.backend.user.Emails;
import org.springframework.stereotype.Component;

/**
 * Slows down password guessing with two sliding-window counters:
 * <ul>
 *   <li>per email: wrong passwords for one account (stops guessing one person's password);</li>
 *   <li>per IP: all login attempts from one address (stops one machine trying many accounts).</li>
 * </ul>
 * A successful login clears that email's failures.
 *
 * Limitation: counters live in this server's memory. They reset on restart
 * and are not shared if you run several servers; move them to MongoDB or Redis then.
 */
@Component
public class LoginRateLimiter {

	private final LoginRateLimitProperties limits;
	private final Clock clock;
	private final Map<String, Deque<Instant>> failuresByEmail = new ConcurrentHashMap<>();
	private final Map<String, Deque<Instant>> attemptsByIp = new ConcurrentHashMap<>();

	public LoginRateLimiter(LoginRateLimitProperties limits, Clock clock) {
		this.limits = limits;
		this.clock = clock;
	}

	/** How long the caller must wait, or empty if this attempt may go ahead. */
	public Optional<Duration> blockedFor(String ip, String email) {
		Instant now = clock.instant();
		Optional<Duration> byIp = waitTime(attemptsByIp, ip, limits.maxAttemptsPerIp(), now);
		Optional<Duration> byEmail = waitTime(failuresByEmail, Emails.normalize(email), limits.maxFailuresPerEmail(), now);
		if (byIp.isPresent() && byEmail.isPresent()) {
			return Optional.of(byIp.get().compareTo(byEmail.get()) >= 0 ? byIp.get() : byEmail.get());
		}
		return byIp.isPresent() ? byIp : byEmail;
	}

	public void recordAttempt(String ip) {
		record(attemptsByIp, ip);
	}

	public void recordFailure(String email) {
		record(failuresByEmail, Emails.normalize(email));
	}

	public void recordSuccess(String email) {
		failuresByEmail.remove(Emails.normalize(email));
	}

	/** Forgets all counters. Used by tests so one test's attempts cannot block another's. */
	public void clear() {
		failuresByEmail.clear();
		attemptsByIp.clear();
	}

	private void record(Map<String, Deque<Instant>> counters, String key) {
		Instant now = clock.instant();
		counters.compute(key, (k, times) -> {
			Deque<Instant> list = times == null ? new ArrayDeque<>() : times;
			prune(list, now);
			list.addLast(now);
			return list;
		});
	}

	private Optional<Duration> waitTime(Map<String, Deque<Instant>> counters, String key, int max, Instant now) {
		Duration[] wait = { null };
		counters.computeIfPresent(key, (k, times) -> {
			prune(times, now);
			if (times.size() >= max) {
				// Blocked until the oldest counted attempt falls out of the window.
				wait[0] = Duration.between(now, times.peekFirst().plus(limits.window()));
			}
			return times.isEmpty() ? null : times;
		});
		return Optional.ofNullable(wait[0]);
	}

	private void prune(Deque<Instant> times, Instant now) {
		Instant cutoff = now.minus(limits.window());
		while (!times.isEmpty() && !times.peekFirst().isAfter(cutoff)) {
			times.pollFirst();
		}
	}
}
