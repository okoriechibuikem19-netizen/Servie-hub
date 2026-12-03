package ng.servicehub.backend.migration;

import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.PartialIndexFilter;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.stereotype.Component;

/**
 * Indexes for the catalogue:
 * - one profile per owner account (demo profiles have no owner, so the rule
 *   only applies where ownerAccountId is set);
 * - public search by published + category (with price), by area, and price sorting;
 * - finding which published profile shows a given work image;
 * - categories by name, and work images by owner.
 */
@Component
class V003ProviderCatalogIndexes implements Migration {

	@Override
	public int version() {
		return 3;
	}

	@Override
	public String description() {
		return "provider_profiles, work_images, categories: indexes";
	}

	@Override
	public void apply(MongoTemplate mongo) {
		var profiles = mongo.indexOps("provider_profiles");
		profiles.createIndex(new Index().on("ownerAccountId", Sort.Direction.ASC).unique().named("provider_owner_unique")
				.partial(PartialIndexFilter.of(Criteria.where("ownerAccountId").type(2)))); // 2 = BSON string
		// categories and areaKeys are both arrays, and MongoDB refuses a compound
		// index over two arrays ("cannot index parallel arrays"), so each gets its own.
		profiles.createIndex(new Index().on("published", Sort.Direction.ASC).on("categories", Sort.Direction.ASC).on("sortPriceKobo", Sort.Direction.ASC).named("provider_category"));
		profiles.createIndex(new Index().on("published", Sort.Direction.ASC).on("areaKeys", Sort.Direction.ASC).named("provider_area"));
		profiles.createIndex(new Index().on("published", Sort.Direction.ASC).on("sortPriceKobo", Sort.Direction.ASC).named("provider_price"));
		profiles.createIndex(new Index().on("work.imageId", Sort.Direction.ASC).named("provider_work_image"));
		mongo.indexOps("work_images").createIndex(new Index().on("ownerAccountId", Sort.Direction.ASC).named("work_image_owner"));
		mongo.indexOps("categories").createIndex(new Index().on("name", Sort.Direction.ASC).unique().named("category_name_unique"));
		mongo.indexOps("categories").createIndex(new Index().on("enabled", Sort.Direction.ASC).on("sortOrder", Sort.Direction.ASC).named("category_enabled_order"));
		// Make sure the collections exist even before any data is written.
		for (String name : new String[] { "provider_profiles", "work_images", "categories" }) {
			if (!mongo.collectionExists(name)) mongo.createCollection(name);
		}
		mongo.getCollection("schema_migrations").find(new Document()).first();
	}
}
