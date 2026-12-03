package ng.servicehub.backend.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import ng.servicehub.backend.ApiClient;
import ng.servicehub.backend.TestcontainersConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import tools.jackson.databind.json.JsonMapper;

/** Shared rate limits (stored in MongoDB), switched on here. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"app.security.cookie-secure=false",
		"app.rate-limits.enabled=true",
		"app.login-rate-limit.max-attempts-per-ip=1000" })
@Import(TestcontainersConfig.class)
class RateLimitIntegrationTest {

	@LocalServerPort
	int port;
	@Autowired
	JsonMapper jsonMapper;
	@Autowired
	MongoTemplate mongo;
	@Autowired
	LoginRateLimiter loginLimiter;

	@BeforeEach
	void clean() {
		loginLimiter.clear();
		for (String c : List.of("users", "sessions", "contact_submissions", "rate_limits", "outbox_events")) mongo.remove(new Query(), c);
	}

	private ApiClient client() {
		ApiClient c = new ApiClient(port, jsonMapper);
		c.fetchCsrf();
		return c;
	}

	@Test
	void registrationsPerIpAreLimitedAndTheAnswerSaysWhenToRetry() {
		ApiClient c = client();
		for (int i = 1; i <= 10; i++) assertThat(c.register("Person " + i, "p" + i + "@example.com", "SolarPass123").status()).isEqualTo(201);
		ApiClient.Result eleventh = c.register("Person 11", "p11@example.com", "SolarPass123");
		assertThat(eleventh.status()).isEqualTo(429);
		assertThat(eleventh.json()).containsEntry("code", "TOO_MANY_ATTEMPTS");
		assertThat(Long.parseLong(eleventh.header("Retry-After"))).isBetween(1L, 3600L);
		assertThat(mongo.count(new Query(), "users")).isEqualTo(10);
	}

	@Test
	void theContactFormTakesFivePerHourFromOneAddress() {
		ApiClient c = client();
		Map<String, String> form = Map.of("name", "Kemi Ade", "email", "kemi@example.com", "message", "How do refunds work for the fee?");
		for (int i = 1; i <= 5; i++) assertThat(c.post("/api/v1/contact", form).status()).isEqualTo(202);
		assertThat(c.post("/api/v1/contact", form).status()).isEqualTo(429);
		assertThat(mongo.count(new Query(), "contact_submissions")).isEqualTo(5);
	}

	@Test
	void countsAreSharedThroughTheDatabaseNotKeptPerServer() {
		ApiClient c = client();
		for (int i = 1; i <= 5; i++) c.post("/api/v1/contact", Map.of("name", "Kemi Ade", "email", "kemi@example.com", "message", "Question number " + i + " here."));
		// What a second server would see: the count lives in MongoDB with an expiry.
		var bucket = mongo.findOne(new Query(), org.bson.Document.class, "rate_limits");
		assertThat(bucket.getString("_id")).startsWith("rl:contact-form:ip:");
		assertThat(bucket.get("count", Number.class).longValue()).isEqualTo(5);
		assertThat(bucket.getDate("expiresAt")).isInTheFuture();
	}
}
