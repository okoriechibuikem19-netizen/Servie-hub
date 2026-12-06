package ng.servicehub.backend.auth;

import static org.assertj.core.api.Assertions.assertThat;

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
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * End-to-end tests over real HTTP against a real MongoDB (Testcontainers).
 * Each test uses fresh ApiClient instances, which act like separate browsers.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"app.security.cookie-secure=false",
		"app.login-rate-limit.max-failures-per-email=5",
		"app.login-rate-limit.max-attempts-per-ip=1000" })
@Import(TestcontainersConfig.class)
class AuthIntegrationTest {

	private static final String PASSWORD = "SolarPass123";

	@LocalServerPort
	int port;
	@Autowired
	JsonMapper jsonMapper;
	@Autowired
	MongoTemplate mongo;
	@Autowired
	MongoTransactionManager transactionManager;

	@Autowired
	ng.servicehub.backend.security.LoginRateLimiter rateLimiter;

	@BeforeEach
	void cleanDatabase() {
		rateLimiter.clear();
		mongo.remove(new org.springframework.data.mongodb.core.query.Query(), "users");
		mongo.remove(new org.springframework.data.mongodb.core.query.Query(), "sessions");
	}

	private ApiClient browser() {
		ApiClient client = new ApiClient(port, jsonMapper);
		client.fetchCsrf();
		return client;
	}

	private ApiClient loggedIn(String email) {
		ApiClient client = browser();
		assertThat(client.register("Ada Okafor", email, PASSWORD).status()).isEqualTo(201);
		assertThat(client.login(email, PASSWORD).status()).isEqualTo(200);
		client.fetchCsrf(); // login replaces the CSRF token
		return client;
	}

	// --- CSRF ---------------------------------------------------------------

	@Test
	void csrfEndpointReturnsTokenAndSetsReadableCookie() {
		ApiClient client = new ApiClient(port, jsonMapper);
		ApiClient.Result result = client.get("/api/v1/auth/csrf");

		assertThat(result.status()).isEqualTo(200);
		assertThat(result.json()).containsEntry("headerName", "X-XSRF-TOKEN");
		assertThat(result.json().get("token")).isEqualTo(client.cookies().get("XSRF-TOKEN"));
		assertThat(result.setCookie("XSRF-TOKEN")).doesNotContainIgnoringCase("HttpOnly");
		// Asking for a CSRF token must not create a server session.
		assertThat(client.cookies()).doesNotContainKey("SESSION");
	}

	@Test
	void postWithoutCsrfHeaderIsRejectedWithJson403() {
		ApiClient client = browser().withoutCsrfHeader();
		ApiClient.Result result = client.register("Ada Okafor", "ada@example.com", PASSWORD);

		assertThat(result.status()).isEqualTo(403);
		assertThat(result.header("Content-Type")).startsWith("application/problem+json");
		assertThat(result.json()).containsEntry("code", "CSRF_INVALID").containsEntry("status", 403);
		assertThat(mongo.getCollection("users").countDocuments()).isZero();
	}

	@Test
	void postWithWrongCsrfTokenIsRejected() {
		// Double-submit check: the header must equal the cookie. A cross-site attacker
		// cannot read the cookie, so they can only guess the header value.
		ApiClient client = browser().withForgedCsrfHeader("forged-token");
		assertThat(client.login("ada@example.com", PASSWORD).json()).containsEntry("code", "CSRF_INVALID");
	}

	// --- Register ------------------------------------------------------------

	@Test
	void registerCreatesCustomerWithBcryptHashAndNoSecretsInResponse() {
		ApiClient.Result result = browser().register("  Ada Okafor ", "Ada@Example.COM", PASSWORD);

		assertThat(result.status()).isEqualTo(201);
		assertThat(result.json()).containsEntry("email", "ada@example.com").containsEntry("fullName", "Ada Okafor")
				.containsEntry("roles", List.of("CUSTOMER")).doesNotContainKeys("password", "passwordHash");
		Document stored = mongo.getCollection("users").find().first();
		assertThat(stored.getString("passwordHash")).startsWith("{bcrypt}$2");
		assertThat(stored.getString("passwordHash")).doesNotContain(PASSWORD);
	}

