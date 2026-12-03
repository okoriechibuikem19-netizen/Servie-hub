package ng.servicehub.backend.payment;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
 * Stage 4 with the simulated gateway (the default). The same PaymentService
 * rules apply to Paystack; only the gateway behind the interface changes.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"app.security.cookie-secure=false",
		"app.login-rate-limit.max-attempts-per-ip=1000",
		"app.notifications.poll-interval=1h" })
@Import(TestcontainersConfig.class)
class PaymentIntegrationTest {

	private static final String PASSWORD = "SolarPass123";

	@LocalServerPort
	int port;
	@Autowired
	JsonMapper jsonMapper;
	@Autowired
	MongoTemplate mongo;
	@Autowired
	LoginRateLimiter rateLimiter;

	private ApiClient artisan;
	private ApiClient customer;
	private String providerId;

	@BeforeEach
	void setUp() {
		rateLimiter.clear();
		for (String c : List.of("users", "sessions", "provider_profiles", "service_requests", "request_private_details", "outbox_events",
				"payment_orders", "payment_transactions", "payment_webhook_events", "request_connections", "simulated_charges")) {
			mongo.remove(new Query(), c);
		}
		artisan = account("Ada Plumbing", "ada@example.com");
		providerId = publishedProfile(artisan);
		customer = account("Tola Bello", "tola@example.com");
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

	private String publishedProfile(ApiClient owner) {
		Map<String, Object> body = new HashMap<>();
		body.put("displayName", "Ada Plumbing");
		body.put("primaryCategory", "Plumber");
		body.put("bio", "Leaks, taps and pumps. Tidy work.");
		body.put("baseArea", "Yaba");
		body.put("serviceAreas", List.of("Yaba", "Surulere"));
		body.put("phone", "08031234567");
		body.put("services", List.of(Map.of("category", "Plumber", "name", "Leak repair", "description", "Fix a leaking pipe or tap.",
				"pricingType", "starting", "priceKobo", 1500000)));
		String id = (String) owner.post("/api/v1/providers", body).json().get("id");
		owner.post("/api/v1/providers/" + id + "/publication", Map.of("published", true));
		return id;
	}

	private String request() {
		String tomorrow = LocalDate.now().plusDays(2).toString();
		Map<String, Object> body = new HashMap<>();
		body.put("providerId", providerId);
		body.put("service", "Leak repair");
		body.put("serviceCategory", "Plumber");
		body.put("answers", Map.of("requestDetails", "Kitchen tap drips all night."));
		body.put("area", "Surulere");
		body.put("address", "14 Example Street");
		body.put("date", tomorrow);
		body.put("customerName", "Tola Bello");
		body.put("phone", "08098765432");
		ApiClient.Result created = customer.post("/api/v1/requests", body, key());
		assertThat(created.status()).as(created.raw().body()).isEqualTo(201);
		return (String) created.json().get("id");
	}

	/** A request the artisan has said "available" to. */
	private String availableRequest() {
		String id = request();
		assertThat(artisan.post("/api/v1/requests/" + id + "/provider-response", Map.of("response", "available")).status()).isEqualTo(200);
		return id;
	}

	private static Map<String, String> key() {
		return Map.of("Idempotency-Key", UUID.randomUUID().toString());
	}

	private ApiClient.Result checkout(ApiClient who, String requestId) {
		return who.post("/api/v1/requests/" + requestId + "/payment-checkout", Map.of(), key());
	}

	private String reference(String requestId) {
		ApiClient.Result started = checkout(customer, requestId);
		assertThat(started.status()).as(started.raw().body()).isEqualTo(200);
		return (String) started.json().get("reference");
	}

	private String state(String requestId) {
		return (String) customer.get("/api/v1/requests/" + requestId + "/connection").json().get("state");
	}

	private String requestStatus(String requestId) {
		return (String) customer.get("/api/v1/requests/" + requestId).json().get("status");
	}

	private long count(String collection) {
		return mongo.count(new Query(), collection);
	}

	private ApiClient.Result simulate(String reference, String outcome) {
		return customer.post("/api/v1/demo-checkout/" + reference + "/outcome", Map.of("outcome", outcome));
	}

	// --- tests -------------------------------------------------------------------

	@Test
	void payingGoesThroughServerVerificationAndConnectsExactlyOnce() {
		String requestId = availableRequest();
		ApiClient.Result started = checkout(customer, requestId);
		assertThat(started.status()).isEqualTo(200);
		// The server sets the price and says it is the demo gateway.
		assertThat(started.json()).containsEntry("amountKobo", 100000).containsEntry("currency", "NGN")
				.containsEntry("provider", "simulated").containsEntry("demoMode", true);
		String reference = (String) started.json().get("reference");
		assertThat((String) started.json().get("checkoutUrl")).endsWith("/demo-checkout/" + reference);

		// Asking to verify before anything was paid changes nothing: there is no "paid" flag to send.
		assertThat(customer.post("/api/v1/payments/" + reference + "/verify", Map.of("status", "success", "paid", true)).json())
				.containsEntry("state", "checkout_pending");
		assertThat(requestStatus(requestId)).isEqualTo("available");

		// The simulated gateway records a success; the server verifies it and connects.
		assertThat(simulate(reference, "success").json()).containsEntry("state", "confirmed");
		assertThat(customer.get("/api/v1/requests/" + requestId).json()).containsEntry("status", "connected").containsEntry("communicationAvailable", true);

		// Refreshing, verifying again and clicking again: still exactly one of everything.
		for (int i = 0; i < 3; i++) {
			customer.post("/api/v1/payments/" + reference + "/verify", Map.of());
			simulate(reference, "success");
		}
		assertThat(count("request_connections")).isEqualTo(1);
		assertThat(count("payment_transactions")).isEqualTo(1);
		assertThat(count("payment_orders")).isEqualTo(1);
		assertThat(mongo.count(Query.query(Criteria.where("type").is("CONNECTED")), "outbox_events")).isEqualTo(1);
		assertThat(checkout(customer, requestId).status()).as("already paid").isEqualTo(409);
	}

	@Test
	void onlyTheOwningCustomerCanPayAndOnlyOnceTheArtisanIsAvailable() {
		String pending = request();
		ApiClient.Result tooEarly = checkout(customer, pending);
		assertThat(tooEarly.status()).isEqualTo(409);
		assertThat(tooEarly.json()).containsEntry("code", "PAYMENT_NOT_ALLOWED");

		String declined = request();
		artisan.post("/api/v1/requests/" + declined + "/provider-response", Map.of("response", "declined"));
		assertThat(checkout(customer, declined).status()).isEqualTo(409);

		String cancelled = availableRequest();
		customer.post("/api/v1/requests/" + cancelled + "/cancel", Map.of());
		assertThat(checkout(customer, cancelled).status()).isEqualTo(409);

		String available = availableRequest();
		ApiClient stranger = account("Femi Ade", "femi@example.com");
		assertThat(checkout(stranger, available).status()).isEqualTo(404);
		assertThat(checkout(artisan, available).status()).isEqualTo(404);
		assertThat(customer.post("/api/v1/requests/" + available + "/payment-checkout", Map.of()).status()).as("no Idempotency-Key").isEqualTo(400);
		assertThat(count("payment_orders")).isZero();

		// Strangers cannot see or drive someone else's checkout either.
		String reference = reference(available);
		assertThat(stranger.get("/api/v1/demo-checkout/" + reference).status()).isEqualTo(404);
		assertThat(stranger.post("/api/v1/demo-checkout/" + reference + "/outcome", Map.of("outcome", "success")).status()).isEqualTo(404);
		assertThat(stranger.post("/api/v1/payments/" + reference + "/verify", Map.of()).status()).isEqualTo(404);
		assertThat(state(available)).isEqualTo("checkout_pending");
	}

	@Test
	void oneOrderPerRequestAndRetriesReuseTheOpenCheckout() {
		String requestId = availableRequest();
		Map<String, String> sameKey = key();
		ApiClient.Result first = customer.post("/api/v1/requests/" + requestId + "/payment-checkout", Map.of(), sameKey);
		ApiClient.Result retry = customer.post("/api/v1/requests/" + requestId + "/payment-checkout", Map.of(), sameKey);
		ApiClient.Result newKey = checkout(customer, requestId);
		assertThat(retry.json().get("reference")).isEqualTo(first.json().get("reference"));
		assertThat(newKey.json().get("reference")).as("an open checkout is reused").isEqualTo(first.json().get("reference"));
		assertThat(count("payment_orders")).isEqualTo(1);
		assertThat(count("simulated_charges")).isEqualTo(1);
	}

	@Test
	void concurrentConfirmationsGrantTheConnectionExactlyOnce() throws Exception {
		String requestId = availableRequest();
		String reference = reference(requestId);
		// The customer paid at the gateway; now eight browser tabs/servers confirm at the same moment.
		mongo.updateFirst(Query.query(Criteria.where("_id").is(reference)), new Update().set("outcome", "success"), "simulated_charges");
		List<ApiClient> sessions = new ArrayList<>();
		for (int i = 0; i < 8; i++) sessions.add(login("tola@example.com"));
		ExecutorService pool = Executors.newFixedThreadPool(8);
		List<Future<ApiClient.Result>> results = new ArrayList<>();
		for (ApiClient session : sessions) results.add(pool.submit(() -> session.post("/api/v1/payments/" + reference + "/verify", Map.of())));
		pool.shutdown();
		for (Future<ApiClient.Result> result : results) {
			assertThat(result.get().status()).as(result.get().raw().body()).isEqualTo(200);
			assertThat(result.get().json()).containsEntry("state", "confirmed");
		}
		assertThat(count("request_connections")).isEqualTo(1);
		assertThat(count("payment_transactions")).isEqualTo(1);
		assertThat(mongo.count(Query.query(Criteria.where("type").is("CONNECTED")), "outbox_events")).isEqualTo(1);
		assertThat(requestStatus(requestId)).isEqualTo("connected");
	}

	@Test
	void aWrongAmountIsNeverGranted() {
		String requestId = availableRequest();
		String reference = reference(requestId);
		// The gateway reports ₦500 paid instead of ₦1,000 (a tampered or misconfigured payment).
		mongo.updateFirst(Query.query(Criteria.where("_id").is(reference)), new Update().set("amountKobo", 50000L).set("outcome", "success"), "simulated_charges");
		assertThat(customer.post("/api/v1/payments/" + reference + "/verify", Map.of()).json()).containsEntry("state", "review_required");
		assertThat(requestStatus(requestId)).isEqualTo("available");
		assertThat(count("request_connections")).isZero();
		assertThat(checkout(customer, requestId).status()).as("no second charge while it is reviewed").isEqualTo(409);

		// The wrong currency is refused the same way.
		String other = availableRequest();
		String ref2 = reference(other);
		mongo.updateFirst(Query.query(Criteria.where("_id").is(ref2)), new Update().set("currency", "USD").set("outcome", "success"), "simulated_charges");
		assertThat(customer.post("/api/v1/payments/" + ref2 + "/verify", Map.of()).json()).containsEntry("state", "review_required");
		assertThat(count("request_connections")).isZero();
	}

	@Test
	void aFailedPaymentLeavesTheRequestPayableWithANewReference() {
		String requestId = availableRequest();
		String first = reference(requestId);
		assertThat(simulate(first, "failure").json()).containsEntry("state", "failed");
		assertThat(requestStatus(requestId)).isEqualTo("available");
		// A failed payment cannot be turned into a success afterwards.
		assertThat(simulate(first, "success").json()).containsEntry("state", "failed");

		String second = reference(requestId);
		assertThat(second).isNotEqualTo(first);
		assertThat(count("payment_orders")).as("still one order").isEqualTo(1);
		assertThat(simulate(second, "success").json()).containsEntry("state", "confirmed");
		assertThat(requestStatus(requestId)).isEqualTo("connected");
	}

	@Test
	void aPaymentThatArrivesAfterCancellationIsNotGrantedAndIsOwedBack() {
		String requestId = availableRequest();
		String reference = reference(requestId);
		// The customer cancels while the payment page is still open, then pays anyway.
		assertThat(customer.post("/api/v1/requests/" + requestId + "/cancel", Map.of()).json()).containsEntry("status", "cancelled");
		assertThat(simulate(reference, "success").json()).containsEntry("state", "refund_pending");
		assertThat(requestStatus(requestId)).isEqualTo("cancelled");
		assertThat(count("request_connections")).isZero();
		assertThat(count("payment_transactions")).as("the money is recorded, so it can be refunded").isEqualTo(1);
	}

	@Test
	void theWebhookNeedsAValidSignature() {
		ApiClient anonymous = new ApiClient(port, jsonMapper).withoutCsrfHeader();
		ApiClient.Result result = anonymous.post("/api/v1/payments/webhook", Map.of("event", "charge.success", "data", Map.of("reference", "SH-x")));
		assertThat(result.status()).isEqualTo(401);
		assertThat(result.json()).containsEntry("code", "INVALID_SIGNATURE");
		assertThat(count("payment_webhook_events")).isZero();
	}
}
