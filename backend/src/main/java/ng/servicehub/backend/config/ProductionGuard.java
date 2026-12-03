package ng.servicehub.backend.config;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * With the "prod" profile, the server refuses to start while any
 * development shortcut is still switched on, and lists every problem at once.
 * This is how "no mock paths in production" is enforced, rather than hoped for.
 */
@Component
@Profile("prod")
public class ProductionGuard implements InitializingBean {

	private final Environment env;

	public ProductionGuard(Environment env) {
		this.env = env;
	}

	@Override
	public void afterPropertiesSet() {
		List<String> problems = problems(env);
		if (!problems.isEmpty()) {
			throw new IllegalStateException("Refusing to start in production:\n - " + String.join("\n - ", problems));
		}
	}

	/** Every reason this configuration is not safe for real users (empty = fine). */
	public static List<String> problems(Environment env) {
		List<String> p = new ArrayList<>();
		if (!"paystack".equals(env.getProperty("payments.provider"))) p.add("PAYMENTS_PROVIDER must be paystack (the simulated gateway takes no real money)");
		if (env.getProperty("payments.paystack.secret-key", "").startsWith("sk_test_")) p.add("PAYSTACK_SECRET_KEY is a TEST key (sk_test_); real payments need sk_live_ and PAYSTACK_ALLOW_LIVE=true");
		if (env.getProperty("app.demo-data.enabled", Boolean.class, false)) p.add("app.demo-data.enabled must be false (no fictional artisans in production)");
		if (!"smtp".equals(env.getProperty("app.mail.mode"))) p.add("MAIL_MODE must be smtp (log mode sends no email)");
		if (env.getProperty("spring.mail.host", "").isBlank()) p.add("SPRING_MAIL_HOST is not set");
		if (!env.getProperty("app.security.cookie-secure", Boolean.class, true)) p.add("COOKIE_SECURE must be true (cookies only over HTTPS)");
		if (!env.getProperty("app.public-url", "").startsWith("https://")) p.add("PUBLIC_URL must start with https://");
		if (!env.getProperty("app.security.admin-mfa-required", Boolean.class, true)) p.add("app.security.admin-mfa-required must be true (two-step login for staff)");
		String mfaKey = env.getProperty("app.mfa.encryption-key", "");
		if (mfaKey.isBlank()) p.add("MFA_ENCRYPTION_KEY is not set (32 random bytes, base64)");
		if (!env.getProperty("app.security.require-verified-email", Boolean.class, true)) p.add("app.security.require-verified-email must be true");
		if (env.getProperty("app.rate-limits.enabled", Boolean.class, true) == Boolean.FALSE) p.add("app.rate-limits.enabled must be true");
		if (env.getProperty("app.admin.bootstrap-email", "").isBlank() == false) p.add("ADMIN_BOOTSTRAP_EMAIL is still set; remove it once the first admin exists");
		if (env.getProperty("spring.mongodb.uri", "").contains("localhost:27018")) p.add("MONGODB_URI still points at the local development database");
		return p;
	}
}