	@Test
	void registerNeverAcceptsRolesFromTheClient() {
		ApiClient client = browser();
		ApiClient.Result result = client.post("/api/v1/auth/register", Map.of(
				"fullName", "Sneaky User", "email", "sneaky@example.com", "password", PASSWORD,
				// Includes a role that no longer exists: the API must ignore the field entirely.
				"roles", List.of("ADMIN", "TECHNICIAN"), "role", "ADMIN"));

		assertThat(result.status()).isEqualTo(201);
		assertThat(result.json()).containsEntry("roles", List.of("CUSTOMER"));
		assertThat(mongo.getCollection("users").find().first().getList("roles", String.class)).containsExactly("CUSTOMER");
	}

	@Test
	void registerStoresIntentAsPreferenceOnly() {
		ApiClient client = browser();
		ApiClient.Result provider = client.post("/api/v1/auth/register", Map.of(
				"fullName", "Segun Adeyemi", "email", "segun@example.com", "password", PASSWORD, "intent", "provider"));
		ApiClient.Result customer = client.register("Ada Okafor", "ada@example.com", PASSWORD);
		ApiClient.Result invalid = client.post("/api/v1/auth/register", Map.of(
				"fullName", "Odd Value", "email", "odd@example.com", "password", PASSWORD, "intent", "admin"));

		assertThat(provider.json()).containsEntry("intent", "provider").containsEntry("roles", List.of("CUSTOMER"));
		assertThat(customer.json()).containsEntry("intent", "customer");
		assertThat(invalid.status()).isEqualTo(400);
		assertThat(client.login("segun@example.com", PASSWORD).json()).containsEntry("intent", "provider");
	}

	@Test
	void registerRejectsDuplicateEmailIgnoringCase() {
		browser().register("Ada Okafor", "ada@example.com", PASSWORD);
		ApiClient.Result result = browser().register("Another Ada", " ADA@example.com ", PASSWORD);

		assertThat(result.status()).isEqualTo(409);
		assertThat(result.json()).containsEntry("code", "EMAIL_TAKEN");
		assertThat(mongo.getCollection("users").countDocuments()).isEqualTo(1);
	}

	@Test
	void registerValidationReturnsFieldErrors() {
		ApiClient.Result result = browser().register("", "not-an-email", "short");

		assertThat(result.status()).isEqualTo(400);
		assertThat(result.json()).containsEntry("code", "VALIDATION_FAILED");
		assertThat(result.errors()).extracting(error -> error.get("field")).contains("fullName", "email", "password");
	}

	@Test
	void registerRejectsPasswordsLongerThanBcryptCanHash() {
		String tooManyBytes = "ééééééééééééééééééééééééééééééééééééé1a"; // 38 chars, 76 bytes
		ApiClient.Result result = browser().register("Ada Okafor", "ada@example.com", tooManyBytes);

		assertThat(result.status()).isEqualTo(400);
		assertThat(result.errors()).extracting(error -> error.get("field")).containsExactly("password");
	}

	@Test
	void malformedJsonGetsTheSameErrorShape() {
		ApiClient client = browser();
		ApiClient.Result result = client.post("/api/v1/auth/login", "this is not json");

		assertThat(result.status()).isEqualTo(400);
		assertThat(result.json()).containsKeys("type", "title", "status", "code", "detail", "instance");
	}

	// --- Login, /me, sessions -------------------------------------------------

	@Test
	void loginStartsSessionStoredInMongoAndMeReturnsTheUser() {
		ApiClient client = browser();
		client.register("Ada Okafor", "ada@example.com", PASSWORD);
		ApiClient.Result login = client.login("ADA@example.com", PASSWORD);

		assertThat(login.status()).isEqualTo(200);
		assertThat(login.json()).containsEntry("email", "ada@example.com").containsEntry("roles", List.of("CUSTOMER"));
		assertThat(login.setCookie("SESSION")).containsIgnoringCase("HttpOnly").containsIgnoringCase("SameSite=Lax");
		assertThat(mongo.getCollection("sessions").countDocuments()).isEqualTo(1);

		ApiClient.Result me = client.get("/api/v1/me");
		assertThat(me.status()).isEqualTo(200);
		assertThat(me.json()).containsEntry("email", "ada@example.com").containsEntry("fullName", "Ada Okafor");
	}

	@Test
	void meWithoutSessionIsJson401() {
		ApiClient.Result result = new ApiClient(port, jsonMapper).get("/api/v1/me");

		assertThat(result.status()).isEqualTo(401);
		assertThat(result.header("Content-Type")).startsWith("application/problem+json");
		assertThat(result.json()).containsEntry("code", "UNAUTHENTICATED").containsEntry("instance", "/api/v1/me");
	}

