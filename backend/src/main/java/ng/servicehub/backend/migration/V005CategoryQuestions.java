package ng.servicehub.backend.migration;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;

import ng.servicehub.backend.catalog.Category;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Adds each category's request questions (from catalog/categories.json) so the
 * server can validate customer answers. Only the {@code questions} field is
 * set; {@code enabled} and the rest are left as they are.
 */
@Component
class V005CategoryQuestions implements Migration {

	private final JsonMapper json;

	V005CategoryQuestions(JsonMapper json) {
		this.json = json;
	}

	@Override
	public int version() {
		return 5;
	}

	@Override
	public String description() {
		return "categories: add request questions";
	}

	@Override
	public void apply(MongoTemplate mongo) {
		for (Category category : load()) {
			mongo.updateFirst(Query.query(Criteria.where("_id").is(category.slug())), Update.update("questions", category.questions()), Category.class);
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
