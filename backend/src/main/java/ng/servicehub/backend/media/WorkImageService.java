package ng.servicehub.backend.media;

import java.io.IOException;
import java.time.Clock;
import java.util.Collection;
import java.util.HashSet;
import java.util.Optional;
import java.util.UUID;

import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import ng.servicehub.backend.provider.ProviderRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class WorkImageService {

	public static final long MAX_BYTES = 5L * 1024 * 1024;
	private static final int MAX_IMAGES_PER_ACCOUNT = 30;

	private final WorkImageRepository images;
	private final ImageStorage storage;
	private final ProviderRepository providers;
	private final Clock clock;

	public WorkImageService(WorkImageRepository images, ImageStorage storage, ProviderRepository providers, Clock clock) {
		this.images = images;
		this.storage = storage;
		this.providers = providers;
		this.clock = clock;
	}

	/** Checks size, count and real file type (from the bytes), then stores it. */
	public WorkImage upload(MultipartFile file, String accountId) {
		if (file == null || file.isEmpty()) throw ApiException.field("file", "Choose an image to upload.");
		if (file.getSize() > MAX_BYTES) throw ApiException.field("file", "Each image must be 5 MB or smaller.");
		if (images.countByOwnerAccountId(accountId) >= MAX_IMAGES_PER_ACCOUNT) throw ApiException.field("file", "You can upload up to 30 images. Delete one first.");
		byte[] bytes;
		try {
			bytes = file.getBytes();
		}
		catch (IOException ex) {
			throw ApiException.field("file", "The image could not be read. Try another file.");
		}
		ImageType type = ImageType.detect(bytes).orElseThrow(() -> ApiException.field("file", "Upload a JPG, PNG or WebP image."));
		String key = storage.store(bytes, type);
		return images.save(new WorkImage(UUID.randomUUID().toString(), accountId, type.contentType(), bytes.length, key, clock.instant()));
	}

	/** The image bytes, if this viewer may see them: the owner always, others only via a published profile. */
	public Optional<Loaded> loadVisible(String imageId, String viewerAccountId) {
		return images.findById(imageId)
				.filter(image -> image.ownerAccountId().equals(viewerAccountId) || providers.existsByPublishedTrueAndWorkImageId(imageId))
				.flatMap(image -> storage.load(image.storageKey()).map(bytes -> new Loaded(image.contentType(), bytes)));
	}

	public void delete(String imageId, String accountId) {
		WorkImage image = images.findById(imageId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Image not found."));
		if (!image.ownerAccountId().equals(accountId)) throw new ApiException(ErrorCode.FORBIDDEN, "This image belongs to another account.");
		storage.delete(image.storageKey());
		images.delete(image);
	}

	/** Profiles may only show images their owner uploaded. */
	public void requireOwned(Collection<String> imageIds, String accountId) {
		if (imageIds.isEmpty()) return;
		HashSet<String> unique = new HashSet<>(imageIds);
		if (images.countByIdInAndOwnerAccountId(unique, accountId) != unique.size()) {
			throw ApiException.field("work", "Use only images you uploaded.");
		}
	}

	public record Loaded(String contentType, byte[] bytes) {
	}
}
