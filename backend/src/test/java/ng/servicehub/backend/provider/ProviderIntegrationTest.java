package ng.servicehub.backend.provider;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

/**
 * Provider profiles, public search, admin verification and work images,
 * over real HTTP against a real MongoDB (Testcontainers).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"app.security.cookie-secure=false",
		"app.login-rate-limit.max-attempts-per-ip=1000",
		"app.storage.local-dir=target/test-uploads" })
@Import(TestcontainersConfig.class)
class ProviderIntegrationTest {

	private static final String PASSWORD = "SolarPass123";
	// The smallest valid PNG header bytes are enough for the signature check.
	private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D, 'I', 'H', 'D', 'R' };

	@LocalServerPort
	int port;
	@Autowired
	JsonMapper jsonMapper;
	@Autowired
	MongoTemplate mongo;
	@Autowired
	PasswordEncoder passwordEncoder;
	@Autowired
	LoginRateLimiter rateLimiter;

	@BeforeEach
	void clean() {
		rateLimiter.clear();
		for (String collection : List.of("users", "sessions", "provider_profiles", "work_images")) {
			mongo.remove(new Query(), collection);
		}
	}

	// --- helpers ---------------------------------------------------------------

	private ApiClient account(String name, String email) {
		ApiClient client = new ApiClient(port, jsonMapper);
		client.fetchCsrf();
		assertThat(client.register(name, email, PASSWORD).status()).isEqualTo(201);
		assertThat(client.login(email, PASSWORD).status()).isEqualTo(200);
		client.fetchCsrf();
		return client;
	}

	private ApiClient admin() {
		mongo.getCollection("users").insertOne(new Document("email", "admin@example.com").append("fullName", "Site Admin")
				.append("passwordHash", passwordEncoder.encode(PASSWORD)).append("roles", List.of("CUSTOMER", "ADMIN"))
				.append("enabled", true).append("intent", "customer"));
		ApiClient client = new ApiClient(port, jsonMapper);
		client.fetchCsrf();
		assertThat(client.login("admin@example.com", PASSWORD).status()).isEqualTo(200);
		client.fetchCsrf();
		return client;
	}

	private static Map<String, Object> profile(String name, String category, String area, long priceKobo) {
		Map<String, Object> body = new HashMap<>();
		body.put("displayName", name);
		body.put("primaryCategory", category);
		body.put("bio", "Leaks, taps and pumps. Tidy work.");
		body.put("experienceYears", 6);
		body.put("baseArea", area);
		body.put("serviceAreas", List.of(area, "Surulere"));
		body.put("availability", "Available today");
		body.put("phone", "08031234567");
		body.put("services", List.of(Map.of("category", category, "name", "Leak repair", "description", "Fix a leaking pipe or tap.",
				"pricingType", "starting", "priceKobo", priceKobo)));
		return body;
	}

	private String createPublished(ApiClient owner, String name, String area, long priceKobo) {
		String id = (String) owner.post("/api/v1/providers", profile(name, "Plumber", area, priceKobo)).json().get("id");
		assertThat(owner.post("/api/v1/providers/" + id + "/publication", Map.of("published", true)).status()).isEqualTo(200);
		return id;
	}

	@SuppressWarnings("unchecked")
	private List<String> searchIds(String query) {
		List<Map<String, Object>> items = (List<Map<String, Object>>) new ApiClient(port, jsonMapper).get("/api/v1/providers" + query).json().get("items");
		List<String> ids = new ArrayList<>();
		items.forEach(item -> ids.add((String) item.get("id")));
		return ids;
	}

	// --- publication and search ---------------------------------------------------

	@Test
	void unpublishedProfilesNeverAppearInSearchOrByLink() {
		ApiClient segun = account("Segun Adeyemi", "segun@example.com");
		ApiClient.Result created = segun.post("/api/v1/providers", profile("Segun Plumbing", "Plumber", "Yaba", 700_000));
		String id = (String) created.json().get("id");

		assertThat(created.status()).isEqualTo(201);
		assertThat(created.json()).containsEntry("published", false).containsEntry("phone", "08031234567");
		assertThat(searchIds("")).doesNotContain(id);
		assertThat(searchIds("?category=Plumber&area=yaba")).doesNotContain(id);
		assertThat(new ApiClient(port, jsonMapper).get("/api/v1/providers/" + id).status()).isEqualTo(404);
		assertThat(segun.get("/api/v1/me/provider").json()).containsEntry("id", id);

		segun.post("/api/v1/providers/" + id + "/publication", Map.of("published", true));
		assertThat(searchIds("?category=Plumber&area=YABA")).containsExactly(id);

		segun.post("/api/v1/providers/" + id + "/publication", Map.of("published", false));
		assertThat(searchIds("")).doesNotContain(id);
		assertThat(new ApiClient(port, jsonMapper).get("/api/v1/providers/" + id).status()).isEqualTo(404);
	}

	@Test
	void publicProfileNeverIncludesPhoneEmailOrOwner() {
		ApiClient segun = account("Segun Adeyemi", "segun@example.com");
		String id = createPublished(segun, "Segun Plumbing", "Yaba", 700_000);

		ApiClient.Result result = new ApiClient(port, jsonMapper).get("/api/v1/providers/" + id);

		assertThat(result.json()).doesNotContainKeys("phone", "contactPhone", "email", "ownerAccountId", "verification");
		assertThat(result.raw().body()).doesNotContain("08031234567", "segun@example.com");
		assertThat(result.json()).containsEntry("startingPriceKobo", 700_000);
	}

	@Test
	void contactDetailsInPublicTextAreRejected() {
		ApiClient segun = account("Segun Adeyemi", "segun@example.com");
		Map<String, Object> body = profile("Segun Plumbing", "Plumber", "Yaba", 700_000);
		body.put("bio", "Call me on 0803 123 4567 or WhatsApp");

		ApiClient.Result result = segun.post("/api/v1/providers", body);

		assertThat(result.status()).isEqualTo(400);
		assertThat(result.errors()).extracting(error -> error.get("field")).contains("bio");
	}

	@Test
	void searchFiltersByCategoryAreaPriceAvailabilityAndSorts() {
		String cheap = createPublished(account("Ada", "ada@example.com"), "Ada Fixes", "Ikeja", 500_000);
		String pricey = createPublished(account("Bola", "bola@example.com"), "Bola Pipes", "Yaba", 1_500_000);

		assertThat(searchIds("?category=Plumber&sort=price")).containsExactly(cheap, pricey);
		assertThat(searchIds("?maxPriceKobo=1000000")).containsExactly(cheap);
		assertThat(searchIds("?area=Ikeja")).containsExactly(cheap);
		assertThat(searchIds("?area=surulere&sort=price")).containsExactly(cheap, pricey);
		assertThat(searchIds("?category=Electrician")).isEmpty();
		assertThat(searchIds("?available=true")).contains(cheap, pricey);
		assertThat(searchIds("?q=bola")).containsExactly(pricey);
		assertThat(searchIds("?sort=anything-else")).hasSize(2); // unknown sort falls back safely
	}

	@Test
	void onlyEnabledCategoriesAreOfferedOrAccepted() {
		@SuppressWarnings("unchecked")
		List<Map<String, Object>> categories = (List<Map<String, Object>>) (Object) jsonMapper.readValue(
				new ApiClient(port, jsonMapper).get("/api/v1/categories").raw().body(), List.class);
		assertThat(categories).extracting(c -> c.get("name")).containsExactly("Electrician", "Plumber", "Cleaner", "AC technician", "Painter");

		ApiClient.Result caterer = account("Kosi", "kosi@example.com").post("/api/v1/providers", profile("Kosi Kitchen", "Caterer", "Yaba", 1_000_000));
		assertThat(caterer.status()).isEqualTo(400);
		assertThat(searchIds("?category=Caterer")).isEmpty();
	}

	// --- ownership --------------------------------------------------------------

	@Test
	void oneArtisanCannotEditOrPublishAnothersProfile() {
		ApiClient segun = account("Segun Adeyemi", "segun@example.com");
		String id = (String) segun.post("/api/v1/providers", profile("Segun Plumbing", "Plumber", "Yaba", 700_000)).json().get("id");
		ApiClient musa = account("Musa Abubakar", "musa@example.com");

		ApiClient.Result edit = musa.patch("/api/v1/providers/" + id, Map.of("displayName", "Hijacked", "bio", "Mine now"));
		ApiClient.Result publish = musa.post("/api/v1/providers/" + id + "/publication", Map.of("published", true));

		assertThat(edit.status()).isEqualTo(403);
		assertThat(edit.json()).containsEntry("code", "FORBIDDEN");
		assertThat(publish.status()).isEqualTo(403);
		Map<String, Object> stored = segun.get("/api/v1/me/provider").json();
		assertThat(stored).containsEntry("displayName", "Segun Plumbing").containsEntry("published", false);
		assertThat(musa.get("/api/v1/me/provider").status()).isEqualTo(404);
	}

	@Test
	void ownershipCannotBeTakenThroughTheRequestBody() {
		ApiClient segun = account("Segun Adeyemi", "segun@example.com");
		String id = (String) segun.post("/api/v1/providers", profile("Segun Plumbing", "Plumber", "Yaba", 700_000)).json().get("id");
		ApiClient musa = account("Musa Abubakar", "musa@example.com");
		String segunAccount = (String) segun.get("/api/v1/me/provider").json().get("ownerAccountId");

		segun.patch("/api/v1/providers/" + id, Map.of("ownerAccountId", "someone-else", "demo", true, "idChecked", true));
		Map<String, Object> musaBody = profile("Musa Pipes", "Plumber", "Ikeja", 900_000);
		musaBody.put("ownerAccountId", segunAccount);
		musa.post("/api/v1/providers", musaBody);

		assertThat(segun.get("/api/v1/me/provider").json()).containsEntry("ownerAccountId", segunAccount).containsEntry("idChecked", false);
		assertThat(musa.get("/api/v1/me/provider").json().get("ownerAccountId")).isNotEqualTo(segunAccount);
	}

	@Test
	void onlyOneProfilePerAccount() {
		ApiClient segun = account("Segun Adeyemi", "segun@example.com");
		segun.post("/api/v1/providers", profile("Segun Plumbing", "Plumber", "Yaba", 700_000));

		ApiClient.Result second = segun.post("/api/v1/providers", profile("Segun Again", "Plumber", "Yaba", 700_000));

		assertThat(second.status()).isEqualTo(409);
		assertThat(second.json()).containsEntry("code", "PROFILE_EXISTS");
	}

	// --- verification -------------------------------------------------------------

	@Test
	void artisansCannotVerifyThemselvesOnlyAdminsCan() {
		ApiClient segun = account("Segun Adeyemi", "segun@example.com");
		String id = createPublished(segun, "Segun Plumbing", "Yaba", 700_000);
		Map<String, Object> checks = Map.of("idChecked", true, "guarantorChecked", true, "referencesChecked", true, "note", "Checked in person");

		ApiClient.Result self = segun.put("/api/v1/admin/providers/" + id + "/verification", checks);
		ApiClient anonymous = new ApiClient(port, jsonMapper);
		anonymous.fetchCsrf();
		ApiClient.Result noLogin = anonymous.put("/api/v1/admin/providers/" + id + "/verification", checks);

		assertThat(self.status()).isEqualTo(403);
		assertThat(self.json()).containsEntry("code", "FORBIDDEN");
		assertThat(noLogin.status()).isEqualTo(401);
		assertThat(new ApiClient(port, jsonMapper).get("/api/v1/providers/" + id).json()).containsEntry("idChecked", false);

		ApiClient.Result byAdmin = admin().put("/api/v1/admin/providers/" + id + "/verification", checks);

		assertThat(byAdmin.status()).isEqualTo(200);
		assertThat(new ApiClient(port, jsonMapper).get("/api/v1/providers/" + id).json())
				.containsEntry("idChecked", true).containsEntry("guarantorChecked", true).doesNotContainKey("note");
	}

	// --- work images ----------------------------------------------------------------

	@Test
	void workImagesAreCheckedByContentAndPrivateUntilPublished() {
		ApiClient segun = account("Segun Adeyemi", "segun@example.com");
		ApiClient.Result fake = segun.upload("/api/v1/work-images", "photo.png", "image/png", "not really a picture".getBytes(StandardCharsets.UTF_8));
		ApiClient.Result upload = segun.upload("/api/v1/work-images", "photo.png", "image/png", PNG);
		String imageId = (String) upload.json().get("id");

		assertThat(fake.status()).isEqualTo(400);
		assertThat(upload.status()).isEqualTo(201);
		assertThat(upload.json()).containsEntry("contentType", "image/png");
		assertThat(new ApiClient(port, jsonMapper).get("/api/v1/work-images/" + imageId).status()).isEqualTo(404);
		assertThat(segun.get("/api/v1/work-images/" + imageId).status()).isEqualTo(200);

		Map<String, Object> body = profile("Segun Plumbing", "Plumber", "Yaba", 700_000);
		body.put("work", List.of(Map.of("imageId", imageId, "caption", "New kitchen tap")));
		String id = (String) segun.post("/api/v1/providers", body).json().get("id");
		segun.post("/api/v1/providers/" + id + "/publication", Map.of("published", true));

		ApiClient.Result publicImage = new ApiClient(port, jsonMapper).get("/api/v1/work-images/" + imageId);
		assertThat(publicImage.status()).isEqualTo(200);
		assertThat(publicImage.header("Content-Type")).isEqualTo("image/png");
	}

	@Test
	void artisansCannotUseOrDeleteAnotherAccountsImages() {
		ApiClient segun = account("Segun Adeyemi", "segun@example.com");
		String imageId = (String) segun.upload("/api/v1/work-images", "photo.png", "image/png", PNG).json().get("id");
		ApiClient musa = account("Musa Abubakar", "musa@example.com");

		Map<String, Object> body = profile("Musa Pipes", "Plumber", "Ikeja", 900_000);
		body.put("work", List.of(Map.of("imageId", imageId)));
		assertThat(musa.post("/api/v1/providers", body).status()).isEqualTo(400);
		assertThat(musa.delete("/api/v1/work-images/" + imageId).status()).isEqualTo(403);
		assertThat(segun.delete("/api/v1/work-images/" + imageId).status()).isEqualTo(204);
	}
}
