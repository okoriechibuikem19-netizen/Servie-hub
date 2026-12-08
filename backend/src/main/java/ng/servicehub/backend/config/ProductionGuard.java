package ng.servicehub.backend.config;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * With the "prod" profile, the server refuses to start while any
 * development shortcut is still switched on, and lists every problem at once.
 * This is how "no mock paths in production" is enforced, rather than hoped for.
 *
 * With the "demo" profile (the free online demo), real money is the thing that
 * must never happen: only simulated payments or Paystack TEST keys, plus the same
 * security settings as production and image storage that survives a restart.
 */
@Component
@Profile({ "prod", "demo" })
public class ProductionGuard implements InitializingBean {

	private static final Logger log = LoggerFactory.getLogger(ProductionGuard.class);

	private final Environment env;

	public ProductionGuard(Environment env) {
		this.env = env;
	}

	@Override
	public void afterPropertiesSet() {
		boolean prod = env.acceptsProfiles(Profiles.of("prod"));
		List<String> problems = prod ? problems(env) : demoProblems(env);
		if (!problems.isEmpty()) {
			throw new IllegalStateException("Refusing to start in " + (prod ? "production" : "the demo") + ":\n - " + String.join("\n - ", problems));
		}
		for (String warning : warnings(env)) log.warn(warning);
	}

	/** Every reason this is not safe as a PUBLIC demo (empty = fine). Real money is never allowed. */
	public static List<String> demoProblems(Environment env) {
		List<String> p = new ArrayList<>();
		String provider = env.getProperty("payments.provider", "simulated");
		String key = env.getProperty("payments.paystack.secret-key", "");
		if (!"simulated".equals(provider) && !"paystack".equals(provider)) p.add("PAYMENTS_PROVIDER must be simulated (or paystack with a TEST key)");
		if ("paystack".equals(provider) && !key.startsWith("sk_test_")) p.add("The demo only accepts a Paystack TEST key (sk_test_...); real money is never taken in the demo");
		if (env.getProperty("payments.paystack.allow-live", Boolean.class, false)) p.add("PAYSTACK_ALLOW_LIVE must be false in the demo");
		if (!env.getProperty("app.security.cookie-secure", Boolean.class, true)) p.add("COOKIE_SECURE must be true (cookies only over HTTPS)");
		if (!env.getProperty("app.public-url", "").startsWith("https://")) p.add("PUBLIC_URL must be the https:// address of the frontend (e.g. https://servicehub-demo-mauve.vercel.app)");
		if (!env.getProperty("app.security.admin-mfa-required", Boolean.class, true)) p.add("app.security.admin-mfa-required must be true (two-step login for staff)");
		if (env.getProperty("app.mfa.encryption-key", "").isBlank()) p.add("MFA_ENCRYPTION_KEY is not set (32 random bytes, base64)");
		if (env.getProperty("app.rate-limits.enabled", Boolean.class, true) == Boolean.FALSE) p.add("app.rate-limits.enabled must be true");
		String uri = env.getProperty("spring.mongodb.uri", "");
		if (uri.contains("localhost") || uri.contains("127.0.0.1")) p.add("MONGODB_URI must be the Atlas connection string (mongodb+srv://...), set as an environment variable");
		if (!"cloudinary".equals(env.getProperty("app.storage.provider"))) p.add("IMAGE_STORAGE must be cloudinary (Render's disk is wiped on every restart and redeploy)");
		else if (env.getProperty("app.storage.cloudinary.url", "").isBlank()) p.add("CLOUDINARY_URL is not set");
		boolean smtp = "smtp".equals(env.getProperty("app.mail.mode"));
		if (smtp && env.getProperty("spring.mail.host", "").isBlank()) p.add("MAIL_MODE is smtp but SPRING_MAIL_HOST is not set");
		if (!smtp && env.getProperty("app.security.require-verified-email", Boolean.class, true))
			p.add("With MAIL_MODE=log nobody receives the confirmation email. Set up SMTP (DEPLOYMENT.md) or set REQUIRE_VERIFIED_EMAIL=false for the demo");
		return p;
	}

	/** Worth knowing at startup, but not a reason to refuse to start. */
	public static List<String> warnings(Environment env) {
		List<String> w = new ArrayList<>();
		String port = env.getProperty("spring.mail.port", "");
		if ("smtp".equals(env.getProperty("app.mail.mode")) && List.of("25", "465", "587").contains(port))
			w.add("SPRING_MAIL_PORT is " + port + ": Render's FREE plan blocks outgoing ports 25, 465 and 587, so email will fail there. Use port 2525 if your mail provider offers it.");
		if (!env.getProperty("app.admin.bootstrap-email", "").isBlank())
			w.add("ADMIN_BOOTSTRAP_EMAIL is set. Remove it once the first admin exists.");
		return w;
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
