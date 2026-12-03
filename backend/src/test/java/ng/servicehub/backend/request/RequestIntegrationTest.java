package ng.servicehub.backend.request;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import ng.servicehub.backend.ApiClient;
import ng.servicehub.backend.TestcontainersConfig;
import ng.servicehub.backend.notification.EmailSender;
import ng.servicehub.backend.notification.OutboxDispatcher;
import ng.servicehub.backend.notification.OutboxEvent;
import ng.servicehub.backend.security.LoginRateLimiter;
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
import tools.jackson.databind.json.JsonMapper;

/**
 * Stage 3: free requests, the artisan's locked inbox, replies, cancelling and
 * notifications, over real HTTP against a real MongoDB replica set.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"app.security.cookie-secure=false",
		"app.login-rate-limit.max-attempts-per-ip=1000",
		"app.notifications.poll-interval=1h" }) // the test sends notifications itself
@Import({ TestcontainersConfig.class, RequestIntegrationTest.RecordingMail.class })
class RequestIntegrationTest {

	private static final String PASSWORD = "SolarPass123";

	// Distinctive private details, so any leak is easy to spot in a response body.
	private static final String CUSTOMER_NAME = "Zainab Okafor-Whitfield";
	private static final String CUSTOMER_EMAIL = "zainab.private@example.test";
	private static final String CUSTOMER_PHONE = "0809 876 5432";
	private static final String CUSTOMER_ADDRESS = "14 Kofo Abayomi Street, flat 3B";

	/** Collects emails instead of logging or sending them. */
	@TestConfiguration(proxyBeanMethods = false)
	static class RecordingMail {
		static final List<EmailSender.EmailMessage> SENT = new CopyOnWriteArrayList<>();
		/** When true, the "mail server" is down. */
		static volatile boolean down;

		@Bean
		@Primary
		EmailSender recordingEmailSender() {
			return message -> {
				if (down) throw new IllegalStateException("SMTP server unreachable");
				SENT.add(message);
			};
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
	OutboxDispatcher dispatcher;

	@BeforeEach
	void clean() {
		rateLimiter.clear();
		RecordingMail.SENT.clear();
		RecordingMail.down = false;
		for (String c : List.of("users", "sessions", "provider_profiles", "service_requests", "request_private_details", "outbox_events")) {
			mongo.remove(new Query(), c);
		}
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

	/** A published Plumber and Electrician profile owned by this account. */
	private String publishedProfile(ApiClient owner, String name) {
		Map<String, Object> body = new HashMap<>();
		body.put("displayName", name);
		body.put("primaryCategory", "Plumber");
		body.put("categories", List.of("Plumber", "Electrician"));
		body.put("bio", "Leaks, wiring and pumps. Tidy work.");
		body.put("baseArea", "Yaba");
		body.put("serviceAreas", List.of("Yaba", "Surulere"));
		body.put("phone", "08031234567");
		body.put("services", List.of(
				Map.of("category", "Plumber", "name", "Leak repair", "description", "Fix a leaking pipe or tap.", "pricingType", "starting", "priceKobo", 1500000),
				Map.of("category", "Electrician", "name", "Fault finding", "description", "Find and fix electrical faults.", "pricingType", "starting", "priceKobo", 1000000)));
		ApiClient.Result created = owner.post("/api/v1/providers", body);
		assertThat(created.status()).as(created.raw().body()).isEqualTo(201);
		String id = (String) created.json().get("id");
		assertThat(owner.post("/api/v1/providers/" + id + "/publication", Map.of("published", true)).status()).isEqualTo(200);
		return id;
	}

	private static String tomorrow() {
		return LocalDate.now(RequestService.LAGOS).plusDays(1).toString();
	}

	private static Map<String, Object> plumbingRequest(String providerId) {
		Map<String, Object> body = new HashMap<>();
		body.put("providerId", providerId);
		body.put("service", "Leak repair");
		body.put("serviceCategory", "Plumber");
		body.put("answers", Map.of("requestDetails", "Kitchen tap drips all night and the sink cabinet is wet.", "date", tomorrow()));
		body.put("state", "Lagos");
		body.put("area", "Surulere");
		body.put("address", CUSTOMER_ADDRESS);
		body.put("date", tomorrow());
		body.put("budgetKobo", 2000000);
		body.put("customerName", CUSTOMER_NAME);
		body.put("phone", CUSTOMER_PHONE);
		body.put("email", CUSTOMER_EMAIL);
		return body;
	}

	private static Map<String, String> key() {
		return Map.of("Idempotency-Key", UUID.randomUUID().toString());
	}

	private String send(ApiClient customer, Map<String, Object> body) {
		ApiClient.Result created = customer.post("/api/v1/requests", body, key());
		assertThat(created.status()).as(created.raw().body()).isEqualTo(201);
		return (String) created.json().get("id");
	}

	private static String fieldOf(ApiClient.Result result) {
		return result.errors().isEmpty() ? null : (String) result.errors().getFirst().get("field");
	}

	private static void assertNoCustomerPrivateData(String label, String body, String customerAccountId) {
		assertThat(body).as(label + " must not contain the customer's name").doesNotContain(CUSTOMER_NAME).doesNotContain("Zainab");
		assertThat(body).as(label + " must not contain the customer's phone").doesNotContain(CUSTOMER_PHONE).doesNotContain("08098765432");
		assertThat(body).as(label + " must not contain the customer's email").doesNotContain(CUSTOMER_EMAIL);
		assertThat(body).as(label + " must not contain the exact address").doesNotContain("Kofo Abayomi").doesNotContain("flat 3B");
		assertThat(body).as(label + " must not contain the customer's account id").doesNotContain(customerAccountId)
				.doesNotContain("customerName").doesNotContain("\"phone\"").doesNotContain("\"email\"").doesNotContain("\"address\"");
	}

	// --- tests -------------------------------------------------------------------

	@Test
	void noCustomerContactOrAddressAppearsInAnyArtisanResponseBeforePayment() {
		ApiClient artisan = account("Ada Plumbing", "ada@example.com");
		String providerId = publishedProfile(artisan, "Ada Plumbing");
		ApiClient customer = account(CUSTOMER_NAME, CUSTOMER_EMAIL);
		String customerAccountId = (String) customer.get("/api/v1/me").json().get("id");
		String requestId = send(customer, plumbingRequest(providerId));

		// The customer sees their own details…
		ApiClient.Result own = customer.get("/api/v1/requests/" + requestId);
		assertThat(own.json()).containsEntry("phone", CUSTOMER_PHONE).containsEntry("address", CUSTOMER_ADDRESS).containsEntry("status", "pending");

		// …but every artisan-facing response is locked.
		ApiClient.Result inbox = artisan.get("/api/v1/providers/" + providerId + "/requests");
		assertThat(inbox.status()).isEqualTo(200);
		assertThat(inbox.raw().body()).contains(requestId).contains("Surulere").contains("Kitchen tap drips");
		assertNoCustomerPrivateData("artisan inbox", inbox.raw().body(), customerAccountId);

		ApiClient.Result detail = artisan.get("/api/v1/requests/" + requestId);
		assertThat(detail.status()).isEqualTo(200);
		assertThat(detail.json()).containsEntry("communicationAvailable", false);
		assertNoCustomerPrivateData("artisan request detail", detail.raw().body(), customerAccountId);

		ApiClient.Result reply = artisan.post("/api/v1/requests/" + requestId + "/provider-response", Map.of("response", "available"));
		assertThat(reply.status()).isEqualTo(200);
		assertThat(reply.json()).containsEntry("status", "available");
		assertNoCustomerPrivateData("artisan reply response", reply.raw().body(), customerAccountId);

		ApiClient.Result after = artisan.get("/api/v1/providers/" + providerId + "/requests");
		assertNoCustomerPrivateData("artisan inbox after replying (still unpaid)", after.raw().body(), customerAccountId);

		// The artisan's notification (queued row and email) carries no customer details either.
		String outbox = mongo.find(Query.query(Criteria.where("type").is(OutboxEvent.NEW_REQUEST)), org.bson.Document.class, "outbox_events").toString();
		assertNoCustomerPrivateData("queued artisan notification", outbox, customerAccountId);
		dispatcher.dispatchDue();
		EmailSender.EmailMessage toArtisan = RecordingMail.SENT.stream().filter(m -> m.to().equals("ada@example.com")).findFirst().orElseThrow();
		assertNoCustomerPrivateData("artisan email", toArtisan.subject() + toArtisan.body(), customerAccountId);
	}

	@Test
	void sameIdempotencyKeyNeverCreatesASecondRequest() {
		ApiClient artisan = account("Ada Plumbing", "ada@example.com");
		String providerId = publishedProfile(artisan, "Ada Plumbing");
		ApiClient customer = account("Tola Bello", "tola@example.com");
		Map<String, String> key = key();

		ApiClient.Result first = customer.post("/api/v1/requests", plumbingRequest(providerId), key);
		ApiClient.Result retry = customer.post("/api/v1/requests", plumbingRequest(providerId), key);
		assertThat(first.status()).isEqualTo(201);
		assertThat(retry.status()).isEqualTo(200);
		assertThat(retry.header("Idempotent-Replayed")).isEqualTo("true");
		assertThat(retry.json().get("id")).isEqualTo(first.json().get("id"));
		assertThat(mongo.count(new Query(), "service_requests")).isEqualTo(1);
		assertThat(mongo.count(new Query(), "outbox_events")).isEqualTo(1);

		// Same key, different content: refused rather than silently ignored.
		Map<String, Object> changed = plumbingRequest(providerId);
		changed.put("area", "Yaba");
		ApiClient.Result reused = customer.post("/api/v1/requests", changed, key);
		assertThat(reused.status()).isEqualTo(409);
		assertThat(reused.json()).containsEntry("code", "IDEMPOTENCY_KEY_REUSED");

		// The key is scoped to the caller: another customer may use the same value.
		ApiClient other = account("Femi Ade", "femi@example.com");
		assertThat(other.post("/api/v1/requests", plumbingRequest(providerId), key).status()).isEqualTo(201);

		// No key at all is a validation error.
		ApiClient.Result noKey = customer.post("/api/v1/requests", plumbingRequest(providerId));
		assertThat(noKey.status()).isEqualTo(400);
		assertThat(fieldOf(noKey)).isEqualTo("Idempotency-Key");
	}

	@Test
	void categoryAnswersAreValidatedOnTheServer() {
		ApiClient artisan = account("Ada Plumbing", "ada@example.com");
		String providerId = publishedProfile(artisan, "Ada Plumbing");
		ApiClient customer = account("Tola Bello", "tola@example.com");

		Map<String, Object> electrical = plumbingRequest(providerId);
		electrical.put("service", "Fault finding");
		electrical.put("serviceCategory", "Electrician");

		electrical.put("answers", Map.of("urgent", "No", "date", tomorrow())); // "attention" is required
		ApiClient.Result missing = customer.post("/api/v1/requests", electrical, key());
		assertThat(missing.status()).isEqualTo(400);
		assertThat(fieldOf(missing)).isEqualTo("answers.attention");

		electrical.put("answers", Map.of("attention", "Sockets spark", "urgent", "Maybe", "date", tomorrow()));
		assertThat(fieldOf(customer.post("/api/v1/requests", electrical, key()))).isEqualTo("answers.urgent");

		electrical.put("answers", Map.of("attention", "Sockets spark", "urgent", "No", "date", "2020-01-01"));
		assertThat(fieldOf(customer.post("/api/v1/requests", electrical, key()))).isEqualTo("answers.date");

		electrical.put("answers", Map.of("attention", "Sockets spark", "urgent", "No", "date", tomorrow(), "budgetHint", "cheap"));
		assertThat(fieldOf(customer.post("/api/v1/requests", electrical, key()))).isEqualTo("answers.budgetHint");

		electrical.put("answers", Map.of("attention", "Call me on 0803 555 1234 please", "urgent", "No", "date", tomorrow()));
		assertThat(fieldOf(customer.post("/api/v1/requests", electrical, key()))).isEqualTo("answers.attention");

		electrical.put("answers", Map.of("attention", "Two sockets spark when used", "urgent", "No", "date", tomorrow()));
		ApiClient.Result ok = customer.post("/api/v1/requests", electrical, key());
		assertThat(ok.status()).as(ok.raw().body()).isEqualTo(201);
		assertThat(ok.json()).containsEntry("description", "Two sockets spark when used").containsEntry("serviceCategory", "Electrician");

		// A category the artisan does not offer, or a disabled one.
		Map<String, Object> painting = plumbingRequest(providerId);
		painting.put("serviceCategory", "Painter");
		assertThat(fieldOf(customer.post("/api/v1/requests", painting, key()))).isEqualTo("serviceCategory");
		painting.put("serviceCategory", "Maths tutor");
		assertThat(fieldOf(customer.post("/api/v1/requests", painting, key()))).isEqualTo("serviceCategory");

		// A service the artisan does not list.
		Map<String, Object> unknownService = plumbingRequest(providerId);
		unknownService.put("service", "Roof repair");
		assertThat(fieldOf(customer.post("/api/v1/requests", unknownService, key()))).isEqualTo("service");

		// Artisans cannot request themselves.
		assertThat(fieldOf(artisan.post("/api/v1/requests", plumbingRequest(providerId), key()))).isEqualTo("providerId");
	}

	@Test
	void unpublishedArtisansCannotBeRequested() {
		ApiClient artisan = account("Ada Plumbing", "ada@example.com");
		String providerId = publishedProfile(artisan, "Ada Plumbing");
		artisan.post("/api/v1/providers/" + providerId + "/publication", Map.of("published", false));
		ApiClient customer = account("Tola Bello", "tola@example.com");
		assertThat(customer.post("/api/v1/requests", plumbingRequest(providerId), key()).status()).isEqualTo(404);
	}

	@Test
	void onlyTheRightPeopleCanSeeOrChangeARequest() {
		ApiClient ada = account("Ada Plumbing", "ada@example.com");
		String adaProfile = publishedProfile(ada, "Ada Plumbing");
		ApiClient bayo = account("Bayo Fixes", "bayo@example.com");
		String bayoProfile = publishedProfile(bayo, "Bayo Fixes");
		ApiClient customer = account("Tola Bello", "tola@example.com");
		ApiClient stranger = account("Femi Ade", "femi@example.com");
		String requestId = send(customer, plumbingRequest(adaProfile));

		// Another artisan: cannot read Ada's inbox, see, or answer the request.
		assertThat(bayo.get("/api/v1/providers/" + adaProfile + "/requests").status()).isEqualTo(403);
		assertThat(bayo.getList("/api/v1/providers/" + bayoProfile + "/requests")).isEmpty();
		assertThat(bayo.get("/api/v1/requests/" + requestId).status()).isEqualTo(404);
		assertThat(bayo.post("/api/v1/requests/" + requestId + "/provider-response", Map.of("response", "available")).status()).isEqualTo(404);

		// Another customer: cannot see, cancel or list it.
		assertThat(stranger.get("/api/v1/requests/" + requestId).status()).isEqualTo(404);
		assertThat(stranger.post("/api/v1/requests/" + requestId + "/cancel", Map.of()).status()).isEqualTo(404);
		assertThat(stranger.getList("/api/v1/requests")).isEmpty();
		assertThat(customer.getList("/api/v1/requests")).extracting(r -> r.get("id")).containsExactly(requestId);

		// The customer cannot answer for the artisan; the artisan cannot cancel for the customer.
		assertThat(customer.post("/api/v1/requests/" + requestId + "/provider-response", Map.of("response", "available")).status()).isEqualTo(404);
		assertThat(ada.post("/api/v1/requests/" + requestId + "/cancel", Map.of()).status()).isEqualTo(404);

		// Not logged in at all.
		ApiClient anonymous = new ApiClient(port, jsonMapper);
		anonymous.fetchCsrf();
		assertThat(anonymous.get("/api/v1/requests").status()).isEqualTo(401);
		assertThat(anonymous.get("/api/v1/connection-fee").json()).containsEntry("amountKobo", 100000).containsEntry("currency", "NGN");

		assertThat(mongo.findById(requestId, ServiceRequest.class).status()).isEqualTo("pending");
	}

	@Test
	void requestStatesFollowTheStateTable() {
		ApiClient artisan = account("Ada Plumbing", "ada@example.com");
		String providerId = publishedProfile(artisan, "Ada Plumbing");
		ApiClient customer = account("Tola Bello", "tola@example.com");

		// pending → available; the same answer again is harmless; a different answer is a conflict.
		String a = send(customer, plumbingRequest(providerId));
		assertThat(artisan.post("/api/v1/requests/" + a + "/provider-response", Map.of("response", "available")).json()).containsEntry("status", "available");
		assertThat(artisan.post("/api/v1/requests/" + a + "/provider-response", Map.of("response", "available")).status()).isEqualTo(200);
		ApiClient.Result change = artisan.post("/api/v1/requests/" + a + "/provider-response", Map.of("response", "declined"));
		assertThat(change.status()).isEqualTo(409);
		assertThat(change.json()).containsEntry("code", "REQUEST_STATE_CONFLICT");
		// available → cancelled by the customer; cancelling twice is harmless; no reply after that.
		assertThat(customer.post("/api/v1/requests/" + a + "/cancel", Map.of()).json()).containsEntry("status", "cancelled");
		assertThat(customer.post("/api/v1/requests/" + a + "/cancel", Map.of()).status()).isEqualTo(200);

		// pending → declined is final: the customer cannot cancel it, the artisan cannot change it.
		String b = send(customer, plumbingRequest(providerId));
		assertThat(artisan.post("/api/v1/requests/" + b + "/provider-response", Map.of("response", "declined")).json()).containsEntry("status", "declined");
		assertThat(customer.post("/api/v1/requests/" + b + "/cancel", Map.of()).status()).isEqualTo(409);

		// pending → cancelled: the artisan can no longer reply.
		String c = send(customer, plumbingRequest(providerId));
		customer.post("/api/v1/requests/" + c + "/cancel", Map.of());
		assertThat(artisan.post("/api/v1/requests/" + c + "/provider-response", Map.of("response", "available")).status()).isEqualTo(409);

		// Availability never means the job is agreed, and nothing was paid.
		ServiceRequest stored = mongo.findById(a, ServiceRequest.class);
		assertThat(stored.jobStatus()).isEqualTo("not_agreed");
		assertThat(stored.connectionState()).isEqualTo("unpaid");
		assertThat(artisan.post("/api/v1/requests/" + a + "/provider-response", Map.of("response", "maybe")).status()).isEqualTo(400);
	}

	@Test
	void racingRepliesChangeTheStateExactlyOnce() throws Exception {
		account("Ada Plumbing", "ada@example.com");
		String providerId = publishedProfile(login("ada@example.com"), "Ada Plumbing");
		ApiClient customer = account("Tola Bello", "tola@example.com");
		String requestId = send(customer, plumbingRequest(providerId));

		// Six separate sessions of the artisan answer at the same moment, half "available", half "declined".
		List<ApiClient> sessions = new ArrayList<>();
		for (int i = 0; i < 6; i++) sessions.add(login("ada@example.com"));
		ExecutorService pool = Executors.newFixedThreadPool(6);
		List<Future<ApiClient.Result>> results = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			ApiClient session = sessions.get(i);
			String answer = i % 2 == 0 ? "available" : "declined";
			results.add(pool.submit(() -> session.post("/api/v1/requests/" + requestId + "/provider-response", Map.of("response", answer))));
		}
		pool.shutdown();

		List<Integer> statuses = new ArrayList<>();
		List<Object> winners = new ArrayList<>();
		for (Future<ApiClient.Result> f : results) {
			ApiClient.Result r = f.get();
			statuses.add(r.status());
			if (r.status() == 200) winners.add(r.json().get("status"));
		}
		String finalStatus = mongo.findById(requestId, ServiceRequest.class).status();
		// Every 200 agrees with the stored state; every other answer was refused with 409.
		assertThat(winners).isNotEmpty().allMatch(finalStatus::equals);
		assertThat(statuses).allMatch(s -> s == 200 || s == 409);
		// Only one change happened, so only one email is queued for the customer.
		assertThat(mongo.count(Query.query(Criteria.where("type").is(OutboxEvent.PROVIDER_REPLY)), "outbox_events")).isEqualTo(1);
	}

	@Test
	void artisansAreToldAboutNewRequestsAndCustomersAboutEachReply() {
		ApiClient artisan = account("Ada Plumbing", "ada@example.com");
		String providerId = publishedProfile(artisan, "Ada Plumbing");
		ApiClient customer = account("Tola Bello", "tola@example.com");
		RecordingMail.SENT.clear(); // only the notifications below, not the sign-up emails
		String yes = send(customer, plumbingRequest(providerId));
		String no = send(customer, plumbingRequest(providerId));
		artisan.post("/api/v1/requests/" + yes + "/provider-response", Map.of("response", "available"));
		artisan.post("/api/v1/requests/" + no + "/provider-response", Map.of("response", "declined"));

		assertThat(dispatcher.dispatchDue()).isEqualTo(4);
		assertThat(RecordingMail.SENT).filteredOn(m -> m.to().equals("ada@example.com")).hasSize(2)
				.allSatisfy(m -> assertThat(m.subject()).isEqualTo("New Plumber request in Surulere"));
		List<EmailSender.EmailMessage> toCustomer = RecordingMail.SENT.stream().filter(m -> m.to().equals("tola@example.com")).toList();
		assertThat(toCustomer).extracting(EmailSender.EmailMessage::subject)
				.containsExactlyInAnyOrder("Ada Plumbing is available", "Ada Plumbing can't take your request");
		assertThat(toCustomer).allSatisfy(m -> assertThat(m.body()).doesNotContain("08031234567")); // the artisan's number stays private too

		// Everything is marked sent, and a second run sends nothing again.
		assertThat(mongo.count(Query.query(Criteria.where("status").is(OutboxEvent.SENT)), "outbox_events")).isEqualTo(4);
		assertThat(dispatcher.dispatchDue()).isZero();
	}

	@Test
	void aFailingMailServerIsRetriedLaterWithoutLosingTheRequest() {
		ApiClient artisan = account("Ada Plumbing", "ada@example.com");
		String providerId = publishedProfile(artisan, "Ada Plumbing");
		ApiClient customer = account("Tola Bello", "tola@example.com");
		RecordingMail.SENT.clear(); // only the notification below, not the sign-up emails

		// The mail server is down while the customer sends a request: the request still succeeds…
		RecordingMail.down = true;
		String requestId = send(customer, plumbingRequest(providerId));
		assertThat(dispatcher.dispatchDue()).isZero();
		assertThat(mongo.findById(requestId, ServiceRequest.class)).isNotNull();

		// …and the email waits for a later attempt instead of being lost.
		org.bson.Document event = mongo.findOne(Query.query(Criteria.where("dedupKey").is("new-request:" + requestId)), org.bson.Document.class, "outbox_events");
		assertThat(event.getString("status")).isEqualTo(OutboxEvent.PENDING);
		assertThat(event.getInteger("attempts")).isEqualTo(1);
		assertThat(event.getString("lastError")).contains("SMTP server unreachable");
		assertThat(event.getDate("nextAttemptAt")).isInTheFuture();

		// Once it is due again and the server is back, it is sent exactly once.
		RecordingMail.down = false;
		assertThat(dispatcher.dispatchDue()).as("not due yet").isZero();
		mongo.updateFirst(new Query(), new org.springframework.data.mongodb.core.query.Update().set("nextAttemptAt", new java.util.Date(0)), "outbox_events");
		assertThat(dispatcher.dispatchDue()).isEqualTo(1);
		assertThat(RecordingMail.SENT).hasSize(1);
	}
}
