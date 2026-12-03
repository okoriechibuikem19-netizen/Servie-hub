package ng.servicehub.backend.migration;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;

/**
 * Reviews: _id is the request id (one review per request). An artisan's
 * visible reviews newest first, and the staff queue.
 */
@Component
class V011ReviewIndexes implements Migration {

	@Override
	public int version() {
		return 11;
	}

	@Override
	public String description() {
		return "reviews: collection and indexes";
	}

	@Override
	public void apply(MongoTemplate mongo) {
		if (!mongo.collectionExists("reviews")) mongo.createCollection("reviews");
		mongo.indexOps("reviews").createIndex(new Index().on("providerId", Sort.Direction.ASC).on("hidden", Sort.Direction.ASC)
				.on("createdAt", Sort.Direction.DESC).named("review_provider_visible"));
		mongo.indexOps("reviews").createIndex(new Index().on("hidden", Sort.Direction.ASC).on("createdAt", Sort.Direction.DESC).named("review_staff_queue"));
	}
}
