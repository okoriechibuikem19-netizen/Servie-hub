package ng.servicehub.backend.media;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Work photos in Cloudinary, for hosts whose disk does not survive a restart
 * (Render). Chosen with IMAGE_STORAGE=cloudinary; the account comes from
 * CLOUDINARY_URL (cloudinary://API_KEY:API_SECRET@CLOUD_NAME), never from code.
 *
 * Images are uploaded as "authenticated": Cloudinary will not serve them from a
 * plain public URL. The browser still only ever talks to our API
 * (GET /api/v1/work-images/{id}); the server fetches the bytes with a signed URL
 * after WorkImageService has checked the photo may be shown (approved, published).
 * So hiding or deleting a photo in the admin area really hides it.
 *
 * The storage key keeps the same shape as on disk ("uuid.jpg"), so switching
 * storage needs no database change (old local photos are simply not found).
 */
@Component
@ConditionalOnProperty(name = "app.storage.provider", havingValue = "cloudinary")
public class CloudinaryImageStorage implements ImageStorage {

	private static final Pattern KEY = Pattern.compile("^([0-9a-f-]{36})\\.(jpg|png|webp)$");

	private final Cloudinary cloudinary;
	private final String folder;
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

	public CloudinaryImageStorage(@Value("${app.storage.cloudinary.url:}") String url,
			@Value("${app.storage.cloudinary.folder:servicehub/work-images}") String folder) {
		if (url == null || url.isBlank()) {
			throw new IllegalStateException("IMAGE_STORAGE=cloudinary needs CLOUDINARY_URL (cloudinary://API_KEY:API_SECRET@CLOUD_NAME)");
		}
		// Spaces or line breaks sneak in when the value is pasted into a dashboard.
		// None are valid inside the URL, so drop them instead of failing.
		String cleaned = url.replaceAll("\\s+", "");
		try {
			this.cloudinary = new Cloudinary(cleaned);
		} catch (RuntimeException e) {
			// Never pass on the SDK's error: its message contains the whole URL,
			// API secret included, and would end up in the host's logs.
			throw new IllegalStateException("CLOUDINARY_URL is not a valid cloudinary://API_KEY:API_SECRET@CLOUD_NAME address");
		}
		this.cloudinary.config.secure = true;
		this.cloudinary.config.analytics = false; // no SDK tracking parameter on URLs
		this.folder = folder.replaceAll("^/+|/+$", "");
	}

	@Override
	public String store(byte[] bytes, ImageType type) {
		String id = UUID.randomUUID().toString();
		try {
			cloudinary.uploader().upload(bytes, ObjectUtils.asMap(
					"public_id", publicId(id),
					"type", "authenticated",   // no public URL
					"resource_type", "image",
					"overwrite", false,
					"unique_filename", false));
			return id + "." + type.extension();
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Could not upload image", ex);
		}
		catch (RuntimeException ex) {
			// The SDK reports Cloudinary errors (bad key, over quota) as RuntimeException.
			throw new IllegalStateException("Could not upload image: " + ex.getClass().getSimpleName(), ex);
		}
	}

	@Override
	public Optional<byte[]> load(String key) {
		var match = key == null ? null : KEY.matcher(key);
		if (match == null || !match.matches()) return Optional.empty();
		HttpRequest request = HttpRequest.newBuilder(URI.create(signedUrl(match.group(1), match.group(2))))
				.timeout(Duration.ofSeconds(20)).GET().build();
		try {
			HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
			if (response.statusCode() == 404) return Optional.empty();
			if (response.statusCode() != 200) throw new IllegalStateException("Cloudinary answered " + response.statusCode());
			return Optional.of(response.body());
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Could not load image", ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Interrupted while loading image", ex);
		}
	}

	@Override
	public void delete(String key) {
		var match = key == null ? null : KEY.matcher(key);
		if (match == null || !match.matches()) return;
		try {
			Map<?, ?> result = cloudinary.uploader().destroy(publicId(match.group(1)),
					ObjectUtils.asMap("type", "authenticated", "resource_type", "image", "invalidate", true));
			Object outcome = result.get("result");
			if (!"ok".equals(outcome) && !"not found".equals(outcome)) {
				throw new IllegalStateException("Cloudinary did not delete the image: " + outcome);
			}
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Could not delete image", ex);
		}
	}

	/** Signed with our API secret, so only this server can make it; never sent to the browser. */
	String signedUrl(String id, String extension) {
		return cloudinary.url().type("authenticated").resourceType("image").signed(true).secure(true)
				.format(extension).generate(publicId(id));
	}

	private String publicId(String id) {
		return folder.isEmpty() ? id : folder + "/" + id;
	}
}
