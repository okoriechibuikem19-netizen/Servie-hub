package ng.servicehub.backend.notification;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

/**
 * Queues notifications. Call it inside the same transaction as the change it
 * describes; {@link OutboxDispatcher} delivers them afterwards.
 */
@Service
public class Notifications {

	private final MongoTemplate mongo;
	private final Clock clock;

	public Notifications(MongoTemplate mongo, Clock clock) {
		this.mongo = mongo;
		this.clock = clock;
	}

	/**
	 * @param dedupKey the same key is only ever queued once (e.g. "reply:{requestId}"),
	 *                 so a retried action cannot send two emails
	 * @param recipientAccountId who to tell; null (e.g. a demo artisan with no
	 *                 account) means there is nobody to notify
	 */
	public void enqueue(String type, String dedupKey, String recipientAccountId, Map<String, String> payload) {
		if (recipientAccountId == null) return;
		var now = clock.instant();
		// An upsert with $setOnInsert instead of insert + catching the duplicate:
		// inside a MongoDB transaction any write error aborts the whole
		// transaction, even if the Java code catches it.
		Update insertOnly = new Update()
				.setOnInsert("_id", UUID.randomUUID().toString())
				.setOnInsert("type", type)
				.setOnInsert("recipientAccountId", recipientAccountId)
				.setOnInsert("payload", Map.copyOf(payload))
				.setOnInsert("status", OutboxEvent.PENDING)
				.setOnInsert("attempts", 0)
				.setOnInsert("nextAttemptAt", now)
				.setOnInsert("createdAt", now);
		mongo.upsert(Query.query(Criteria.where("dedupKey").is(dedupKey)), insertOnly, OutboxEvent.class);
	}
}
