package ng.servicehub.backend.migration;

import java.time.Duration;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;

/**
 * Support, refunds, contact form, audit, and retention:
 * - one support case per request (unique requestId);
 * - refunds use the order id as _id (one refund per order, kept unique by MongoDB);
 * - audit events by resource and time;
 * - retention with TTL indexes (MongoDB deletes old documents itself):
 *   contact_submissions after 365 days, payment_webhook_events after 90 days.
 *   Requests, messages, payments, refunds and audit events are kept (needed
 *   for disputes and accounts); see "Retention" in the backend README.
 */
@Component
class V009SupportAndRetention implements Migration {

	@Override
	public int version() {
		return 9;
	}

	@Override
	public String description() {
		return "support_cases, refunds, contact_submissions, audit_events; TTL retention";
	}

	@Override
	public void apply(MongoTemplate mongo) {
		for (String name : new String[] { "support_cases", "refunds", "contact_submissions", "audit_events" }) {
			if (!mongo.collectionExists(name)) mongo.createCollection(name);
		}
		mongo.indexOps("support_cases").createIndex(new Index().on("requestId", Sort.Direction.ASC).unique().named("support_case_request_unique"));
		mongo.indexOps("support_cases").createIndex(new Index().on("status", Sort.Direction.ASC).on("createdAt", Sort.Direction.DESC).named("support_case_queue"));
		mongo.indexOps("audit_events").createIndex(new Index().on("resourceType", Sort.Direction.ASC).on("resourceId", Sort.Direction.ASC)
				.on("at", Sort.Direction.DESC).named("audit_resource"));
		mongo.indexOps("contact_submissions").createIndex(new Index().on("createdAt", Sort.Direction.ASC).expire(Duration.ofDays(365)).named("contact_retention"));
		mongo.indexOps("payment_webhook_events").createIndex(new Index().on("receivedAt", Sort.Direction.ASC).expire(Duration.ofDays(90)).named("webhook_retention"));
	}
}
