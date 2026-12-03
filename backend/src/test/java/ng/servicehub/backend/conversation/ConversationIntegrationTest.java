package ng.servicehub.backend.conversation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import ng.servicehub.backend.ApiClient;
import ng.servicehub.backend.TestcontainersConfig;
import ng.servicehub.backend.security.LoginRateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stage 5: two customers and two artisans. Only the pair that paid can see
 * each other's contacts and their conversation; everyone else is refused on
 * every call, and refreshing never creates a new order or grant.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"app.security.cookie-secure=false",
		"app.login-rate-limit.max-attempts-per-ip=1000",
		"app.notifications.poll-interval=1h" })
@Import(TestcontainersConfig.class)
class ConversationIntegrationTest {

	private static final String PASSWORD = "SolarPass123";

	@LocalServerPort
	int port;
	@Autowired
	JsonMapper jsonMapper;
	@Autowired
	MongoTemplate mongo;
	@Autowired
	LoginRateLimiter rateLimiter;

	private ApiClient ada;      // artisan A
	private ApiClient bayo;     // artisan B
	private ApiClient tola;     // customer of A (pays)
	private ApiClient femi;     // customer of B (does not pay)
	private String paid;        // tola → ada, paid
	private String unpaid;      // femi → bayo, available but unpaid

	@BeforeEach
	void setUp() {
		rateLimiter.clear();
		for (String c : List.of("users", "sessions", "provider_profiles", "service_requests", "request_private_details", "outbox_events",
				"payment_orders", "payment_transactions", "payment_webhook_events", "request_connections", "simulated_charges", "request_messages")) {
			mongo.remove(new Query(), c);
		}
		ada = account("Ada Plumbing", "ada@example.com");
		bayo = account("Bayo Fixes", "bayo@example.com");
		tola = account("Tola Bello", "tola@example.com");
		femi = account("Femi Ade", "femi@example.com");
		String adaProfile = publishedProfile(ada, "Ada Plumbing", "08031111111");
		String bayoProfile = publishedProfile(bayo, "Bayo Fixes", "08032222222");
		paid = availableRequest(tola, ada, adaProfile, "Tola Bello", "08091111111", "1 Tola Street");
		unpaid = availableRequest(femi, bayo, bayoProfile, "Femi Ade", "08092222222", "2 Femi Close");
		pay(tola, paid);
	}

	// --- helpers ---------------------------------------------------------------

	private ApiClient account(String name, String email) {
		ApiClient client = new ApiClient(port, jsonMapper);
		client.fetchCsrf();
		assertThat(client.register(name, email, PASSWORD).status()).isEqualTo(201);
		client.fetchCsrf();
		assertThat(client.login(email, PASSWORD).status()).isEqualTo(200);
		client.fetchCsrf();
		return client;
	}

	private String publishedProfile(ApiClient owner, String name, String phone) {
		Map<String, Object> body = new HashMap<>();
		body.put("displayName", name);
		body.put("primaryCategory", "Plumber");
		body.put("bio", "Leaks, taps and pumps. Tidy work.");
		body.put("baseArea", "Yaba");
		body.put("serviceAreas", List.of("Yaba", "Surulere"));
		body.put("phone", phone);
		body.put("services", List.of(Map.of("category", "Plumber", "name", "Leak repair", "description", "Fix a leaking pipe or tap.",
				"pricingType", "starting", "priceKobo", 1500000)));
		String id = (String) owner.post("/api/v1/providers", body).json().get("id");
		owner.post("/api/v1/providers/" + id + "/publication", Map.of("published", true));
		return id;
	}

	private String availableRequest(ApiClient customer, ApiClient artisan, String providerId, String name, String phone, String address) {
		Map<String, Object> body = new HashMap<>();
		body.put("providerId", providerId);
		body.put("service", "Leak repair");
		body.put("serviceCategory", "Plumber");
		body.put("answers", Map.of("requestDetails", "Kitchen tap drips all night."));
		body.put("area", "Surulere");
		body.put("address", address);
		body.put("customerName", name);
		body.put("phone", phone);
		body.put("email", name.split(" ")[0].toLowerCase() + "@example.com");
		String id = (String) customer.post("/api/v1/requests", body, key()).json().get("id");
		assertThat(artisan.post("/api/v1/requests/" + id + "/provider-response", Map.of("response", "available")).status()).isEqualTo(200);
		return id;
	}

