package ng.servicehub.backend.migration;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;

import ng.servicehub.backend.catalog.Category;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Loads the category list from catalog/categories.json, which is exported from
 * the frontend's categories.js by scripts/export-seed-data.mjs. Only the five
 * launch services are enabled. Existing categories are left untouched, so an
 * admin's later enable/disable choices are never overwritten.
 */
@Component
class V004SeedCategories implements Migration {

	private final JsonMapper json;

	V004SeedCategories(JsonMapper json) {
		this.json = json;
	}

	@Override
	public int version() {
		return 4;
	}

	@Override
	public String description() {
		return "categories: seed from catalog/categories.json (5 launch services enabled)";
	}

	@Override
	public void apply(MongoTemplate mongo) {
		for (Category category : load()) {
			if (!mongo.exists(org.springframework.data.mongodb.core.query.Query.query(
					org.springframework.data.mongodb.core.query.Criteria.where("_id").is(category.slug())), Category.class)) {
				mongo.insert(category);
			}
		}
	}

	private List<Category> load() {
		try (InputStream in = new ClassPathResource("catalog/categories.json").getInputStream()) {
			return json.readValue(in, new TypeReference<List<Category>>() { });
		}
		catch (IOException ex) {
			throw new UncheckedIOException("catalog/categories.json is missing or invalid", ex);
		}
	}
}
