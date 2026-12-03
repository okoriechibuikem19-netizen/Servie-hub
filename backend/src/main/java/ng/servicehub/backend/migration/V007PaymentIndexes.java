package ng.servicehub.backend.migration;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;

/**
 * Payments:
 * - one payment order per request (unique requestId);
 * - every checkout reference is unique across all orders ("references" is an
 *   array, so this is a unique multikey index);
 * - payment_transactions, payment_webhook_events and request_connections use
 *   their natural key as _id (provider:transactionId, event id, request id),
 *   which MongoDB already keeps unique.
 */
@Component
class V007PaymentIndexes implements Migration {

	@Override
	public int version() {
		return 7;
	}

	@Override
	public String description() {
		return "payment_orders, payment_transactions, payment_webhook_events, request_connections, simulated_charges";
	}

	@Override
	public void apply(MongoTemplate mongo) {
		for (String name : new String[] { "payment_orders", "payment_transactions", "payment_webhook_events", "request_connections", "simulated_charges" }) {
			if (!mongo.collectionExists(name)) mongo.createCollection(name);
		}
		var orders = mongo.indexOps("payment_orders");
		orders.createIndex(new Index().on("requestId", Sort.Direction.ASC).unique().named("payment_order_request_unique"));
		orders.createIndex(new Index().on("references", Sort.Direction.ASC).unique().named("payment_order_reference_unique"));
		orders.createIndex(new Index().on("customerAccountId", Sort.Direction.ASC).on("createdAt", Sort.Direction.DESC).named("payment_order_customer"));
	}
}
