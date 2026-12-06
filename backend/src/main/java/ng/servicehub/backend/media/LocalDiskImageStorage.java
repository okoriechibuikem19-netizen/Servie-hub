package ng.servicehub.backend.media;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Stores images as files under {@code app.storage.local-dir} (default
 * ./data/uploads). Fine for development and a single server. For production
 * with several servers, implement {@link ImageStorage} with Cloudinary or S3.
 */
@Component
@ConditionalOnProperty(name = "app.storage.provider", havingValue = "local", matchIfMissing = true)
public class LocalDiskImageStorage implements ImageStorage {

	// Keys are generated here, so anything else (e.g. "../../etc") is refused.
	private static final Pattern KEY = Pattern.compile("^[0-9a-f-]{36}\\.(jpg|png|webp)$");

	private final Path root;

	public LocalDiskImageStorage(@Value("${app.storage.local-dir:./data/uploads}") String dir) {
		this.root = Path.of(dir).toAbsolutePath().normalize();
	}

	@Override
	public String store(byte[] bytes, ImageType type) {
		String key = UUID.randomUUID() + "." + type.extension();
		try {
			Files.createDirectories(root);
			Files.write(root.resolve(key), bytes);
			return key;
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Could not save image", ex);
		}
	}

	@Override
	public Optional<byte[]> load(String key) {
		if (key == null || !KEY.matcher(key).matches()) return Optional.empty();
		try {
			Path file = root.resolve(key);
			return Files.exists(file) ? Optional.of(Files.readAllBytes(file)) : Optional.empty();
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Could not read image", ex);
		}
	}

	@Override
	public void delete(String key) {
		if (key == null || !KEY.matcher(key).matches()) return;
		try {
			Files.deleteIfExists(root.resolve(key));
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Could not delete image", ex);
		}
	}
}
