package ng.servicehub.backend;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import ng.servicehub.backend.security.LoginRateLimiter;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stage 7 gate: the whole marketplace once, end to end, with two customers,
 * two artisans and staff, and a permission matrix for the paid request at
 * every important moment. Uses the simulated gateway.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"app.security.cookie-secure=false",
		"app.login-rate-limit.max-attempts-per-ip=1000",
		"app.notifications.poll-interval=1h" })
@Import(TestcontainersConfig.class)
class JourneyIntegrationTest {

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

	private static Map<String, String> key() {
		return Map.of("Idempotency-Key", UUID.randomUUID().toString());
	}

	private String profile(ApiClient owner, String name, String phone) {
		Map<String, Object> body = new HashMap<>();
		body.put("displayName", name);
		body.put("primaryCategory", "Plumber");
		body.put("bio", "Leaks, taps and pumps. Tidy work.");
		body.put("baseArea", "Yaba");
		body.put("serviceAreas", List.of("Yaba", "Surulere"));
		body.put("phone", phone);
		body.put("services", List.of(Map.of("category", "Plumber", "name", "Leak repair", "description", "Fix a leaking pipe or tap.", "pricingType", "starting", "priceKobo", 1500000)));
		String id = (String) owner.post("/api/v1/providers", body).json().get("id");
		owner.post("/api/v1/providers/" + id + "/publication", Map.of("published", true));
		return id;
	}

	private String request(ApiClient customer, String providerId, String phone) {
		Map<String, Object> body = new HashMap<>();
		body.put("providerId", providerId);
		body.put("service", "Leak repair");
		body.put("serviceCategory", "Plumber");
		body.put("answers", Map.of("requestDetails", "Kitchen tap drips all night."));
		body.put("area", "Surulere");
		body.put("address", "7 Private Close");
		body.put("customerName", "Customer");
		body.put("phone", phone);
		return (String) customer.post("/api/v1/requests", body, key()).json().get("id");
	}

	/** Who may do what with request r1 (customer c1 ↔ artisan a1), checked against real HTTP answers. */
	private void permissionMatrix(String r1, Map<String, ApiClient> actors, Map<String, Integer> contactExpect) {
		for (var entry : actors.entrySet()) {
			String who = entry.getKey();
			ApiClient c = entry.getValue();
			int view = c.get("/api/v1/requests/" + r1).status();
			int contact = c.get("/api/v1/requests/" + r1 + "/contact").status();
			assertThat(view).as(who + " views request").isEqualTo(who.equals("c1") || who.equals("a1") ? 200 : who.equals("anonymous") ? 401 : 404);
			assertThat(contact).as(who + " reads contacts").isEqualTo(contactExpect.get(who));
			if (!who.equals("c1")) {
				assertThat(c.post("/api/v1/requests/" + r1 + "/payment-checkout", Map.of(), key()).status()).as(who + " pays for someone else").isIn(401, 403, 404);
				assertThat(c.post("/api/v1/requests/" + r1 + "/cancel", Map.of()).status()).as(who + " cancels").isIn(401, 403, 404);
			}
			if (!who.equals("a1")) {
				assertThat(c.post("/api/v1/requests/" + r1 + "/provider-response", Map.of("response", "declined")).status()).as(who + " replies").isIn(401, 403, 404);
			}
		}
	}

