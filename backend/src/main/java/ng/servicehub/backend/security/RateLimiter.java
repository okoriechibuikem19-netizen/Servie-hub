package ng.servicehub.backend.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

/**
 * Counts actions per key (an IP address or an account) in fixed time windows,
 * stored in MongoDB so every server shares the same counts. Old windows are
 * deleted by a TTL index on expiresAt (migration V010).
 *
 * One increment per call, done atomically by MongoDB ($inc with upsert), so
 * two servers can't both let the 6th request through.
 */
@Service
public class RateLimiter {

	@Document("rate_limits")
	public record Bucket(@Id String id, long count, Instant expiresAt) {
	}

	/** allowed = false means refuse; retryAfter = time until the window resets. */
	public record Decision(boolean allowed, Duration retryAfter) {
	}

	private final MongoTemplate mongo;
	private final Clock clock;

	public RateLimiter(MongoTemplate mongo, Clock clock) {
		this.mongo = mongo;
		this.clock = clock;
	}

	public Decision hit(String key, int limit, Duration window) {
		Instant now = clock.instant();
		long seconds = window.toSeconds();
		long slot = now.getEpochSecond() / seconds;
		Instant windowEnd = Instant.ofEpochSecond((slot + 1) * seconds);
		Query query = Query.query(Criteria.where("_id").is(key + ":" + slot));
		Update update = new Update().inc("count", 1).setOnInsert("expiresAt", windowEnd.plus(window));
		Bucket bucket;
		try {
			bucket = mongo.findAndModify(query, update, FindAndModifyOptions.options().upsert(true).returnNew(true), Bucket.class);
		}
		catch (DuplicateKeyException firstInWindowRace) {
			// Two servers created the same window at once; the second attempt just increments.
			bucket = mongo.findAndModify(query, update, FindAndModifyOptions.options().upsert(true).returnNew(true), Bucket.class);
		}
		return new Decision(bucket.count() <= limit, Duration.between(now, windowEnd));
	}
}