	@Test
	void wrongPasswordAndUnknownEmailGiveTheSameAnswer() {
		ApiClient client = browser();
		client.register("Ada Okafor", "ada@example.com", PASSWORD);

		ApiClient.Result wrongPassword = client.login("ada@example.com", "WrongPass999");
		ApiClient.Result unknownEmail = client.login("nobody@example.com", PASSWORD);

		assertThat(wrongPassword.status()).isEqualTo(401);
		assertThat(unknownEmail.status()).isEqualTo(401);
		assertThat(wrongPassword.json()).isEqualTo(unknownEmail.json());
		assertThat(client.cookies()).doesNotContainKey("SESSION");
	}

	@Test
	void loginGivesANewSessionIdAndOldIdsStopWorking() {
		ApiClient client = loggedIn("ada@example.com");
		String firstSession = client.cookies().get("SESSION");

		// Logging in again (e.g. on a shared device) must issue a different id...
		assertThat(client.login("ada@example.com", PASSWORD).status()).isEqualTo(200);
		String secondSession = client.cookies().get("SESSION");
		assertThat(secondSession).isNotBlank().isNotEqualTo(firstSession);

		// ...and the old id must no longer identify anyone.
		ApiClient attacker = new ApiClient(port, jsonMapper);
		attacker.cookies().put("SESSION", firstSession);
		assertThat(attacker.get("/api/v1/me").status()).isEqualTo(401);
	}

	@Test
	void sessionIdPlantedBeforeLoginIsNotKept() {
		ApiClient client = browser();
		client.register("Ada Okafor", "ada@example.com", PASSWORD);
		client.cookies().put("SESSION", "planted-by-attacker");

		client.login("ada@example.com", PASSWORD);

		assertThat(client.cookies().get("SESSION")).isNotEqualTo("planted-by-attacker");
		ApiClient attacker = new ApiClient(port, jsonMapper);
		attacker.cookies().put("SESSION", "planted-by-attacker");
		assertThat(attacker.get("/api/v1/me").status()).isEqualTo(401);
	}

	@Test
	void loginReplacesTheCsrfToken() {
		ApiClient client = browser();
		client.register("Ada Okafor", "ada@example.com", PASSWORD);
		String before = client.cookies().get("XSRF-TOKEN");

		client.login("ada@example.com", PASSWORD);

		assertThat(client.cookies().get("XSRF-TOKEN")).isNotBlank().isNotEqualTo(before);
	}

	// --- Rate limiting --------------------------------------------------------

	@Test
	void repeatedWrongPasswordsAreRateLimitedEvenForTheRightPassword() {
		ApiClient client = browser();
		client.register("Ada Okafor", "ada@example.com", PASSWORD);
		for (int i = 0; i < 5; i++) {
			assertThat(client.login("ada@example.com", "WrongPass999").status()).isEqualTo(401);
		}

		ApiClient.Result blocked = client.login("ada@example.com", PASSWORD);

		assertThat(blocked.status()).isEqualTo(429);
		assertThat(blocked.json()).containsEntry("code", "TOO_MANY_ATTEMPTS");
		assertThat(Integer.parseInt(blocked.header("Retry-After"))).isPositive();
		// A different account from the same browser is not affected.
		client.register("Bola Ade", "bola@example.com", PASSWORD);
		assertThat(client.login("bola@example.com", PASSWORD).status()).isEqualTo(200);
	}

	// --- Logout ---------------------------------------------------------------

	@Test
	void logoutEndsTheSessionEverywhere() {
		ApiClient client = loggedIn("ada@example.com");
		String sessionId = client.cookies().get("SESSION");

		ApiClient.Result logout = client.post("/api/v1/auth/logout", null);

		assertThat(logout.status()).isEqualTo(204);
		assertThat(client.cookies()).doesNotContainKey("SESSION");
		assertThat(client.get("/api/v1/me").status()).isEqualTo(401);
		ApiClient copy = new ApiClient(port, jsonMapper);
		copy.cookies().put("SESSION", sessionId);
		assertThat(copy.get("/api/v1/me").status()).isEqualTo(401);
		assertThat(mongo.getCollection("sessions").countDocuments()).isZero();
	}

	@Test
	void logoutRequiresCsrf() {
		ApiClient client = loggedIn("ada@example.com").withoutCsrfHeader();

		assertThat(client.post("/api/v1/auth/logout", null).status()).isEqualTo(403);
		assertThat(client.get("/api/v1/me").status()).isEqualTo(200);
	}

	// --- Database set-up ------------------------------------------------------

