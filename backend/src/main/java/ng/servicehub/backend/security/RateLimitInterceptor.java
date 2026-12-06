package ng.servicehub.backend.security;

import java.time.Duration;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Server-side rate limits for the actions people (or bots) could abuse.
 * Counted per account when logged in, otherwise per IP address, in MongoDB
 * (shared by all servers). Over the limit → 429 TOO_MANY_ATTEMPTS with a
 * Retry-After header.
 *
 * Also in place elsewhere: wrong passwords per email (LoginRateLimiter) and
 * chat messages per minute per conversation (ConversationService).
 *
 * Behind a proxy, set server.forward-headers-strategy (the prod profile does)
 * so the IP is the visitor's, not the proxy's.
 */
@Configuration
public class RateLimitInterceptor implements HandlerInterceptor, WebMvcConfigurer {

	enum Key { IP, ACCOUNT }

	record Rule(String name, String method, String pattern, int limit, Duration window, Key key) {
	}

	/** The rules, in one place. Edit here to tune them. */
	static final List<Rule> RULES = List.of(
			new Rule("register", "POST", "/api/v1/auth/register", 10, Duration.ofHours(1), Key.IP),
			new Rule("forgot-password", "POST", "/api/v1/auth/password-reset", 5, Duration.ofHours(1), Key.IP),
			new Rule("reset-password", "POST", "/api/v1/auth/reset-password", 10, Duration.ofHours(1), Key.IP),
			new Rule("verify-email", "POST", "/api/v1/auth/verify-email", 20, Duration.ofHours(1), Key.IP),
			new Rule("resend-verification", "POST", "/api/v1/auth/resend-verification", 5, Duration.ofHours(1), Key.ACCOUNT),
			new Rule("login-ip", "POST", "/api/v1/auth/login", 60, Duration.ofMinutes(15), Key.IP),
			new Rule("search", "GET", "/api/v1/providers", 300, Duration.ofMinutes(1), Key.IP),
			new Rule("request", "POST", "/api/v1/requests", 20, Duration.ofHours(1), Key.ACCOUNT),
			new Rule("reply", "POST", "/api/v1/requests/*/provider-response", 120, Duration.ofHours(1), Key.ACCOUNT),
			new Rule("checkout", "POST", "/api/v1/requests/*/payment-checkout", 10, Duration.ofHours(1), Key.ACCOUNT),
			new Rule("verify-payment", "POST", "/api/v1/payments/*/verify", 60, Duration.ofHours(1), Key.ACCOUNT),
			new Rule("demo-payment", "POST", "/api/v1/demo-checkout/*/outcome", 30, Duration.ofHours(1), Key.ACCOUNT),
			new Rule("webhook", "POST", "/api/v1/payments/webhook", 600, Duration.ofMinutes(1), Key.IP),
			new Rule("contact-details", "GET", "/api/v1/requests/*/contact", 120, Duration.ofHours(1), Key.ACCOUNT),
			// Chat: ConversationService also caps bursts per minute; this caps a whole hour across all chats.
			new Rule("chat", "POST", "/api/v1/requests/*/messages", 200, Duration.ofHours(1), Key.ACCOUNT),
			new Rule("job-status", "PATCH", "/api/v1/requests/*/job-status", 60, Duration.ofHours(1), Key.ACCOUNT),
			new Rule("support", "POST", "/api/v1/requests/*/support", 5, Duration.ofDays(1), Key.ACCOUNT),
			new Rule("contact-form", "POST", "/api/v1/contact", 5, Duration.ofHours(1), Key.IP),
			new Rule("upload", "POST", "/api/v1/work-images", 60, Duration.ofHours(1), Key.ACCOUNT),
			new Rule("review", "POST", "/api/v1/requests/*/review", 10, Duration.ofDays(1), Key.ACCOUNT),
			new Rule("mfa", "POST", "/api/v1/admin/mfa/*", 10, Duration.ofMinutes(15), Key.ACCOUNT));

	private final RateLimiter limiter;
	private final boolean enabled;
	private final AntPathMatcher paths = new AntPathMatcher();

	public RateLimitInterceptor(RateLimiter limiter, @Value("${app.rate-limits.enabled:true}") boolean enabled) {
		this.limiter = limiter;
		this.enabled = enabled;
	}

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(this).addPathPatterns("/api/**").order(-100); // before the other interceptors
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		if (!enabled) return true;
		String path = request.getRequestURI();
		for (Rule rule : RULES) {
			if (!rule.method().equals(request.getMethod()) || !paths.match(rule.pattern(), path)) continue;
			String who = rule.key() == Key.ACCOUNT ? account() : null;
			String key = "rl:" + rule.name() + ":" + (who != null ? "acct:" + who : "ip:" + request.getRemoteAddr());
			RateLimiter.Decision decision = limiter.hit(key, rule.limit(), rule.window());
			if (!decision.allowed()) {
				long minutes = Math.max(1, (decision.retryAfter().toSeconds() + 59) / 60);
				throw new ApiException(ErrorCode.TOO_MANY_ATTEMPTS, "Too many requests. Please try again in " + minutes + (minutes == 1 ? " minute." : " minutes."),
						List.of(), decision.retryAfter());
			}
		}
		return true;
	}

	private static String account() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		return auth != null && auth.getPrincipal() instanceof AppUserDetails user ? user.id() : null;
	}
}
