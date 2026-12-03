package ng.servicehub.backend.notification;

import java.time.Instant;
import java.util.Map;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * One notification waiting to be sent (the "outbox" pattern).
 *
 * It is written in the same database transaction as the change it reports,
 * so a request can never exist without its notification, and a failed email
 * never undoes the request. {@link OutboxDispatcher} sends it later and
 * retries if the mail server is down.
 *
 * Privacy: only the recipient's account id and safe facts (request id,
 * category, area, reply) are stored. The email address is looked up at
 * send time, so this collection never holds contact details.
 */
@Document("outbox_events")
public record OutboxEvent(@Id String id, String dedupKey, String type, String recipientAccountId, Map<String, String> payload,
		String status, int attempts, Instant nextAttemptAt, Instant lockedUntil, Instant createdAt, Instant sentAt, String lastError) {

	public static final String PENDING = "PENDING";
	public static final String SENDING = "SENDING";
	public static final String SENT = "SENT";
	public static final String FAILED = "FAILED";

	/** Kinds of notification. */
	public static final String NEW_REQUEST = "NEW_REQUEST";
	public static final String PROVIDER_REPLY = "PROVIDER_REPLY";
	/** The customer paid the connection fee (to the artisan). */
	public static final String CONNECTED = "CONNECTED";
	/** A chat message is waiting (at most one per conversation per 15 minutes). */
	public static final String NEW_MESSAGE = "NEW_MESSAGE";
	/** To support staff: a customer asked for a review of a paid connection. */
	public static final String SUPPORT_CASE = "SUPPORT_CASE";
	/** To support staff: a Contact us message (the text is read from contact_submissions at send time). */
	public static final String CONTACT_MESSAGE = "CONTACT_MESSAGE";
	/** To the customer: the review ended without a refund. */
	public static final String SUPPORT_DECISION = "SUPPORT_DECISION";
	/** To the customer: the gateway confirmed the refund. */
	public static final String REFUNDED = "REFUNDED";

	/** recipientAccountId for the support team's mailbox (SUPPORT_EMAIL) instead of a user account. */
	public static final String SUPPORT_MAILBOX = "support-mailbox";
}