	@Test
	void startupMigrationsCreatedTheUniqueEmailIndex() {
		assertThat(mongo.indexOps("users").getIndexInfo())
				.anySatisfy(index -> {
					assertThat(index.getName()).isEqualTo("users_email_unique");
					assertThat(index.isUnique()).isTrue();
				});
		assertThat(mongo.getCollection("schema_migrations").find(new Document("_id", 1)).first()).isNotNull();
		assertThat(mongo.getCollection("schema_migrations").find(new Document("_id", 2)).first()).isNotNull();
	}

	@Test
	void retiredTechnicianRoleIsRemovedByMigrationV002() {
		mongo.getCollection("users").insertOne(new Document("email", "old@example.com").append("fullName", "Old Account")
				.append("passwordHash", "{bcrypt}x").append("roles", List.of("TECHNICIAN")).append("enabled", true));

		new ng.servicehub.backend.migration.MigrationTestAccess(mongo).apply(2);

		assertThat(mongo.getCollection("users").find(new Document("email", "old@example.com")).first().getList("roles", String.class))
				.containsExactly("CUSTOMER");
	}

	@Test
	void multiDocumentTransactionsWorkBecauseMongoIsAReplicaSet() {
		TransactionTemplate tx = new TransactionTemplate(transactionManager);
		try {
			tx.executeWithoutResult(status -> {
				mongo.insert(new Document("_id", "a"), "tx_check");
				mongo.insert(new Document("_id", "b"), "tx_check");
				status.setRollbackOnly();
			});
			assertThat(mongo.getCollection("tx_check").countDocuments()).isZero();
		}
		finally {
			mongo.dropCollection("tx_check");
		}
	}

	@Test
	void healthEndpointIsPublicAndUnknownPathsReturnJson404() {
		ApiClient client = new ApiClient(port, jsonMapper);
		// Render's health check: /health, with no details. No other actuator endpoint exists.
		assertThat(client.get("/health").json()).containsOnlyKeys("status").containsEntry("status", "UP");
		assertThat(client.get("/actuator/health").status()).isNotEqualTo(200);
		assertThat(client.get("/info").status()).isNotEqualTo(200);
		assertThat(client.get("/env").status()).isNotEqualTo(200);

		ApiClient.Result notFound = loggedIn("ada@example.com").get("/api/v1/nothing-here");
		assertThat(notFound.status()).isEqualTo(404);
		assertThat(notFound.json()).containsEntry("code", "NOT_FOUND");
	}

	@Test
	void corsAllowsOnlyTheRealFrontend() throws Exception {
		java.net.http.HttpClient http = java.net.http.HttpClient.newHttpClient();
		java.util.function.Function<String, java.net.http.HttpResponse<String>> preflight = origin -> {
			try {
				return http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:" + port + "/api/v1/auth/login"))
						.method("OPTIONS", java.net.http.HttpRequest.BodyPublishers.noBody())
						.header("Origin", origin).header("Access-Control-Request-Method", "POST")
						.header("Access-Control-Request-Headers", "content-type,x-xsrf-token").build(),
						java.net.http.HttpResponse.BodyHandlers.ofString());
			}
			catch (Exception ex) {
				throw new IllegalStateException(ex);
			}
		};
		// The default allowed origin is PUBLIC_URL (http://127.0.0.1:5173 in tests).
		var allowed = preflight.apply("http://127.0.0.1:5173");
		assertThat(allowed.statusCode()).isEqualTo(200);
		assertThat(allowed.headers().firstValue("Access-Control-Allow-Origin")).hasValue("http://127.0.0.1:5173");
		assertThat(allowed.headers().firstValue("Access-Control-Allow-Credentials")).hasValue("true");

		var stranger = preflight.apply("https://evil.example");
		assertThat(stranger.statusCode()).isEqualTo(403);
		assertThat(stranger.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
	}

	@Test
	@org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
	void logsMaskPersonalDataAndSecrets(org.springframework.boot.test.system.CapturedOutput output) {
		org.slf4j.LoggerFactory.getLogger("ng.servicehub.backend.test").warn(
				"to ada.obi@example.com (a***@example.com), phone 08031234567 or +2348031234567, link https://x/reset?token=abcDEF123_-x, key sk_test_abc123, id 65f08031234567abcdef1234");
		assertThat(output.getOut()).contains("to <email> (<email>), phone <phone> or <phone>, link https://x/reset?token=<hidden>, key sk_<hidden>, id 65f08031234567abcdef1234")
				.doesNotContain("ada.obi@").doesNotContain("abcDEF123");
	}
}