	@Test
	void theWholeMarketplaceWorksAndEveryoneSeesOnlyWhatTheyShould() {
		loginLimiter.clear();
		// Empty every collection but keep indexes, migrations and the seeded categories.
		for (String c : mongo.getCollectionNames()) {
			if (!List.of("schema_migrations", "categories").contains(c) && !c.startsWith("system.")) mongo.remove(new Query(), c);
		}
		ApiClient a1 = account("Ada Plumbing", "ada@example.com");
		ApiClient a2 = account("Bayo Fixes", "bayo@example.com");
		ApiClient c1 = account("Tola Bello", "tola@example.com");
		ApiClient c2 = account("Femi Ade", "femi@example.com");
		mongo.getCollection("users").insertOne(new Document("email", "staff@example.com").append("fullName", "Staff").append("passwordHash",
				passwordEncoder.encode(PASSWORD)).append("roles", List.of("CUSTOMER", "ADMIN")).append("enabled", true));
		ApiClient staff = login("staff@example.com");
		ApiClient anonymous = new ApiClient(port, jsonMapper);
		anonymous.fetchCsrf();

		String p1 = profile(a1, "Ada Plumbing", "08031111111");
		String p2 = profile(a2, "Bayo Fixes", "08032222222");
		String r1 = request(c1, p1, "08091111111");
		String r2 = request(c2, p2, "08092222222");

		Map<String, ApiClient> actors = new LinkedHashMap<>();
		actors.put("c1", c1);
		actors.put("a1", a1);
		actors.put("c2", c2);
		actors.put("a2", a2);
		actors.put("staff", staff);
		actors.put("anonymous", anonymous);

		// 1. Requested: nobody gets contacts.
		permissionMatrix(r1, actors, Map.of("c1", 403, "a1", 403, "c2", 404, "a2", 404, "staff", 404, "anonymous", 401));

		// 2. Available but unpaid: still nobody.
		a1.post("/api/v1/requests/" + r1 + "/provider-response", Map.of("response", "available"));
		a2.post("/api/v1/requests/" + r2 + "/provider-response", Map.of("response", "available"));
		permissionMatrix(r1, actors, Map.of("c1", 403, "a1", 403, "c2", 404, "a2", 404, "staff", 404, "anonymous", 401));

		// 3. c1 pays: only the paid pair gets contacts; c2/a2's own request stays locked.
		String ref = (String) c1.post("/api/v1/requests/" + r1 + "/payment-checkout", Map.of(), key()).json().get("reference");
		assertThat(c1.post("/api/v1/demo-checkout/" + ref + "/outcome", Map.of("outcome", "success")).json()).containsEntry("state", "confirmed");
		permissionMatrix(r1, actors, Map.of("c1", 200, "a1", 200, "c2", 404, "a2", 404, "staff", 404, "anonymous", 401));
		assertThat(c2.get("/api/v1/requests/" + r2 + "/contact").status()).isEqualTo(403);

		// 4. Chat and job steps for the pair.
		assertThat(c1.post("/api/v1/requests/" + r1 + "/messages", Map.of("body", "Can you come Saturday?")).status()).isEqualTo(200);
		assertThat(a1.post("/api/v1/requests/" + r1 + "/messages", Map.of("body", "Yes, 10am.")).status()).isEqualTo(200);
		assertThat(a1.patch("/api/v1/requests/" + r1 + "/job-status", Map.of("status", "accepted")).status()).isEqualTo(200);

		// 5. A review is opened and staff refund it: chat closes, the numbers add up.
		String caseId = (String) c1.post("/api/v1/requests/" + r1 + "/support", Map.of("reason", "The artisan stopped replying after agreeing.")).json().get("id");
		assertThat(staff.post("/api/v1/admin/support/" + caseId + "/decision", Map.of("decision", "refund")).json()).containsEntry("status", "refunded");
		permissionMatrix(r1, actors, Map.of("c1", 403, "a1", 403, "c2", 404, "a2", 404, "staff", 404, "anonymous", 401));
		@SuppressWarnings("unchecked")
		Map<String, Object> week = ((List<Map<String, Object>>) staff.get("/api/v1/admin/stats?weeks=1").json().get("weeks")).getFirst();
		assertThat(week).containsEntry("requests", 2).containsEntry("availableReplies", 2).containsEntry("paidConnections", 1).containsEntry("refunds", 1);

		// Throughout: exactly one order, transaction, connection and refund.
		for (String c : List.of("payment_orders", "payment_transactions", "request_connections", "refunds")) {
			assertThat(mongo.count(new Query(), c)).as(c).isEqualTo(1);
		}
	}

	@Test
	void apiResponsesCarryProtectiveHeaders() {
		ApiClient.Result r = new ApiClient(port, jsonMapper).get("/api/v1/categories");
		assertThat(r.header("Content-Security-Policy")).contains("default-src 'none'").contains("frame-ancestors 'none'");
		assertThat(r.header("Referrer-Policy")).isEqualTo("no-referrer");
		assertThat(r.header("X-Content-Type-Options")).isEqualTo("nosniff");
		assertThat(r.header("X-Frame-Options")).isEqualTo("DENY");
	}
}
