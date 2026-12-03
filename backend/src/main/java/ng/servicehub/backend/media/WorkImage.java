package ng.servicehub.backend.media;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Metadata for one uploaded work photo. The bytes are in {@link ImageStorage}
 * under {@code storageKey} (already cleaned of metadata by ImageSanitizer).
 * An image belongs to the account that uploaded it and is publicly visible
 * only once it is attached to a published profile, and never after staff
 * reject it.
 *
 * moderation: null or "unreviewed" (new), "approved", "rejected".
 */
@Document("work_images")
public record WorkImage(@Id String id, String ownerAccountId, String contentType, long sizeBytes, String storageKey, Instant createdAt,
		Integer width, Integer height, String moderation, String moderationReason, String moderatedBy, Instant moderatedAt) {

	public static final String UNREVIEWED = "unreviewed";
	public static final String APPROVED = "approved";
	public static final String REJECTED = "rejected";

	public boolean rejected() {
		return REJECTED.equals(moderation);
	}
}
