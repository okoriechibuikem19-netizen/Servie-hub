package ng.servicehub.backend.review;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import ng.servicehub.backend.ApiClient;
import ng.servicehub.backend.TestcontainersConfig;
import ng.servicehub.backend.security.LoginRateLimiter;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.json.JsonMapper;

/** Reviews: who may write them, when, the server-side rating, replies and staff hiding. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"app.security.cookie-secure=false",
		"app.login-rate-limit.max-attempts-per-ip=1000",
		"app.notifications.poll-interval=1h" })
@Import(TestcontainersConfig.class)
class ReviewIntegrationTest {

	private static final String PASSWORD = "SolarPass123";

	@LocalServerPort
	int port;
	@Autowired
	JsonMapper jsonMapper;
	@Autowired
	MongoTemplate mongo;
	@Autowired
	LoginRateLimiter loginLimiter;
	@Autowired
	PasswordEncoder passwordEncoder;

	private ApiClient ada;
	private ApiClient tola;
	private ApiClient femi;
	private String providerId;

	@BeforeEach
	void setUp() {
		loginLimiter.clear();
		for (String c : mongo.getCollectionNames()) {
			if (!List.of("schema_migrations", "categories").contains(c) && !c.startsWith("system.")) mongo.remove(new Query(), c);
		}
		ada = account("Ada Plumbing", "ada@example.com");
		tola = account("Tola Bello", "tola@example.com");
		femi = account("Femi Ade", "femi@example.com");
		providerId = profile();
	}

	private ApiClient account(String name, String email) {
		ApiClient c = new ApiClient(port, jsonMapper);
		c.fetchCsrf();
		assertThat(c.register(name, email, PASSWORD).status()).isEqualTo(201);
		return login(email);
	}

	private ApiClient login(String email) {
		ApiClient c = new ApiClient(port, jsonMapper);
		c.fetchCsrf();
		assertThat(c.login(email, PASSWORD).status()).isEqualTo(200);
		c.fetchCsrf();
		return c;
	}

	private String profile() {
		Map<String, Object> body = new HashMap<>();
		body.put("displayName", "Ada Plumbing");
		body.put("primaryCategory", "Plumber");
		body.put("bio", "Leaks, taps and pumps. Tidy work.");
		body.put("baseArea", "Yaba");
		body.put("phone", "08031111111");
		body.put("services", List.of(Map.of("category", "Plumber", "name", "Leak repair", "description", "Fix a leak.", "pricingType", "starting", "priceKobo", 1500000)));
		String id = (String) ada.post("/api/v1/providers", body).json().get("id");
		ada.post("/api/v1/providers/" + id + "/publication", Map.of("published", true));
		return id;
	}

	private static Map<String, String> key() {
		return Map.of("Idempotency-Key", UUID.randomUUID().toString());
	}

	/** A request that reached the given job status (paid unless paid=false). */
	private String job(ApiClient customer, boolean paid, String... steps) {
		Map<String, Object> body = new HashMap<>();
		body.put("providerId", providerId);
		body.put("service", "Leak repair");
		body.put("serviceCategory", "Plumber");
		body.put("answers", Map.of("requestDetails", "Kitchen tap drips."));
		body.put("area", "Yaba");
		body.put("address", "1 Example Street");
		body.put("customerName", "Customer");
		body.put("phone", "08090000000");
		String id = (String) customer.post("/api/v1/requests", body, key()).json().get("id");
		ada.post("/api/v1/requests/" + id + "/provider-response", Map.of("response", "available"));
		if (paid) {
			String ref = (String) customer.post("/api/v1/requests/" + id + "/payment-checkout", Map.of(), key()).json().get("reference");
			customer.post("/api/v1/demo-checkout/" + ref + "/outcome", Map.of("outcome", "success"));
		}
		for (String step : steps) assertThat(ada.patch("/api/v1/requests/" + id + "/job-status", Map.of("status", step)).status()).isEqualTo(200);
		return id;
	}

	private String[] done() {
		return new String[] { "accepted", "in_progress", "completed" };
	}

	private ApiClient.Result review(ApiClient who, String requestId, Object rating, String comment) {
		Map<String, Object> body = new HashMap<>();
		body.put("rating", rating);
		body.put("comment", comment);
		return who.post("/api/v1/requests/" + requestId + "/review", body);
	}

	private Map<String, Object> publicProfile() {
		return new ApiClient(port, jsonMapper).get("/api/v1/providers/" + providerId).json();
	}

	@Test
	void onlyThePayingCustomerCanReviewAndOnlyAfterTheJobIsDone() {
		String agreed = job(tola, true, "accepted");
		assertThat(review(tola, agreed, 5, "Great").status()).as("job not finished").isEqualTo(409);

		String unpaid = job(femi, false);
		assertThat(review(femi, unpaid, 5, "Great").status()).as("never connected").isEqualTo(409);

		String finished = job(tola, true, done());
		assertThat(review(ada, finished, 5, "I am great").status()).as("the artisan").isEqualTo(404);
		assertThat(review(femi, finished, 1, "Bad").status()).as("another customer").isEqualTo(404);
		assertThat(review(tola, finished, 6, "Too many stars").status()).isEqualTo(400);
		assertThat(review(tola, finished, 4, "Call me on 0803 555 1234").status()).as("no contact details").isEqualTo(400);

		ApiClient.Result created = review(tola, finished, 4, "Fixed the leak quickly and cleaned up.");
		assertThat(created.status()).isEqualTo(201);
		assertThat(created.json()).containsEntry("authorName", "Tola B.").containsEntry("rating", 4);
		assertThat(review(tola, finished, 5, "Changing my mind").status()).as("one per request").isEqualTo(409);
		assertThat(mongo.count(new Query(), "reviews")).isEqualTo(1);
	}

	@Test
	void theRatingIsCalculatedOnTheServerAndStaffCanHideAbuse() {
		review(tola, job(tola, true, done()), 4, "Good work.");
		review(femi, job(femi, true, done()), 1, "Rude and useless, worst ever!!!");
		assertThat(publicProfile()).containsEntry("rating", 2.5).containsEntry("reviewCount", 2);

		// The rating can't be written through the profile.
		Map<String, Object> sneaky = new HashMap<>(Map.of("bio", "Leaks, taps and pumps. Tidy work."));
		sneaky.put("rating", 5.0);
		sneaky.put("ratingAverage", 5.0);
		ada.patch("/api/v1/providers/" + providerId, sneaky);
		assertThat(publicProfile()).containsEntry("rating", 2.5);

		mongo.getCollection("users").insertOne(new Document("email", "staff@example.com").append("fullName", "Staff").append("passwordHash",
				passwordEncoder.encode(PASSWORD)).append("roles", List.of("CUSTOMER", "ADMIN")).append("enabled", true));
		ApiClient staff = login("staff@example.com");
		String abusive = (String) staff.getList("/api/v1/admin/reviews?status=low").getFirst().get("requestId");
		assertThat(tola.post("/api/v1/admin/reviews/" + abusive + "/visibility", Map.of("hidden", true, "reason", "abuse")).status()).isEqualTo(403);
		assertThat(staff.post("/api/v1/admin/reviews/" + abusive + "/visibility", Map.of("hidden", true)).status()).as("reason needed").isEqualTo(400);
		staff.post("/api/v1/admin/reviews/" + abusive + "/visibility", Map.of("hidden", true, "reason", "Abusive language"));

		assertThat(publicProfile()).containsEntry("rating", 4.0).containsEntry("reviewCount", 1);
		assertThat(new ApiClient(port, jsonMapper).getList("/api/v1/providers/" + providerId + "/reviews")).extracting(r -> r.get("comment"))
				.containsExactly("Good work.");

		staff.post("/api/v1/admin/reviews/" + abusive + "/visibility", Map.of("hidden", false));
		assertThat(publicProfile()).containsEntry("rating", 2.5).containsEntry("reviewCount", 2);
	}

	@Test
	void theArtisanCanReplyOnce() {
		String finished = job(tola, true, done());
		review(tola, finished, 3, "Good, but arrived late.");
		assertThat(femi.post("/api/v1/reviews/" + finished + "/reply", Map.of("text", "Not mine")).status()).isEqualTo(404);
		assertThat(tola.post("/api/v1/reviews/" + finished + "/reply", Map.of("text", "Replying to myself")).status()).isEqualTo(404);
		assertThat(ada.post("/api/v1/reviews/" + finished + "/reply", Map.of("text", "Sorry about the traffic on Third Mainland Bridge.")).json())
				.extracting(r -> ((Map<?, ?>) r.get("reply")).get("text")).isEqualTo("Sorry about the traffic on Third Mainland Bridge.");
		assertThat(ada.post("/api/v1/reviews/" + finished + "/reply", Map.of("text", "A second reply")).status()).isEqualTo(409);
		assertThat(tola.get("/api/v1/requests/" + finished + "/review").json()).containsEntry("rating", 3);
		assertThat(new ApiClient(port, jsonMapper).getList("/api/v1/providers/" + providerId + "/reviews").getFirst()).containsKey("reply");
	}
}
