package ng.servicehub.backend.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** The prod profile refuses development settings, and accepts a real setup. */
class ProductionGuardTest {

	private static MockEnvironment safe() {
		return new MockEnvironment()
				.withProperty("payments.provider", "paystack")
				.withProperty("payments.paystack.secret-key", "sk_live_example")
				.withProperty("app.demo-data.enabled", "false")
				.withProperty("app.mail.mode", "smtp")
				.withProperty("spring.mail.host", "smtp.example.ng")
				.withProperty("app.security.cookie-secure", "true")
				.withProperty("app.public-url", "https://servicehub.ng")
				.withProperty("app.security.admin-mfa-required", "true")
				.withProperty("app.mfa.encryption-key", "c29tZS1yZWFsLTMyLWJ5dGUta2V5LWZvci10ZXN0cyE=")
				.withProperty("spring.mongodb.uri", "mongodb+srv://cluster.example.net/servicehub");
	}

	@Test
	void aRealProductionSetupPasses() {
		assertThat(ProductionGuard.problems(safe())).isEmpty();
	}

	@Test
	void everyDevelopmentShortcutIsNamed() {
		MockEnvironment dev = new MockEnvironment()
				.withProperty("payments.provider", "simulated")
				.withProperty("app.demo-data.enabled", "true")
				.withProperty("app.mail.mode", "log")
				.withProperty("app.security.cookie-secure", "false")
				.withProperty("app.public-url", "http://127.0.0.1:5173")
				.withProperty("app.security.admin-mfa-required", "false")
				.withProperty("app.rate-limits.enabled", "false")
				.withProperty("app.admin.bootstrap-email", "owner@example.com")
				.withProperty("spring.mongodb.uri", "mongodb://localhost:27018/servicehub?replicaSet=rs0");
		assertThat(ProductionGuard.problems(dev)).hasSize(11).anySatisfy(p -> assertThat(p).contains("PAYMENTS_PROVIDER"))
				.anySatisfy(p -> assertThat(p).contains("demo-data")).anySatisfy(p -> assertThat(p).contains("MAIL_MODE"))
				.anySatisfy(p -> assertThat(p).contains("COOKIE_SECURE")).anySatisfy(p -> assertThat(p).contains("https://"))
				.anySatisfy(p -> assertThat(p).contains("admin-mfa-required")).anySatisfy(p -> assertThat(p).contains("MFA_ENCRYPTION_KEY"))
				.anySatisfy(p -> assertThat(p).contains("ADMIN_BOOTSTRAP_EMAIL")).anySatisfy(p -> assertThat(p).contains("MONGODB_URI"));
	}

	@Test
	void aPaystackTestKeyIsNotProduction() {
		assertThat(ProductionGuard.problems(safe().withProperty("payments.paystack.secret-key", "sk_test_abc"))).singleElement().asString().contains("TEST key");
	}
}
