package ng.servicehub.backend.migration;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.PartialIndexFilter;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.stereotype.Component;

/**
 * Indexes for requests and notifications:
 * - the idempotency key is unique per customer, so a retried "Send request"
 *   can never create a second request;
 * - a customer's history and an artisan's inbox, newest first;
 * - each notification is queued once (dedupKey), and the sender finds due ones fast.
 *
 * request_private_details uses the request id as its _id, so it needs no
 * extra index. Collections are created here because MongoDB transactions
 * work best when the collections already exist.
 */
@Component
class V006RequestIndexes implements Migration {

	@Override
	public int version() {
		return 6;
	}

	@Override
	public String description() {
		return "service_requests, request_private_details, outbox_events: collections and indexes";
	}

	@Override
	public void apply(MongoTemplate mongo) {
		for (String name : new String[] { "service_requests", "request_private_details", "outbox_events" }) {
			if (!mongo.collectionExists(name)) mongo.createCollection(name);
		}
		var requests = mongo.indexOps("service_requests");
		requests.createIndex(new Index().on("customerAccountId", Sort.Direction.ASC).on("idempotencyKey", Sort.Direction.ASC)
				.unique().named("request_idempotency_unique")
				.partial(PartialIndexFilter.of(Criteria.where("idempotencyKey").type(2)))); // 2 = BSON string
		requests.createIndex(new Index().on("customerAccountId", Sort.Direction.ASC).on("createdAt", Sort.Direction.DESC).named("request_customer_history"));
		requests.createIndex(new Index().on("providerId", Sort.Direction.ASC).on("createdAt", Sort.Direction.DESC).named("request_provider_inbox"));

		var outbox = mongo.indexOps("outbox_events");
		outbox.createIndex(new Index().on("dedupKey", Sort.Direction.ASC).unique().named("outbox_dedup_unique"));
		outbox.createIndex(new Index().on("status", Sort.Direction.ASC).on("nextAttemptAt", Sort.Direction.ASC).named("outbox_due"));
	}
}
