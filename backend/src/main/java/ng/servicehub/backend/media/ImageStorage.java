package ng.servicehub.backend.media;

import java.util.Optional;

/**
 * Where image bytes live. The rest of the app only knows storage keys, so the
 * local-disk version can later be swapped for Cloudinary or S3 by adding
 * another implementation of this interface; no other code changes.
 */
public interface ImageStorage {

	/** Saves the bytes and returns a generated key (never based on user input). */
	String store(byte[] bytes, ImageType type);

	Optional<byte[]> load(String key);

	void delete(String key);
}
