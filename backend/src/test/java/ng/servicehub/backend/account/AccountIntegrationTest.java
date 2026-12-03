package ng.servicehub.backend.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ng.servicehub.backend.ApiClient;
import ng.servicehub.backend.TestcontainersConfig;
import ng.servicehub.backend.notification.EmailSender;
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
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import tools.jackson.databind.json.JsonMapper;

/** Forgot/reset password and email verification, with hashed, single-use, expiring tokens. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"app.security.cookie-secure=false",
		"app.security.require-verified-email=true",
		"app.login-rate-limit.max-attempts-per-ip=1000" })
@Import({ TestcontainersConfig.class, AccountIntegrationTest.Mailbox.class })
class AccountIntegrationTest {

	private static final String PASSWORD = "SolarPass123";
	private static final Pattern LINK_TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");

	@TestConfiguration(proxyBeanMethods = false)
	static class Mailbox {
		static final List<EmailSender.EmailMessage> SENT = new CopyOnWriteArrayList<>();

		@Bean
		@Primary
		EmailSender capture() {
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
	LoginRateLimiter loginLimiter;

	@BeforeEach
	void clean() {
		loginLimiter.clear();
		Mailbox.SENT.clear();
		for (String c : List.of("users", "sessions", "account_tokens", "provider_profiles", "audit_events")) mongo.remove(new Query(), c);
	}

	private ApiClient register(String email) {
		ApiClient c = new ApiClient(port, jsonMapper);
		c.fetchCsrf();
		assertThat(c.register("Tola Bello", email, PASSWORD).status()).isEqualTo(201);
		return c;
	}

	private ApiClient login(String email, String password) {
		ApiClient c = new ApiClient(port, jsonMapper);
		c.fetchCsrf();
		assertThat(c.login(email, password).status()).isEqualTo(200);
		c.fetchCsrf();
		return c;
	}

	/** The token from the last email with this subject, like clicking its link. */
	private static String linkFrom(String subjectStart) {
		EmailSender.EmailMessage mail = Mailbox.SENT.reversed().stream().filter(m -> m.subject().startsWith(subjectStart)).findFirst().orElseThrow();
		Matcher m = LINK_TOKEN.matcher(mail.body());
		assertThat(m.find()).isTrue();
		return m.group(1);
	}

	private Map<String, Object> profile() {
		Map<String, Object> body = new HashMap<>();
		body.put("displayName", "Tola Fixes");
		body.put("primaryCategory", "Plumber");
		body.put("bio", "Leaks and taps.");
		body.put("baseArea", "Yaba");
		body.put("phone", "08031111111");
		body.put("services", List.of(Map.of("category", "Plumber", "name", "Leak repair", "description", "Fix a leak.", "pricingType", "starting", "priceKobo", 500000)));
		return body;
	}

	@Test
	void anEmailMustBeConfirmedBeforeWeRelyOnIt() {
		register("tola@example.com");
		ApiClient tola = login("tola@example.com", PASSWORD);
		assertThat(tola.get("/api/v1/me").json()).containsEntry("emailVerified", false);
		ApiClient.Result blocked = tola.post("/api/v1/providers", profile());
		assertThat(blocked.status()).isEqualTo(403);
		assertThat(blocked.json()).containsEntry("code", "EMAIL_NOT_VERIFIED");

		String token = linkFrom("Confirm your email");
		// Only a hash is stored; the link's token is nowhere in the database.
		assertThat(mongo.findAll(org.bson.Document.class, "account_tokens").toString()).doesNotContain(token);

		ApiClient anyone = new ApiClient(port, jsonMapper);
		anyone.fetchCsrf();
		assertThat(anyone.post("/api/v1/auth/verify-email", Map.of("token", token)).status()).isEqualTo(200);
		assertThat(anyone.post("/api/v1/auth/verify-email", Map.of("token", token)).status()).as("single use").isEqualTo(400);
		assertThat(tola.get("/api/v1/me").json()).containsEntry("emailVerified", true);
		assertThat(tola.post("/api/v1/providers", profile()).status()).isEqualTo(201);
	}

	@Test
	void aNewVerificationLinkReplacesTheOldOneAndLinksExpire() {
		register("tola@example.com");
		ApiClient tola = login("tola@example.com", PASSWORD);
		String first = linkFrom("Confirm your email");
		assertThat(tola.post("/api/v1/auth/resend-verification", Map.of()).status()).isEqualTo(202);
		String second = linkFrom("Confirm your email");
		assertThat(second).isNotEqualTo(first);

		ApiClient anyone = new ApiClient(port, jsonMapper);
		anyone.fetchCsrf();
		assertThat(anyone.post("/api/v1/auth/verify-email", Map.of("token", first)).status()).as("replaced").isEqualTo(400);
		mongo.updateMulti(new Query(), new Update().set("expiresAt", Instant.now().minusSeconds(1)), "account_tokens");
		assertThat(anyone.post("/api/v1/auth/verify-email", Map.of("token", second)).status()).as("expired").isEqualTo(400);
		assertThat(anyone.post("/api/v1/auth/verify-email", Map.of("token", "made-up-token-made-up-token")).status()).isEqualTo(400);
	}

	@Test
	void forgottenPasswordsAreResetOnceAndEverySessionIsSignedOut() {
		register("tola@example.com");
		ApiClient oldSession = login("tola@example.com", PASSWORD);
		ApiClient anyone = new ApiClient(port, jsonMapper);
		anyone.fetchCsrf();

		// The same answer whether or not the email has an account.
		Map<String, Object> unknown = anyone.post("/api/v1/auth/password-reset", Map.of("email", "nobody@example.com")).json();
		Map<String, Object> known = anyone.post("/api/v1/auth/password-reset", Map.of("email", "Tola@Example.com")).json();
		assertThat(unknown).isEqualTo(known);
		assertThat(Mailbox.SENT).filteredOn(m -> m.to().equals("nobody@example.com")).isEmpty();
		String token = linkFrom("Reset your Service Hub password");

		assertThat(anyone.post("/api/v1/auth/reset-password", Map.of("token", token, "password", "short")).status()).as("weak password").isEqualTo(400);
		assertThat(anyone.post("/api/v1/auth/reset-password", Map.of("token", token, "password", "NewSecret456")).status()).isEqualTo(200);
		assertThat(anyone.post("/api/v1/auth/reset-password", Map.of("token", token, "password", "Another789x")).status()).as("single use").isEqualTo(400);

		assertThat(oldSession.get("/api/v1/me").status()).as("signed out everywhere").isEqualTo(401);
		ApiClient again = new ApiClient(port, jsonMapper);
		again.fetchCsrf();
		assertThat(again.login("tola@example.com", PASSWORD).status()).as("old password").isEqualTo(401);
		assertThat(login("tola@example.com", "NewSecret456").get("/api/v1/me").json()).as("the link proved the inbox").containsEntry("emailVerified", true);
	}

	@Test
	void aSessionSavedBackDuringTheResetIsStillSignedOut() {
		register("tola@example.com");
		ApiClient sameBrowser = login("tola@example.com", PASSWORD);
		ApiClient otherDevice = login("tola@example.com", PASSWORD);
		sameBrowser.post("/api/v1/auth/password-reset", Map.of("email", "tola@example.com"));
		String token = linkFrom("Reset your Service Hub password");
		// What a request still running on another device does: it writes its session back after the reset deleted it.
		List<org.bson.Document> before = mongo.findAll(org.bson.Document.class, "sessions");

		// The reset is sent from the browser that is still logged in (it saves its own session back as it ends).
		assertThat(sameBrowser.post("/api/v1/auth/reset-password", Map.of("token", token, "password", "NewSecret456")).status()).isEqualTo(200);
		for (org.bson.Document session : before) mongo.getCollection("sessions").replaceOne(new org.bson.Document("_id", session.get("_id")), session,
				new com.mongodb.client.model.ReplaceOptions().upsert(true));

		assertThat(sameBrowser.get("/api/v1/me").status()).as("the browser that reset").isEqualTo(401);
		assertThat(otherDevice.get("/api/v1/me").status()).as("a session written back late").isEqualTo(401);
		assertThat(login("tola@example.com", "NewSecret456").get("/api/v1/me").status()).as("a new login works").isEqualTo(200);
	}

	@Test
	void anOlderResetLinkStopsWorkingWhenANewOneIsSent() {
		register("tola@example.com");
		ApiClient anyone = new ApiClient(port, jsonMapper);
		anyone.fetchCsrf();
		anyone.post("/api/v1/auth/password-reset", Map.of("email", "tola@example.com"));
		String first = linkFrom("Reset your Service Hub password");
		anyone.post("/api/v1/auth/password-reset", Map.of("email", "tola@example.com"));
		assertThat(anyone.post("/api/v1/auth/reset-password", Map.of("token", first, "password", "NewSecret456")).status()).isEqualTo(400);
		mongo.updateMulti(new Query(), new Update().set("expiresAt", Instant.now().minusSeconds(1)), "account_tokens");
		assertThat(anyone.post("/api/v1/auth/reset-password", Map.of("token", linkFrom("Reset your Service Hub password"), "password", "NewSecret456")).status())
				.as("30 minutes are over").isEqualTo(400);
	}
}
