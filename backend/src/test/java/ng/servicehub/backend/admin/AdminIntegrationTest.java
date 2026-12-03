package ng.servicehub.backend.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import ng.servicehub.backend.ApiClient;
import ng.servicehub.backend.TestcontainersConfig;
import ng.servicehub.backend.audit.AuditLog;
import ng.servicehub.backend.security.LoginRateLimiter;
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

/** The /admin area: who may use it, what it changes, what it counts, and that it is all recorded. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"app.security.cookie-secure=false",
		"app.login-rate-limit.max-attempts-per-ip=1000",
		"app.notifications.poll-interval=1h" })
@Import(TestcontainersConfig.class)
class AdminIntegrationTest {

	private static final String PASSWORD = "SolarPass123";

	@LocalServerPort
	int port;
	@Autowired
	JsonMapper jsonMapper;
	@Autowired
	MongoTemplate mongo;
	@Autowired
	LoginRateLimiter rateLimiter;
	@Autowired
	PasswordEncoder passwordEncoder;
	@Autowired
	AuditLog audit;

	private ApiClient ada;
	private ApiClient tola;
	private ApiClient staff;
	private String providerId;

	@BeforeEach
	void setUp() {
		rateLimiter.clear();
		for (String c : List.of("users", "sessions", "provider_profiles", "service_requests", "request_private_details", "outbox_events",
				"payment_orders", "payment_transactions", "request_connections", "simulated_charges", "request_messages", "support_cases",
				"refunds", "contact_submissions", "audit_events")) {
			mongo.remove(new Query(), c);
		}
		ada = account("Ada Plumbing", "ada@example.com");
		tola = account("Tola Bello", "tola@example.com");
		staff = admin("staff@example.com");
		providerId = publishedProfile();
	}

	// --- helpers ---------------------------------------------------------------

	private ApiClient account(String name, String email) {
		ApiClient client = new ApiClient(port, jsonMapper);
		client.fetchCsrf();
		assertThat(client.register(name, email, PASSWORD).status()).isEqualTo(201);
		return login(email);
	}

	private ApiClient login(String email) {
		ApiClient client = new ApiClient(port, jsonMapper);
		client.fetchCsrf();
		assertThat(client.login(email, PASSWORD).status()).isEqualTo(200);
		client.fetchCsrf();
		return client;
	}

	private ApiClient admin(String email) {
		mongo.getCollection("users").insertOne(new Document("email", email).append("fullName", "Support Staff")
				.append("passwordHash", passwordEncoder.encode(PASSWORD)).append("roles", List.of("CUSTOMER", "ADMIN"))
				.append("enabled", true).append("intent", "customer"));
		return login(email);
	}

	private String publishedProfile() {
		Map<String, Object> body = new HashMap<>();
		body.put("displayName", "Ada Plumbing");
		body.put("primaryCategory", "Plumber");
		body.put("bio", "Leaks, taps and pumps. Tidy work.");
		body.put("baseArea", "Yaba");
		body.put("serviceAreas", List.of("Yaba", "Surulere"));
		body.put("phone", "08031111111");
		body.put("services", List.of(Map.of("category", "Plumber", "name", "Leak repair", "description", "Fix a leaking pipe or tap.",
				"pricingType", "starting", "priceKobo", 1500000)));
		String id = (String) ada.post("/api/v1/providers", body).json().get("id");
		ada.post("/api/v1/providers/" + id + "/publication", Map.of("published", true));
		return id;
	}

	private String request() {
		Map<String, Object> body = new HashMap<>();
		body.put("providerId", providerId);
		body.put("service", "Leak repair");
		body.put("serviceCategory", "Plumber");
		body.put("answers", Map.of("requestDetails", "Kitchen tap drips all night."));
		body.put("area", "Surulere");
		body.put("address", "1 Tola Street");
		body.put("customerName", "Tola Bello");
		body.put("phone", "08091111111");
		return (String) tola.post("/api/v1/requests", body, key()).json().get("id");
	}

	private void reply(String requestId, String response) {
		ada.post("/api/v1/requests/" + requestId + "/provider-response", Map.of("response", response));
	}

	private void pay(String requestId) {
		String reference = (String) tola.post("/api/v1/requests/" + requestId + "/payment-checkout", Map.of(), key()).json().get("reference");
		tola.post("/api/v1/demo-checkout/" + reference + "/outcome", Map.of("outcome", "success"));
	}

	private static Map<String, String> key() {
		return Map.of("Idempotency-Key", UUID.randomUUID().toString());
	}

	// --- tests -------------------------------------------------------------------

	@Test
	void everyAdminEndpointRefusesEveryoneElse() {
		ApiClient anonymous = new ApiClient(port, jsonMapper);
		anonymous.fetchCsrf();
		List<String> gets = List.of("/api/v1/admin/providers", "/api/v1/admin/contact", "/api/v1/admin/stats", "/api/v1/admin/audit", "/api/v1/admin/support");
		for (String path : gets) {
			assertThat(tola.get(path).status()).as("customer GET " + path).isEqualTo(403);
			assertThat(ada.get(path).status()).as("artisan GET " + path).isEqualTo(403);
			assertThat(anonymous.get(path).status()).as("anonymous GET " + path).isEqualTo(401);
			assertThat(staff.get(path).status()).as("staff GET " + path).isEqualTo(200);
		}
		assertThat(ada.put("/api/v1/admin/providers/" + providerId + "/verification", Map.of("idChecked", true, "guarantorChecked", true)).status())
				.as("artisans can't verify themselves").isEqualTo(403);
		assertThat(ada.post("/api/v1/admin/providers/" + providerId + "/publication", Map.of("published", false, "reason", "testing")).status()).isEqualTo(403);
	}

	@Test
	void staffVerifyAndUnverifyArtisansAndTheBadgeFollows() {
		String path = "/api/v1/admin/providers/" + providerId + "/verification";
		staff.put(path, Map.of("idChecked", true, "guarantorChecked", true, "referencesChecked", true, "note", "NIN and guarantor seen"));
		assertThat(ada.get("/api/v1/providers/" + providerId).json()).containsEntry("idChecked", true).containsEntry("guarantorChecked", true);

		staff.put(path, Map.of("idChecked", false, "guarantorChecked", false, "referencesChecked", false, "note", "Guarantor withdrew"));
		assertThat(ada.get("/api/v1/providers/" + providerId).json()).containsEntry("idChecked", false);
		assertThat(staff.getList("/api/v1/admin/providers?filter=unverified")).extracting(a -> a.get("id")).contains(providerId);
		assertThat(mongo.count(Query.query(Criteria.where("action").is("artisan.verification")), "audit_events")).isEqualTo(2);
	}

	@Test
	void unpublishingTakesAListingOutOfSearchUntilStaffPutItBack() {
		String path = "/api/v1/admin/providers/" + providerId + "/publication";
		assertThat(staff.post(path, Map.of("published", false)).status()).as("a reason is required").isEqualTo(400);
		assertThat(staff.post(path, Map.of("published", false, "reason", "Fake photos reported")).json()).containsEntry("published", false);
		assertThat(tola.get("/api/v1/providers/" + providerId).status()).isEqualTo(404);
		assertThat(tola.get("/api/v1/providers?q=Ada").raw().body()).doesNotContain(providerId);
		List<Map<String, Object>> list = staff.getList("/api/v1/admin/providers?filter=unpublished");
		assertThat(list).extracting(a -> a.get("ownerEmail")).containsExactly("ada@example.com");

		assertThat(staff.post(path, Map.of("published", true)).json()).containsEntry("published", true);
		assertThat(tola.get("/api/v1/providers/" + providerId).status()).isEqualTo(200);
	}

	@Test
	void contactMessagesCanBeReadAndMarkedHandled() {
		ApiClient visitor = new ApiClient(port, jsonMapper);
		visitor.fetchCsrf();
		visitor.post("/api/v1/contact", Map.of("name", "Kemi Ade", "email", "kemi@example.com", "message", "Is there a fee for artisans to join?"));
		List<Map<String, Object>> open = staff.getList("/api/v1/admin/contact");
		assertThat(open).hasSize(1);
		assertThat(open.getFirst()).containsEntry("message", "Is there a fee for artisans to join?").containsEntry("email", "kemi@example.com");

		String id = (String) open.getFirst().get("id");
		assertThat(staff.post("/api/v1/admin/contact/" + id + "/handled", Map.of()).json()).containsEntry("status", "handled");
		assertThat(staff.getList("/api/v1/admin/contact")).isEmpty();
		assertThat(staff.getList("/api/v1/admin/contact?status=handled")).hasSize(1);
	}

	@Test
	@SuppressWarnings("unchecked")
	void weeklyStatsShowWhetherPeopleActuallyPay() {
		String paid = request();
		reply(paid, "available");
		pay(paid);
		reply(request(), "declined");
		reply(request(), "available"); // available, not paid
		request();                     // still waiting

		// Refund the paid one through a review.
		String caseId = (String) tola.post("/api/v1/requests/" + paid + "/support", Map.of("reason", "Ada never answered my messages at all.")).json().get("id");
		staff.post("/api/v1/admin/support/" + caseId + "/decision", Map.of("decision", "refund"));

		ApiClient.Result stats = staff.get("/api/v1/admin/stats?weeks=4");
		assertThat(stats.json()).containsEntry("simulatedPayments", true);
		List<Map<String, Object>> weeks = (List<Map<String, Object>>) stats.json().get("weeks");
		assertThat(weeks).hasSize(4);
		assertThat(weeks.getFirst()).containsEntry("requests", 4).containsEntry("availableReplies", 2).containsEntry("declined", 1)
				.containsEntry("paidConnections", 1).containsEntry("revenueKobo", 100000).containsEntry("payRatePercent", 50)
				.containsEntry("refunds", 1).containsEntry("refundedKobo", 100000);
		assertThat(weeks.get(1)).containsEntry("requests", 0).containsEntry("payRatePercent", null);
	}

	@Test
	void everyAdminCallIsRecordedWithoutRequestBodies() {
		staff.get("/api/v1/admin/stats");
		staff.get("/api/v1/admin/providers?filter=demo");
		staff.post("/api/v1/admin/providers/" + providerId + "/publication", Map.of("published", false, "reason", "Checking a complaint"));
		staff.getList("/api/v1/admin/audit");

		String staffId = (String) staff.get("/api/v1/me").json().get("id");
		List<Document> calls = mongo.find(Query.query(Criteria.where("action").is("admin.request").and("actorAccountId").is(staffId)), Document.class, "audit_events");
		assertThat(calls).extracting(d -> d.getString("resourceType")).contains("GET /api/v1/admin/stats", "GET /api/v1/admin/providers",
				"POST /api/v1/admin/providers/{id}/publication", "GET /api/v1/admin/audit");
		Document unpublish = calls.stream().filter(d -> d.getString("resourceType").startsWith("POST")).findFirst().orElseThrow();
		assertThat(unpublish.getString("resourceId")).isEqualTo(providerId);
		assertThat(calls.toString()).as("bodies are not logged by the request audit").doesNotContain("Checking a complaint");
	}

	@Test
	void theFirstAdminIsCreatedOnlyFromAnExistingAccountAndOnlyOnce() {
		mongo.remove(new Query(), "users"); // no admins at all
		assertThat(new AdminBootstrap(mongo, audit, "").run()).isEqualTo(AdminBootstrap.Result.NOT_REQUESTED);
		assertThat(new AdminBootstrap(mongo, audit, "owner@example.com").run()).as("never creates accounts").isEqualTo(AdminBootstrap.Result.NO_SUCH_ACCOUNT);
		assertThat(mongo.count(new Query(), "users")).isZero();

		account("Site Owner", "owner@example.com");
		assertThat(new AdminBootstrap(mongo, audit, " Owner@Example.com ").run()).isEqualTo(AdminBootstrap.Result.PROMOTED);
		assertThat(login("owner@example.com").get("/api/v1/admin/stats").status()).as("after logging in again").isEqualTo(200);
		assertThat(mongo.count(Query.query(Criteria.where("action").is("admin.bootstrap")), "audit_events")).isEqualTo(1);

		// Left set by mistake, it can't create a second admin.
		account("Someone Else", "someone@example.com");
		assertThat(new AdminBootstrap(mongo, audit, "someone@example.com").run()).isEqualTo(AdminBootstrap.Result.ADMIN_ALREADY_EXISTS);
		assertThat(login("someone@example.com").get("/api/v1/admin/stats").status()).isEqualTo(403);
	}
}
