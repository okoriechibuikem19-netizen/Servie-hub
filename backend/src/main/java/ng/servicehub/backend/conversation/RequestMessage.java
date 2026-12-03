package ng.servicehub.backend.conversation;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * One chat message, stored as plain text (React shows it as text, never as
 * HTML). clientMessageId lets a browser resend after a network error without
 * creating a duplicate (unique per request + sender, migration V008).
 */
@Document("request_messages")
public record RequestMessage(@Id String id, String requestId, String senderAccountId, String senderRole, String body, String clientMessageId,
		Instant createdAt) {
}
