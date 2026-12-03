package ng.servicehub.backend.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import ng.servicehub.backend.ApiClient;
import ng.servicehub.backend.TestcontainersConfig;
import ng.servicehub.backend.contact.ContactController;
import ng.servicehub.backend.notification.EmailSender;
import ng.servicehub.backend.notification.OutboxDispatcher;
import ng.servicehub.backend.security.LoginRateLimiter;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stage 6: non-engagement reviews, staff decisions, refunds through the
 * (simulated) gateway, the contact form and the audit trail.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"app.security.cookie-secure=false",
		"app.login-rate-limit.max-attempts-per-ip=1000",
		"app.notifications.poll-interval=1h",
		"app.support.email=support@example.test" })
@Import({ TestcontainersConfig.class, SupportIntegrationTest.RecordingMail.class })
class SupportIntegrationTest {

	private static final String PASSWORD = "SolarPass123";

	@TestConfiguration(proxyBeanMethods = false)
	static class RecordingMail {
		static final List<EmailSender.EmailMessage> SENT = new CopyOnWriteArrayList<>();

		@Bean
		@Primary
		EmailSender recordingEmailSender() {
			return SENT::add;
		}
	}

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
	OutboxDispatcher dispatcher;
	@Autowired
	ContactController contact;

	private ApiClient ada;    // artisan
	private ApiClient tola;   // paying customer
	private ApiClient staff;  // ADMIN
	private String providerId;
	private String paid;      // tola → ada, connected

