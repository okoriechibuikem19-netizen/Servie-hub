package ng.servicehub.backend.audit;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.stereotype.Service;

/**
 * Who did what, and when: support decisions, refunds, contact-detail access.
 *
 * Only ids and short facts go in, never message text, phone numbers,
 * emails or payment secrets. Kept without expiry (see backend README,
 * "Retention").
 */
@Service
public class AuditLog {

	@Document("audit_events")
	public record AuditEvent(@Id String id, String actorAccountId, String action, String resourceType, String resourceId,
			Map<String, String> details, Instant at) {
	}

	private final MongoTemplate mongo;
	private final Clock clock;

	public AuditLog(MongoTemplate mongo, Clock clock) {
		this.mongo = mongo;
		this.clock = clock;
	}

	/** actorAccountId is null for the system (e.g. a gateway confirmation). */
	public void record(String actorAccountId, String action, String resourceType, String resourceId, Map<String, String> details) {
		mongo.insert(new AuditEvent(UUID.randomUUID().toString(), actorAccountId, action, resourceType, resourceId,
				details == null ? Map.of() : Map.copyOf(details), clock.instant()));
	}
}
