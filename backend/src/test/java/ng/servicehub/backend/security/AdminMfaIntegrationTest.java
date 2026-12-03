package ng.servicehub.backend.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import ng.servicehub.backend.ApiClient;
import ng.servicehub.backend.TestcontainersConfig;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.json.JsonMapper;

/** Staff two-step login, switched on as in production. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"app.security.cookie-secure=false",
		"app.security.admin-mfa-required=true",
		"app.login-rate-limit.max-attempts-per-ip=1000" })
@Import(TestcontainersConfig.class)
class AdminMfaIntegrationTest {

	private static final String PASSWORD = "SolarPass123";

	@LocalServerPort
	int port;
	@Autowired
	JsonMapper jsonMapper;
	@Autowired
	MongoTemplate mongo;
	@Autowired
	PasswordEncoder passwordEncoder;
	@Autowired
	LoginRateLimiter loginLimiter;

	@BeforeEach
	void setUp() {
		loginLimiter.clear();
		for (String c : List.of("users", "sessions", "admin_mfa", "audit_events")) mongo.remove(new Query(), c);
		mongo.getCollection("users").insertOne(new Document("email", "staff@example.com").append("fullName", "Staff").append("passwordHash",
				passwordEncoder.encode(PASSWORD)).append("roles", List.of("CUSTOMER", "ADMIN")).append("enabled", true));
	}

	private ApiClient login(String email) {
		ApiClient c = new ApiClient(port, jsonMapper);
		c.fetchCsrf();
		assertThat(c.login(email, PASSWORD).status()).isEqualTo(200);
		c.fetchCsrf();
		return c;
	}

	private static String codeAt(String secret, long stepOffset) {
		return Totp.code(secret, Totp.step(Instant.now()) + stepOffset);
	}

	@Test
	void staffMustSetUpAndEnterACodeBeforeUsingTheAdminArea() {
		ApiClient staff = login("staff@example.com");
		ApiClient.Result blocked = staff.get("/api/v1/admin/stats");
		assertThat(blocked.status()).isEqualTo(403);
		assertThat(blocked.json()).containsEntry("code", "MFA_SETUP_REQUIRED");
		assertThat(staff.get("/api/v1/admin/mfa").json()).containsEntry("required", true).containsEntry("enabled", false);

		Map<String, Object> setup = staff.post("/api/v1/admin/mfa/setup", Map.of()).json();
		String secret = (String) setup.get("secret");
		assertThat((String) setup.get("otpauthUri")).startsWith("otpauth://totp/");
		// The secret is never stored readable.
		assertThat(mongo.findOne(new Query(), Document.class, "admin_mfa").getString("secretEncrypted")).doesNotContain(secret);

		assertThat(staff.post("/api/v1/admin/mfa/enable", Map.of("code", "000000")).status()).as("wrong code").isEqualTo(400);
		assertThat(staff.post("/api/v1/admin/mfa/enable", Map.of("code", codeAt(secret, 0))).json()).containsEntry("enabled", true).containsEntry("verified", true);
		assertThat(staff.get("/api/v1/admin/stats").status()).isEqualTo(200);

		// A new login session must enter a fresh code; the old one can't be replayed.
		ApiClient again = login("staff@example.com");
		ApiClient.Result needsCode = again.get("/api/v1/admin/stats");
		assertThat(needsCode.json()).containsEntry("code", "MFA_REQUIRED");
		assertThat(again.post("/api/v1/admin/mfa/verify", Map.of("code", codeAt(secret, 0))).status()).as("same code twice").isEqualTo(400);
		assertThat(again.post("/api/v1/admin/mfa/verify", Map.of("code", codeAt(secret, 1))).status()).isEqualTo(200);
		assertThat(again.get("/api/v1/admin/stats").status()).isEqualTo(200);

		// Refused calls are recorded too.
		assertThat(mongo.count(Query.query(Criteria.where("action").is("admin.request").and("details.status").is("403")), "audit_events")).isGreaterThanOrEqualTo(2);
		assertThat(staff.post("/api/v1/admin/mfa/setup", Map.of()).status()).as("can't silently replace an active secret").isEqualTo(409);
	}

	@Test
	void customersCannotReachTheTwoStepEndpoints() {
		ApiClient customer = new ApiClient(port, jsonMapper);
		customer.fetchCsrf();
		customer.register("Tola Bello", "tola@example.com", PASSWORD);
		customer = login("tola@example.com");
		assertThat(customer.get("/api/v1/admin/mfa").status()).isEqualTo(403);
		assertThat(customer.post("/api/v1/admin/mfa/setup", Map.of()).status()).isEqualTo(403);
	}
}