	private void pay(ApiClient customer, String requestId) {
		String reference = (String) customer.post("/api/v1/requests/" + requestId + "/payment-checkout", Map.of(), key()).json().get("reference");
		assertThat(customer.post("/api/v1/demo-checkout/" + reference + "/outcome", Map.of("outcome", "success")).json()).containsEntry("state", "confirmed");
	}

	private static Map<String, String> key() {
		return Map.of("Idempotency-Key", UUID.randomUUID().toString());
	}

	private ApiClient.Result send(ApiClient who, String requestId, String body) {
		return who.post("/api/v1/requests/" + requestId + "/messages", Map.of("body", body));
	}

	// --- tests -------------------------------------------------------------------

	@Test
	void eachSideGetsTheOthersContactsOnlyAfterPaying() {
		ApiClient.Result artisanSide = tola.get("/api/v1/requests/" + paid + "/contact");
		assertThat(artisanSide.status()).isEqualTo(200);
		assertThat(artisanSide.json()).containsEntry("name", "Ada Plumbing").containsEntry("phone", "08031111111");
		assertThat(artisanSide.json().get("address")).as("the customer doesn't need the artisan's address").isNull();

		ApiClient.Result customerSide = ada.get("/api/v1/requests/" + paid + "/contact");
		assertThat(customerSide.json()).containsEntry("name", "Tola Bello").containsEntry("phone", "08091111111")
				.containsEntry("email", "tola@example.com").containsEntry("address", "1 Tola Street");

		// The unpaid pair: both refused, with a clear code.
		for (ApiClient who : List.of(femi, bayo)) {
			ApiClient.Result locked = who.get("/api/v1/requests/" + unpaid + "/contact");
			assertThat(locked.status()).isEqualTo(403);
			assertThat(locked.json()).containsEntry("code", "COMMUNICATION_LOCKED");
		}
	}

	@Test
	void onlyThePaidPairCanReadOrWriteTheirConversation() {
		assertThat(send(tola, paid, "Hello Ada, can you come on Saturday?").status()).isEqualTo(200);
		ApiClient.Result reply = send(ada, paid, "Yes, 10am works. ₦15,000 for the tap.");
		assertThat(reply.status()).isEqualTo(200);

		List<Map<String, Object>> seenByAda = ada.getList("/api/v1/requests/" + paid + "/messages");
		assertThat(seenByAda).extracting(m -> m.get("role")).containsExactly("customer", "provider");
		assertThat(seenByAda).extracting(m -> m.get("mine")).containsExactly(false, true);
		assertThat(tola.getList("/api/v1/requests/" + paid + "/messages")).extracting(m -> m.get("mine")).containsExactly(true, false);

		// The other customer and the other artisan can't read, write or even confirm the request exists.
		for (ApiClient outsider : List.of(femi, bayo)) {
			assertThat(outsider.get("/api/v1/requests/" + paid + "/messages").status()).isEqualTo(404);
			assertThat(outsider.get("/api/v1/requests/" + paid + "/contact").status()).isEqualTo(404);
			assertThat(send(outsider, paid, "let me in").status()).isEqualTo(404);
		}
		// The unpaid pair can't talk on their own request either.
		assertThat(femi.get("/api/v1/requests/" + unpaid + "/messages").status()).isEqualTo(403);
		assertThat(send(bayo, unpaid, "call me").status()).isEqualTo(403);
		assertThat(mongo.count(Query.query(Criteria.where("requestId").is(unpaid)), "request_messages")).isZero();
		assertThat(mongo.count(new Query(), "request_messages")).isEqualTo(2);
	}

	@Test
	void refreshingNeverCreatesANewOrderOrGrant() {
		for (int i = 0; i < 3; i++) {
			tola.get("/api/v1/requests/" + paid);
			tola.get("/api/v1/requests/" + paid + "/connection");
			tola.get("/api/v1/requests/" + paid + "/contact");
			ada.get("/api/v1/requests/" + paid + "/messages");
			assertThat(tola.post("/api/v1/requests/" + paid + "/payment-checkout", Map.of(), key()).status()).isEqualTo(409);
		}
		assertThat(mongo.count(new Query(), "payment_orders")).isEqualTo(1);
		assertThat(mongo.count(new Query(), "payment_transactions")).isEqualTo(1);
		assertThat(mongo.count(new Query(), "request_connections")).isEqualTo(1);
	}