	@BeforeEach
	void setUp() {
		rateLimiter.clear();
		contact.clearRateLimit();
		RecordingMail.SENT.clear();
		for (String c : List.of("users", "sessions", "provider_profiles", "service_requests", "request_private_details", "outbox_events",
				"payment_orders", "payment_transactions", "payment_webhook_events", "request_connections", "simulated_charges", "request_messages",
				"support_cases", "refunds", "contact_submissions", "audit_events")) {
			mongo.remove(new Query(), c);
		}
		ada = account("Ada Plumbing", "ada@example.com");
		tola = account("Tola Bello", "tola@example.com");
		staff = admin();
		providerId = publishedProfile();
		paid = availableRequest();
		pay(paid);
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

	private ApiClient admin() {
		mongo.getCollection("users").insertOne(new Document("email", "staff@example.com").append("fullName", "Support Staff")
				.append("passwordHash", passwordEncoder.encode(PASSWORD)).append("roles", List.of("CUSTOMER", "ADMIN"))
				.append("enabled", true).append("intent", "customer"));
		return login("staff@example.com");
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

	private String availableRequest() {
		Map<String, Object> body = new HashMap<>();
		body.put("providerId", providerId);
		body.put("service", "Leak repair");
		body.put("serviceCategory", "Plumber");
		body.put("answers", Map.of("requestDetails", "Kitchen tap drips all night."));
		body.put("area", "Surulere");
		body.put("address", "1 Tola Street");
		body.put("customerName", "Tola Bello");
		body.put("phone", "08091111111");
		String id = (String) tola.post("/api/v1/requests", body, key()).json().get("id");
		ada.post("/api/v1/requests/" + id + "/provider-response", Map.of("response", "available"));
		return id;
	}

	private String pay(String requestId) {
		String reference = (String) tola.post("/api/v1/requests/" + requestId + "/payment-checkout", Map.of(), key()).json().get("reference");
		tola.post("/api/v1/demo-checkout/" + reference + "/outcome", Map.of("outcome", "success"));
		return reference;
	}

	private static Map<String, String> key() {
		return Map.of("Idempotency-Key", UUID.randomUUID().toString());
	}

	private static final String REASON = "I paid but Ada never replied to any of my messages for three days.";

	private String openCase() {
		ApiClient.Result opened = tola.post("/api/v1/requests/" + paid + "/support", Map.of("reason", REASON));
		assertThat(opened.status()).as(opened.raw().body()).isEqualTo(200);
		return (String) opened.json().get("id");
	}

	private ApiClient.Result decide(String caseId, String decision) {
		return staff.post("/api/v1/admin/support/" + caseId + "/decision", Map.of("decision", decision, "note", "Checked the chat"));
	}

	private String requestStatus() {
		return (String) mongo.findById(paid, Document.class, "service_requests").get("status");
	}

	private Document charge() {
		return mongo.findOne(new Query(), Document.class, "simulated_charges");
	}

	private long count(String collection, Query query) {
		return mongo.count(query, collection);
	}

	// --- tests -------------------------------------------------------------------

	@Test
	void onlyThePayingCustomerCanAskForAReviewAndOnlyOnce() {
		assertThat(tola.post("/api/v1/requests/" + paid + "/support", Map.of("reason", "bad")).status()).as("too short").isEqualTo(400);
		assertThat(ada.post("/api/v1/requests/" + paid + "/support", Map.of("reason", REASON)).status()).as("artisan").isEqualTo(403);
		ApiClient stranger = account("Femi Ade", "femi@example.com");
		assertThat(stranger.post("/api/v1/requests/" + paid + "/support", Map.of("reason", REASON)).status()).isEqualTo(404);

		String caseId = openCase();
		assertThat(tola.post("/api/v1/requests/" + paid + "/support", Map.of("reason", REASON)).json().get("id")).as("asking again").isEqualTo(caseId);
		assertThat(requestStatus()).isEqualTo("refund_required");
		assertThat(count("support_cases", new Query())).isEqualTo(1);
		// Support staff are told, and the chat stays open during the review.
		assertThat(count("outbox_events", Query.query(Criteria.where("type").is("SUPPORT_CASE").and("recipientAccountId").is("support-mailbox")))).isEqualTo(1);
		assertThat(ada.post("/api/v1/requests/" + paid + "/messages", Map.of("body", "Sorry, I was ill. Can I come today?")).status()).isEqualTo(200);
		// Both sides can see where the review stands.
		assertThat(ada.get("/api/v1/requests/" + paid + "/support").json()).containsEntry("status", "open");

		// An unpaid request has nothing to review.
		String unpaid = availableRequest();
		assertThat(tola.post("/api/v1/requests/" + unpaid + "/support", Map.of("reason", REASON)).status()).isEqualTo(403);
	}

	@Test
	void onlyStaffSeeTheQueueAndDecide() {
		String caseId = openCase();
		assertThat(tola.get("/api/v1/admin/support").status()).isEqualTo(403);
		assertThat(ada.post("/api/v1/admin/support/" + caseId + "/decision", Map.of("decision", "no_refund")).status()).isEqualTo(403);
		ApiClient.Result queue = staff.get("/api/v1/admin/support");
		assertThat(queue.status()).isEqualTo(200);
		@SuppressWarnings("unchecked")
		Map<String, Object> first = ((List<Map<String, Object>>) queue.json().get("cases")).getFirst();
		// Evidence for the reviewer: time since connecting and whether the artisan wrote at all.
		assertThat(first).containsEntry("artisanMessages", 0).containsKey("hoursSinceConnected").containsEntry("reason", REASON);
	}

	@Test
	void noRefundSendsTheRequestBackToConnected() {
		String caseId = openCase();
		assertThat(decide(caseId, "no_refund").json()).containsEntry("status", "resolved_no_refund");
		assertThat(requestStatus()).isEqualTo("connected");
		assertThat(count("outbox_events", Query.query(Criteria.where("type").is("SUPPORT_DECISION")))).isEqualTo(1);
		assertThat(decide(caseId, "refund").status()).as("closed cases stay closed").isEqualTo(409);
		assertThat(count("refunds", new Query())).isZero();
	}

	@Test
	void aConfirmedRefundIsMadeOnceAndClosesTheChat() {
		String caseId = openCase();
		ApiClient.Result decided = decide(caseId, "refund");
		assertThat(decided.json()).containsEntry("status", "refunded");
		assertThat(requestStatus()).isEqualTo("refunded");
		assertThat(mongo.findOne(new Query(), Document.class, "payment_orders").getString("status")).isEqualTo("refunded");
		assertThat(tola.get("/api/v1/requests/" + paid + "/support").json()).containsEntry("status", "refunded").containsEntry("refundStatus", "processed");
		// Contacts and chat stop (what was already seen can't be unseen; the README says so).
		assertThat(tola.get("/api/v1/requests/" + paid + "/contact").status()).isEqualTo(403);
		assertThat(ada.post("/api/v1/requests/" + paid + "/messages", Map.of("body", "hello?")).status()).isEqualTo(403);

		// Deciding again, or retrying, never refunds twice.
		decide(caseId, "refund");
		staff.post("/api/v1/admin/orders/" + mongo.findOne(new Query(), Document.class, "payment_orders").getString("_id") + "/refund", Map.of());
		assertThat(charge().getInteger("refundCount")).isEqualTo(1);
		assertThat(count("refunds", new Query())).isEqualTo(1);
		assertThat(count("outbox_events", Query.query(Criteria.where("type").is("REFUNDED")))).isEqualTo(1);
		assertThat(count("audit_events", Query.query(Criteria.where("action").is("refund.processed")))).isEqualTo(1);
	}

	@Test
	void aFailedRefundIsNeverShownAsRefundedAndCanBeRetried() {
		String caseId = openCase();
		mongo.updateFirst(new Query(), new Update().set("refundBehaviour", "fail"), "simulated_charges");

		ApiClient.Result failed = decide(caseId, "refund");
		assertThat(failed.json()).containsEntry("status", "refund_failed");
		assertThat(requestStatus()).as("not refunded").isEqualTo("refund_required");
		assertThat(mongo.findOne(new Query(), Document.class, "payment_orders").getString("status")).isEqualTo("confirmed");
		assertThat(tola.get("/api/v1/requests/" + paid + "/support").json()).containsEntry("status", "refund_failed").containsEntry("refundStatus", "failed");
		Document refund = mongo.findOne(new Query(), Document.class, "refunds");
		assertThat(refund.getString("lastError")).contains("Simulated refund failure");
		assertThat(count("outbox_events", Query.query(Criteria.where("type").is("REFUNDED")))).as("no 'refunded' email").isZero();
		assertThat(tola.get("/api/v1/requests/" + paid + "/contact").status()).as("chat still open").isEqualTo(200);

		// Staff retry once the gateway works: the same refund reference is used again.
		mongo.updateFirst(new Query(), new Update().unset("refundBehaviour"), "simulated_charges");
		assertThat(decide(caseId, "refund").json()).containsEntry("status", "refunded");
		Document after = mongo.findOne(new Query(), Document.class, "refunds");
		assertThat(after.getString("reference")).isEqualTo(refund.getString("reference"));
		assertThat(after.getInteger("attempts")).isEqualTo(2);
		assertThat(charge().getInteger("refundCount")).isEqualTo(1);
		assertThat(requestStatus()).isEqualTo("refunded");
	}

	@Test
	void aPendingRefundWaitsForTheGatewayToConfirm() {
		String caseId = openCase();
		mongo.updateFirst(new Query(), new Update().set("refundBehaviour", "pending"), "simulated_charges");
		assertThat(decide(caseId, "refund").json()).containsEntry("status", "refund_processing");
		assertThat(requestStatus()).isEqualTo("refund_required");

		String orderId = mongo.findOne(new Query(), Document.class, "payment_orders").getString("_id");
		assertThat(staff.post("/api/v1/admin/orders/" + orderId + "/refund/check", Map.of()).json()).containsEntry("status", "processing");
		assertThat(requestStatus()).isEqualTo("refund_required");

		// The gateway finishes the refund; the next check confirms it.
		mongo.updateFirst(new Query(), new Update().set("refundStatus", "processed"), "simulated_charges");
		assertThat(staff.post("/api/v1/admin/orders/" + orderId + "/refund/check", Map.of()).json()).containsEntry("status", "processed");
		assertThat(requestStatus()).isEqualTo("refunded");
		assertThat(tola.get("/api/v1/requests/" + paid + "/support").json()).containsEntry("status", "refunded");
	}

	@Test
	void aPaymentThatArrivedAfterCancellingIsRefundedAndTheRequestStaysCancelled() {
		String other = availableRequest();
		String reference = (String) tola.post("/api/v1/requests/" + other + "/payment-checkout", Map.of(), key()).json().get("reference");
		tola.post("/api/v1/requests/" + other + "/cancel", Map.of());
		tola.post("/api/v1/demo-checkout/" + reference + "/outcome", Map.of("outcome", "success"));

		@SuppressWarnings("unchecked")
		List<Map<String, Object>> due = (List<Map<String, Object>>) staff.get("/api/v1/admin/support").json().get("refundsDue");
		assertThat(due).hasSize(1);
		String orderId = (String) due.getFirst().get("id");
		assertThat(staff.post("/api/v1/admin/orders/" + orderId + "/refund", Map.of()).json()).containsEntry("status", "processed");
		assertThat(mongo.findById(orderId, Document.class, "payment_orders").getString("status")).isEqualTo("refunded");
		assertThat(mongo.findById(other, Document.class, "service_requests").getString("status")).isEqualTo("cancelled");
		assertThat(tola.post("/api/v1/admin/orders/" + orderId + "/refund", Map.of()).status()).as("customers can't trigger refunds").isEqualTo(403);
	}

	@Test
	void contactMessagesAreStoredFirstThenDelivered() {
		ApiClient anonymous = new ApiClient(port, jsonMapper);
		anonymous.fetchCsrf();
		Map<String, Object> form = new HashMap<>(Map.of("name", "Kemi Ade", "email", "kemi@example.com", "message", "How do refunds work for the connection fee?"));

		ApiClient.Result sent = anonymous.post("/api/v1/contact", form);
		assertThat(sent.status()).isEqualTo(202);
		assertThat(sent.json()).containsEntry("received", true).containsEntry("delivered", false);
		String id = (String) sent.json().get("id");
		assertThat(mongo.findById(id, Document.class, "contact_submissions").getString("status")).isEqualTo("received");

		dispatcher.dispatchDue();
		EmailSender.EmailMessage toSupport = RecordingMail.SENT.stream().filter(m -> m.to().equals("support@example.test")).findFirst().orElseThrow();
		assertThat(toSupport.body()).contains("How do refunds work").contains("kemi@example.com");
		assertThat(mongo.findById(id, Document.class, "contact_submissions").getString("status")).isEqualTo("delivered");
		// The queued notification itself never held the message.
		assertThat(mongo.find(new Query(), Document.class, "outbox_events").toString()).doesNotContain("How do refunds work");

		assertThat(anonymous.post("/api/v1/contact", Map.of("name", "K", "email", "not-an-email", "message", "short")).status()).isEqualTo(400);
		Map<String, Object> bot = new HashMap<>(form);
		bot.put("website", "http://spam.example");
		assertThat(anonymous.post("/api/v1/contact", bot).status()).as("looks accepted to the bot").isEqualTo(202);
		assertThat(count("contact_submissions", new Query())).as("…but nothing is stored").isEqualTo(1);

		for (int i = 0; i < 3; i++) anonymous.post("/api/v1/contact", form);
		assertThat(anonymous.post("/api/v1/contact", form).status()).as("6th in an hour").isEqualTo(429);
	}

	@Test
	void decisionsRefundsAndContactViewsLeaveAnAuditTrail() {
		tola.get("/api/v1/requests/" + paid + "/contact");
		decide(openCase(), "refund");
		List<String> actions = mongo.find(new Query(), Document.class, "audit_events").stream().map(d -> d.getString("action")).toList();
		assertThat(actions).contains("contact.viewed", "support.opened", "support.refund", "refund.requested", "refund.processed");
		// Ids and short facts only: no phone numbers or message text.
		assertThat(mongo.find(new Query(), Document.class, "audit_events").toString()).doesNotContain("08091111111").doesNotContain(REASON);
	}
}
