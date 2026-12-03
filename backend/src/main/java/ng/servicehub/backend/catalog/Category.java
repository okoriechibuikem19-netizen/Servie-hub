package ng.servicehub.backend.catalog;

import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A service category, e.g. "Electrician". Seeded from the frontend's
 * categories.js (migration V004). Only enabled categories can be searched or
 * chosen by new artisans; disabled ones stay so old records still make sense.
 *
 * {@code questions} are what the request form asks for this category (added by
 * V005). Customer answers are validated against them on the server.
 */
@Document("categories")
public record Category(@Id String slug, String name, String groupId, String groupLabel, boolean enabled, int sortOrder,
		List<Question> questions) {

	/**
	 * One request-form question. type is text, textarea, select, number or date;
	 * options only for select, min only for number.
	 */
	public record Question(String key, String label, String type, boolean required, List<String> options, Integer min) {
	}

	public List<Question> questions() {
		return questions == null ? List.of() : questions;
	}
}