	@Test
	void messagesAreValidatedRetriedOnceAndRateLimited() {
		assertThat(send(tola, paid, "   ").status()).isEqualTo(400);
		assertThat(send(tola, paid, "x".repeat(2001)).status()).isEqualTo(400);

		// The same clientMessageId twice (a retry after a network error) is stored once.
		Map<String, String> retry = Map.of("body", "Are you still coming?", "clientMessageId", "client-msg-0001");
		tola.post("/api/v1/requests/" + paid + "/messages", retry);
		tola.post("/api/v1/requests/" + paid + "/messages", retry);
		assertThat(mongo.count(new Query(), "request_messages")).isEqualTo(1);

		// 20 a minute is plenty for people; a script flooding the chat is stopped.
		for (int i = 1; i < ConversationService.MAX_PER_MINUTE; i++) assertThat(send(tola, paid, "message " + i).status()).isEqualTo(200);
		ApiClient.Result flood = send(tola, paid, "one too many");
		assertThat(flood.status()).isEqualTo(429);
		assertThat(send(ada, paid, "the artisan can still reply").status()).isEqualTo(200);
	}

	@Test
	void onlyThePaidPairMovesTheJobForwardOneStepAtATime() {
		String path = "/api/v1/requests/" + paid + "/job-status";
		// Outsiders can't, and nobody can skip a step.
		assertThat(femi.patch(path, Map.of("status", "accepted")).status()).as("other customer").isEqualTo(404);
		assertThat(bayo.patch(path, Map.of("status", "accepted")).status()).as("other artisan").isEqualTo(404);
		assertThat(ada.patch(path, Map.of("status", "completed")).status()).as("skipping steps").isEqualTo(409);
		// Either of the pair can press "Mark agreed"; pressing it twice is harmless.
		assertThat(tola.patch(path, Map.of("status", "accepted")).json()).containsEntry("jobStatus", "accepted");
		assertThat(ada.patch(path, Map.of("status", "accepted")).status()).as("same step again is harmless").isEqualTo(200);
		assertThat(ada.patch(path, Map.of("status", "in_progress")).json()).containsEntry("jobStatus", "in_progress");
		assertThat(ada.patch(path, Map.of("status", "completed")).json()).containsEntry("jobStatus", "completed");
		assertThat(ada.patch(path, Map.of("status", "sideways")).status()).isEqualTo(400);
		// Before payment there is no job to agree.
		assertThat(bayo.patch("/api/v1/requests/" + unpaid + "/job-status", Map.of("status", "accepted")).status()).isEqualTo(403);
		assertThat(tola.get("/api/v1/requests/" + paid).json()).containsEntry("jobStatus", "completed").containsEntry("status", "connected");
	}

	@Test
	void newMessagesEmailTheOtherPersonAtMostOncePer15Minutes() {
		Query toAda = Query.query(Criteria.where("type").is("NEW_MESSAGE").and("recipientAccountId").is(ada.get("/api/v1/me").json().get("id")));
		Query toTola = Query.query(Criteria.where("type").is("NEW_MESSAGE").and("recipientAccountId").is(tola.get("/api/v1/me").json().get("id")));

		for (int i = 1; i <= 3; i++) send(tola, paid, "message " + i);
		assertThat(mongo.count(toAda, "outbox_events")).as("three quick messages, one email").isEqualTo(1);
		assertThat(mongo.count(toTola, "outbox_events")).as("nobody emails themselves").isZero();

		send(ada, paid, "reply");
		assertThat(mongo.count(toTola, "outbox_events")).as("the other direction has its own limit").isEqualTo(1);

		// The emails carry no message text.
		assertThat(mongo.find(toAda, org.bson.Document.class, "outbox_events").toString()).doesNotContain("message 1");

		// 16 minutes later, a new message emails again.
		// (Moves the earlier email 16 minutes into the past: its time, and its 15-minute slot in the key.)
		mongo.updateMulti(toAda, new Update().set("createdAt", java.time.Instant.now().minus(java.time.Duration.ofMinutes(16)))
				.set("dedupKey", "message:earlier-slot"), "outbox_events");
		send(tola, paid, "are you there?");
		assertThat(mongo.count(toAda, "outbox_events")).isEqualTo(2);
	}

	@Test
	void switchingCommunicationOffLocksItAgainOnTheNextCall() {
		assertThat(tola.get("/api/v1/requests/" + paid + "/contact").status()).isEqualTo(200);
		// What a verified refund will do later (stage 6): the check runs on every call, not just once.
		mongo.updateFirst(Query.query(Criteria.where("_id").is(paid)), new Update().set("communicationEnabled", false), "request_connections");
		assertThat(tola.get("/api/v1/requests/" + paid + "/contact").status()).isEqualTo(403);
		assertThat(send(ada, paid, "hello?").status()).isEqualTo(403);
	}
}
