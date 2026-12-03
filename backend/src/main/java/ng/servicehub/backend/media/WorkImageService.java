package ng.servicehub.backend.media;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import ng.servicehub.backend.audit.AuditLog;
import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import ng.servicehub.backend.provider.ProviderProfile;
import ng.servicehub.backend.provider.ProviderRepository;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class WorkImageService {

	public static final long MAX_BYTES = 5L * 1024 * 1024;
	private static final int MAX_IMAGES_PER_ACCOUNT = 30;

	private final WorkImageRepository images;
	private final ImageStorage storage;
	private final ProviderRepository providers;
	private final MongoTemplate mongo;
	private final AuditLog audit;
	private final Clock clock;

	public WorkImageService(WorkImageRepository images, ImageStorage storage, ProviderRepository providers, MongoTemplate mongo, AuditLog audit, Clock clock) {
		this.images = images;
		this.storage = storage;
		this.providers = providers;
		this.mongo = mongo;
		this.audit = audit;
		this.clock = clock;
	}

	/**
	 * Checks size, count and real file type (from the bytes), then decodes and
	 * cleans the image (ImageSanitizer) and stores only the cleaned copy.
	 */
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
		ImageSanitizer.Clean clean = ImageSanitizer.clean(bytes, type);
		String key = storage.store(clean.bytes(), type);
		return images.save(new WorkImage(UUID.randomUUID().toString(), accountId, type.contentType(), clean.bytes().length, key, clock.instant(),
				clean.width(), clean.height(), WorkImage.UNREVIEWED, null, null, null));
	}

	/**
	 * The image bytes, if this viewer may see them: staff always (to review
	 * them), the owner always, others only via a published profile and never
	 * once staff rejected the image.
	 */
	public Optional<Loaded> loadVisible(String imageId, String viewerAccountId, boolean staff) {
		return images.findById(imageId)
				.filter(image -> staff || image.ownerAccountId().equals(viewerAccountId)
						|| (!image.rejected() && providers.existsByPublishedTrueAndWorkImageId(imageId)))
				.flatMap(image -> storage.load(image.storageKey()).map(bytes -> new Loaded(image.contentType(), bytes)));
	}

	public void delete(String imageId, String accountId) {
		WorkImage image = images.findById(imageId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Image not found."));
		if (!image.ownerAccountId().equals(accountId)) throw new ApiException(ErrorCode.FORBIDDEN, "This image belongs to another account.");
		storage.delete(image.storageKey());
		images.delete(image);
	}

	/** Profiles may only show images their owner uploaded and staff have not rejected. */
	public void requireOwned(Collection<String> imageIds, String accountId) {
		if (imageIds.isEmpty()) return;
		HashSet<String> unique = new HashSet<>(imageIds);
		if (images.countByIdInAndOwnerAccountId(unique, accountId) != unique.size()) {
			throw ApiException.field("work", "Use only images you uploaded.");
		}
		if (mongo.exists(Query.query(Criteria.where("_id").in(unique).and("moderation").is(WorkImage.REJECTED)), WorkImage.class)) {
			throw ApiException.field("work", "One of these photos was removed by our team. Please use another photo.");
		}
	}

	// ----- staff moderation ---------------------------------------------------------

	/** status: unreviewed (default), approved, rejected, all. Newest first. */
	public List<WorkImage> forReview(String status) {
		Criteria c = switch (status) {
			case "approved" -> Criteria.where("moderation").is(WorkImage.APPROVED);
			case "rejected" -> Criteria.where("moderation").is(WorkImage.REJECTED);
			case "all" -> new Criteria();
			default -> Criteria.where("moderation").nin(WorkImage.APPROVED, WorkImage.REJECTED);
		};
		return mongo.find(Query.query(c).with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(100), WorkImage.class);
	}

	/**
	 * approve, or reject (a reason is required). A rejected photo stops being
	 * public at once and is taken off every profile that showed it.
	 */
	public WorkImage moderate(String imageId, String decision, String reason, String staffId) {
		WorkImage image = images.findById(imageId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Image not found."));
		boolean reject = "reject".equals(decision);
		if (!reject && !"approve".equals(decision)) throw ApiException.field("decision", "Choose approve or reject.");
		if (reject && (reason == null || reason.strip().length() < 3)) throw ApiException.field("reason", "Say why the photo is removed.");
		Instant now = clock.instant();
		mongo.updateFirst(Query.query(Criteria.where("_id").is(imageId)), new Update().set("moderation", reject ? WorkImage.REJECTED : WorkImage.APPROVED)
				.set("moderationReason", reject ? reason.strip() : null).set("moderatedBy", staffId).set("moderatedAt", now), WorkImage.class);
		if (reject) {
			mongo.updateMulti(Query.query(Criteria.where("work.imageId").is(imageId)),
					new Update().pull("work", Map.of("imageId", imageId)), ProviderProfile.class);
		}
		audit.record(staffId, reject ? "work_image.rejected" : "work_image.approved", "work_image", imageId,
				reject ? Map.of("reason", reason.strip()) : Map.of());
		return images.findById(imageId).orElseThrow();
	}

	public record Loaded(String contentType, byte[] bytes) {
	}
}
