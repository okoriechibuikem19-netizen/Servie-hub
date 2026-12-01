package ng.servicehub.backend.security;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Login limits, set under {@code app.login-rate-limit} in application.yml.
 *
 * @param maxFailuresPerEmail wrong-password attempts allowed for one email within the window
 * @param maxAttemptsPerIp    login attempts (right or wrong) allowed from one IP address within the window
 * @param window              how far back attempts are counted
 */
@ConfigurationProperties("app.login-rate-limit")
public record LoginRateLimitProperties(int maxFailuresPerEmail, int maxAttemptsPerIp, Duration window) {

	public LoginRateLimitProperties {
		if (maxFailuresPerEmail <= 0) maxFailuresPerEmail = 5;
		if (maxAttemptsPerIp <= 0) maxAttemptsPerIp = 30;
		if (window == null) window = Duration.ofMinutes(15);
	}
}
