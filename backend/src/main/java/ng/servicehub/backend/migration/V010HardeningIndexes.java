package ng.servicehub.backend.migration;

import java.time.Duration;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;

/**
 * Stage 7:
 * - rate_limits: each window document is deleted once its expiresAt passes (TTL 0);
 * - admin_mfa: staff two-step secrets (_id = account id);
 * - work_images: the photo review queue (moderation, newest first).
 */
@Component
class V010HardeningIndexes implements Migration {

	@Override
	public int version() {
		return 10;
	}

	@Override
	public String description() {
		return "rate_limits TTL, admin_mfa, work image review queue";
	}

	@Override
	public void apply(MongoTemplate mongo) {
		for (String name : new String[] { "rate_limits", "admin_mfa" }) {
			if (!mongo.collectionExists(name)) mongo.createCollection(name);
		}
		mongo.indexOps("rate_limits").createIndex(new Index().on("expiresAt", Sort.Direction.ASC).expire(Duration.ZERO).named("rate_limit_expiry"));
		mongo.indexOps("work_images").createIndex(new Index().on("moderation", Sort.Direction.ASC).on("createdAt", Sort.Direction.DESC).named("work_image_review"));
	}
}
