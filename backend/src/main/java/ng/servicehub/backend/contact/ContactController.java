package ng.servicehub.backend.contact;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import ng.servicehub.backend.audit.AuditLog;
import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import ng.servicehub.backend.notification.Notifications;
import ng.servicehub.backend.notification.OutboxEvent;
import ng.servicehub.backend.security.AppUserDetails;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * "Contact us". Anyone may write (logged in or not).
 *
 * Honest acknowledgement: the answer says the message was RECEIVED (saved in
 * contact_submissions), not that it was delivered. Delivery to the support
 * mailbox happens through the outbox; the submission's status becomes
 * "delivered" only when the email was really handed over.
 *
 * Spam protection: 5 messages per hour per IP address, and a hidden
 * "website" field that people never fill in (bots often do). Submissions are
 * deleted automatically after 365 days (TTL index, migration V009).
 */
@RestController
@RequestMapping("/api/v1")
public class ContactController {

	@Document("contact_submissions")
	public record ContactSubmission(@Id String id, String name, String email, String message, String requestId, String accountId, String status,
			Instant createdAt, Instant deliveredAt) {
	}

	public record ContactForm(@NotBlank(message = "Enter your name.") @Size(min = 2, max = 80) String name,
			@NotBlank(message = "Enter your email.") @Email(message = "Enter a valid email.") @Size(max = 120) String email,
			@NotBlank @Size(min = 10, max = 2000, message = "Write between 10 and 2,000 characters.") String message,
			@Size(max = 64) String requestId,
			/** Hidden in the form; people leave it empty. */ String website) {
	}

	public record Receipt(String id, boolean received, boolean delivered, String message) {
	}

	static final int MAX_PER_HOUR = 5;

	private final MongoTemplate mongo;
	private final Notifications notifications;
	private final AuditLog audit;
	private final TransactionTemplate tx;
	private final Clock clock;
	private final Map<String, Deque<Instant>> recentByIp = new ConcurrentHashMap<>();

	public ContactController(MongoTemplate mongo, Notifications notifications, AuditLog audit, MongoTransactionManager transactions, Clock clock) {
		this.mongo = mongo;
		this.notifications = notifications;
		this.audit = audit;
		this.tx = new TransactionTemplate(transactions);
		this.clock = clock;
	}

	@PostMapping("/contact")
	public ResponseEntity<Receipt> submit(@Valid @RequestBody ContactForm form, HttpServletRequest http, @AuthenticationPrincipal AppUserDetails user) {
		allow(http.getRemoteAddr());
		String id = UUID.randomUUID().toString();
		Receipt receipt = new Receipt(id, true, false, "Thanks, we received your message. Our team replies by email, usually within one working day.");
		if (form.website() != null && !form.website().isBlank()) {
			return ResponseEntity.status(HttpStatus.ACCEPTED).body(receipt); // a bot: looks accepted, nothing is stored or sent
		}
		Instant now = clock.instant();
		ContactSubmission submission = new ContactSubmission(id, form.name().strip(), form.email().strip().toLowerCase(), form.message().strip(),
				form.requestId() == null || form.requestId().isBlank() ? null : form.requestId().strip(), user == null ? null : user.id(), "received", now, null);
		tx.execute(status -> {
			mongo.insert(submission);
			notifications.enqueue(OutboxEvent.CONTACT_MESSAGE, "contact:" + id, OutboxEvent.SUPPORT_MAILBOX, Map.of("submissionId", id));
			audit.record(submission.accountId(), "contact.submitted", "contact_submission", id, Map.of());
			return null;
		});
		return ResponseEntity.status(HttpStatus.ACCEPTED).body(receipt);
	}

	/** Sliding window per IP, in memory (move to MongoDB/Redis when running more than one server). */
	private void allow(String ip) {
		Instant now = clock.instant();
		Deque<Instant> times = recentByIp.computeIfAbsent(ip, key -> new ArrayDeque<>());
		synchronized (times) {
			while (!times.isEmpty() && times.peekFirst().isBefore(now.minus(Duration.ofHours(1)))) times.pollFirst();
			if (times.size() >= MAX_PER_HOUR) {
				throw new ApiException(ErrorCode.TOO_MANY_ATTEMPTS, "You have sent several messages already. Please try again in an hour.",
						java.util.List.of(), Duration.ofHours(1));
			}
			times.addLast(now);
		}
	}

	/** For tests. */
	public void clearRateLimit() {
		recentByIp.clear();
	}
}
