package ng.servicehub.backend.media;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import ng.servicehub.backend.ApiClient;
import ng.servicehub.backend.TestImages;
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

/** Stage 7 upload review: real images only, metadata removed, and staff can take photos down. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"app.security.cookie-secure=false",
		"app.storage.local-dir=target/test-uploads" })
@Import(TestcontainersConfig.class)
class UploadReviewIntegrationTest {

	private static final String PASSWORD = "SolarPass123";
	private static final String GPS = "GPSLatitude=6.5244N;GPSLongitude=3.3792E;HOME";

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

	private ApiClient segun;

	@BeforeEach
	void setUp() {
		rateLimiter.clear();
		for (String c : List.of("users", "sessions", "provider_profiles", "work_images", "audit_events")) mongo.remove(new Query(), c);
		segun = login("segun@example.com", true);
	}

	private ApiClient login(String email, boolean register) {
		ApiClient client = new ApiClient(port, jsonMapper);
		client.fetchCsrf();
		if (register) assertThat(client.register("Segun Adeyemi", email, PASSWORD).status()).isEqualTo(201);
		assertThat(client.login(email, PASSWORD).status()).isEqualTo(200);
		client.fetchCsrf();
		return client;
	}

	private ApiClient.Result upload(String name, String type, byte[] bytes) {
		return segun.upload("/api/v1/work-images", name, type, bytes);
	}

	@Test
	void locationMetadataIsRemovedFromJpegPhotos() {
		byte[] photo = TestImages.jpegWithExif(640, 480, GPS);
		assertThat(new String(photo, java.nio.charset.StandardCharsets.ISO_8859_1)).as("the test photo really carries it").contains(GPS);
		ApiClient.Result uploaded = upload("phone.jpg", "image/jpeg", photo);
		assertThat(uploaded.status()).as(uploaded.raw().body()).isEqualTo(201);
		String stored = segun.get("/api/v1/work-images/" + uploaded.json().get("id")).raw().body();
		assertThat(stored).doesNotContain("GPSLatitude").doesNotContain("Exif");
		Document saved = mongo.findOne(new Query(), Document.class, "work_images");
		assertThat(saved.getInteger("width")).isEqualTo(640);
		assertThat(saved.getString("moderation")).isEqualTo("unreviewed");
	}

	@Test
	void webpLocationChunksAreRemoved() {
		ApiClient.Result uploaded = upload("photo.webp", "image/webp", TestImages.webpWithExif(800, 600, GPS));
		assertThat(uploaded.status()).as(uploaded.raw().body()).isEqualTo(201);
		String stored = segun.get("/api/v1/work-images/" + uploaded.json().get("id")).raw().body();
		assertThat(stored).startsWith("RIFF").contains("WEBP").contains("VP8L").doesNotContain("GPSLatitude").doesNotContain("EXIF");
	}

	@Test
	void brokenTinyAndOversizedImagesAreRefused() {
		assertThat(upload("x.png", "image/png", TestImages.png(40, 40)).status()).as("too small").isEqualTo(400);
		assertThat(upload("bomb.png", "image/png", TestImages.pngClaiming(60_000, 60_000)).status()).as("decompression bomb").isEqualTo(400);
		byte[] cut = java.util.Arrays.copyOf(TestImages.jpeg(400, 300), 40);
		assertThat(upload("cut.jpg", "image/jpeg", cut).status()).as("truncated").isEqualTo(400);
		assertThat(upload("huge.webp", "image/webp", TestImages.webpWithExif(9000, 9000, "x")).status()).as("WebP too large").isEqualTo(400);
		assertThat(mongo.count(new Query(), "work_images")).isZero();
	}

	@Test
	void staffCanTakeAPhotoDownEverywhere() {
		String imageId = (String) upload("tap.png", "image/png", TestImages.png(400, 300)).json().get("id");
		Map<String, Object> body = new HashMap<>();
		body.put("displayName", "Segun Plumbing");
		body.put("primaryCategory", "Plumber");
		body.put("bio", "Leaks, taps and pumps.");
		body.put("baseArea", "Yaba");
		body.put("phone", "08031234567");
		body.put("services", List.of(Map.of("category", "Plumber", "name", "Leak repair", "description", "Fix a leak.", "pricingType", "starting", "priceKobo", 500000)));
		body.put("work", List.of(Map.of("imageId", imageId, "caption", "New tap")));
		String profileId = (String) segun.post("/api/v1/providers", body).json().get("id");
		segun.post("/api/v1/providers/" + profileId + "/publication", Map.of("published", true));
		ApiClient visitor = new ApiClient(port, jsonMapper);
		assertThat(visitor.get("/api/v1/work-images/" + imageId).status()).isEqualTo(200);

		mongo.getCollection("users").insertOne(new Document("email", "staff@example.com").append("fullName", "Staff").append("passwordHash",
				passwordEncoder.encode(PASSWORD)).append("roles", List.of("CUSTOMER", "ADMIN")).append("enabled", true));
		ApiClient staff = login("staff@example.com", false);
		assertThat(staff.getList("/api/v1/admin/work-images")).extracting(i -> i.get("id")).containsExactly(imageId);
		assertThat(segun.get("/api/v1/admin/work-images").status()).as("not staff").isEqualTo(403);
		assertThat(staff.post("/api/v1/admin/work-images/" + imageId + "/moderation", Map.of("decision", "reject")).status()).as("reason needed").isEqualTo(400);
		assertThat(staff.post("/api/v1/admin/work-images/" + imageId + "/moderation", Map.of("decision", "reject", "reason", "Someone else's photo")).json())
				.containsEntry("moderation", "rejected");

		assertThat(visitor.get("/api/v1/work-images/" + imageId).status()).as("hidden from the public").isEqualTo(404);
		assertThat(visitor.get("/api/v1/providers/" + profileId).json().get("work")).asList().isEmpty();
		assertThat(staff.get("/api/v1/work-images/" + imageId).status()).as("staff can still see what they removed").isEqualTo(200);
		assertThat(segun.patch("/api/v1/providers/" + profileId, Map.of("work", List.of(Map.of("imageId", imageId)))).status()).as("can't put it back").isEqualTo(400);
		assertThat(mongo.count(Query.query(org.springframework.data.mongodb.core.query.Criteria.where("action").is("work_image.rejected")), "audit_events")).isEqualTo(1);
	}
}
