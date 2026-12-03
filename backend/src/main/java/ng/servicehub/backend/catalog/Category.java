package ng.servicehub.backend.catalog;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A service category, e.g. "Electrician". Seeded from the frontend's
 * categories.js (migration V004). Only enabled categories can be searched or
 * chosen by new artisans; disabled ones stay so old records still make sense.
 */
@Document("categories")
public record Category(@Id String slug, String name, String groupId, String groupLabel, boolean enabled, int sortOrder) {
}
