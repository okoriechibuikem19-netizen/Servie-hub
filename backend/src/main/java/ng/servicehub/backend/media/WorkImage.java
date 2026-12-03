package ng.servicehub.backend.media;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Metadata for one uploaded work photo. The bytes are in {@link ImageStorage}
 * under {@code storageKey}. An image belongs to the account that uploaded it
 * and is publicly visible only once it is attached to a published profile.
 */
@Document("work_images")
public record WorkImage(@Id String id, String ownerAccountId, String contentType, long sizeBytes, String storageKey, Instant createdAt) {
}
