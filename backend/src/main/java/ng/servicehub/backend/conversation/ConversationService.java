package ng.servicehub.backend.conversation;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import ng.servicehub.backend.audit.AuditLog;
import ng.servicehub.backend.conversation.ConnectionAccess.Participant;
import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import ng.servicehub.backend.notification.Notifications;
import ng.servicehub.backend.notification.OutboxEvent;
import ng.servicehub.backend.provider.ProviderProfile;
import ng.servicehub.backend.request.RequestPrivateDetails;
import ng.servicehub.backend.request.ServiceRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

/**
 * Stage 5: what the paid pair can do. Every method starts with
 * {@link ConnectionAccess#require}, so nothing here works before payment
 * or for anyone else.
 */
@Service
public class ConversationService {

	static final int MAX_LENGTH = 2000;
	static final int MAX_PER_MINUTE = 20;
	private static final int HISTORY_LIMIT = 500;
	/** At most one "new message" email per conversation and recipient in this time. */
	static final Duration EMAIL_QUIET_PERIOD = Duration.ofMinutes(15);

	/** Job steps after the connection, in order. Only the artisan moves them forward. */
	static final Map<String, String> NEXT_JOB_STATUS = Map.of(
			ServiceRequest.JOB_NOT_AGREED, "accepted",
			"accepted", "in_progress",
			"in_progress", "completed");

	private final MongoTemplate mongo;
	private final ConnectionAccess access;
	private final Notifications notifications;
	private final AuditLog audit;
	private final Clock clock;

	public ConversationService(MongoTemplate mongo, ConnectionAccess access, Notifications notifications, AuditLog audit, Clock clock) {
		this.mongo = mongo;
		this.access = access;
		this.notifications = notifications;
		this.audit = audit;
		this.clock = clock;
	}

	/** The other person's details. address is only given to the artisan (where the job is). */
	public record Contact(String name, String phone, String email, String address) {
	}

	/** role: who sent it ("customer" or "provider"); mine: whether the caller sent it. */
	public record MessageView(String id, String role, String body, boolean mine, Instant createdAt) {
	}

	public Contact contact(String requestId, String accountId) {
		Participant p = access.require(requestId, accountId);
		// Who looked at whose contact details (ids only).
		audit.record(accountId, "contact.viewed", "request", requestId, Map.of("as", p.roleName()));
		if (p.isProvider()) {
			// The only place an artisan's call reads the customer's private details, after payment.
			RequestPrivateDetails customer = mongo.findById(requestId, RequestPrivateDetails.class);
			if (customer == null) throw new ApiException(ErrorCode.NOT_FOUND, "Contact details not found.");
			return new Contact(customer.customerName(), customer.phone(), customer.email(), customer.address());
		}
		ProviderProfile artisan = mongo.findById(p.request().providerId(), ProviderProfile.class);
		if (artisan == null) throw new ApiException(ErrorCode.NOT_FOUND, "Contact details not found.");
		return new Contact(artisan.getDisplayName(), artisan.getContactPhone(), null, null);
	}

	public List<MessageView> messages(String requestId, String accountId) {
		access.require(requestId, accountId);
		return history(requestId, accountId);
	}

	/**
	 * Saves a message and returns the whole conversation. If the same
	 * clientMessageId is sent again (a retry), the message is stored once.
	 */
	public List<MessageView> send(String requestId, String accountId, String text, String clientMessageId) {
		Participant p = access.require(requestId, accountId);
		String body = text == null ? "" : text.strip();
		if (body.isEmpty() || body.length() > MAX_LENGTH) {
			throw ApiException.field("body", "Write a message between 1 and 2,000 characters.");
		}
		if (clientMessageId != null && !clientMessageId.matches("[A-Za-z0-9_-]{8,64}")) {
			throw ApiException.field("clientMessageId", "Use 8–64 letters, digits, - or _.");
		}
		Instant now = clock.instant();
		long recent = mongo.count(Query.query(Criteria.where("senderAccountId").is(accountId).and("createdAt").gte(now.minus(Duration.ofMinutes(1)))),
				RequestMessage.class);
		if (recent >= MAX_PER_MINUTE) {
			throw new ApiException(ErrorCode.TOO_MANY_ATTEMPTS, "You are sending messages too quickly. Wait a minute and try again.", List.of(),
					Duration.ofMinutes(1));
		}
		String key = clientMessageId == null ? UUID.randomUUID().toString() : clientMessageId;
		// Upsert keyed on (request, sender, clientMessageId): a resend finds the first copy.
		var saved = mongo.upsert(Query.query(Criteria.where("requestId").is(requestId).and("senderAccountId").is(accountId).and("clientMessageId").is(key)),
				new Update().setOnInsert("_id", UUID.randomUUID().toString()).setOnInsert("senderRole", p.roleName())
						.setOnInsert("body", body).setOnInsert("createdAt", now),
				RequestMessage.class);
		if (saved.getUpsertedId() != null) notifyOtherSide(p, now); // a resend is not a new message
		return history(requestId, accountId);
	}

	/**
	 * Either person in the paid pair moves the job forward one step:
	 * not_agreed → accepted ("Mark agreed") → in_progress → completed. Nobody else can.
	 */
	public ServiceRequest advanceJob(String requestId, String accountId, String status) {
		access.require(requestId, accountId);
		if (!NEXT_JOB_STATUS.containsValue(status)) throw ApiException.field("status", "Choose accepted, in_progress or completed.");
		String from = NEXT_JOB_STATUS.entrySet().stream().filter(e -> e.getValue().equals(status)).map(Map.Entry::getKey).findFirst().orElseThrow();
		ServiceRequest updated = mongo.findAndModify(
				Query.query(Criteria.where("_id").is(requestId).and("jobStatus").is(from).and("status").in(ServiceRequest.CONNECTED, "refund_required")),
				new Update().set("jobStatus", status).set("updatedAt", clock.instant()),
				FindAndModifyOptions.options().returnNew(true), ServiceRequest.class);
		if (updated != null) return updated;
		ServiceRequest current = mongo.findById(requestId, ServiceRequest.class);
		if (current != null && status.equals(current.jobStatus())) return current; // repeated click
		throw new ApiException(ErrorCode.REQUEST_STATE_CONFLICT, "The job can't move to \"" + status + "\" from \"" + (current == null ? "?" : current.jobStatus()) + "\".");
	}

	/**
	 * Emails the other person that a message is waiting, at most once per
	 * conversation per 15 minutes, so a busy chat does not flood their inbox.
	 * The message text is not put in the email.
	 */
	private void notifyOtherSide(Participant p, Instant now) {
		String recipient = p.isProvider() ? p.connection().customerAccountId() : p.connection().providerOwnerAccountId();
		String requestId = p.request().id();
		boolean recentlyTold = mongo.exists(Query.query(Criteria.where("type").is(OutboxEvent.NEW_MESSAGE).and("recipientAccountId").is(recipient)
				.and("payload.requestId").is(requestId).and("createdAt").gte(now.minus(EMAIL_QUIET_PERIOD))), OutboxEvent.class);
		if (recentlyTold) return;
		// The 15-minute slot in the key also stops two messages sent at the same moment from queuing two emails.
		long slot = now.getEpochSecond() / EMAIL_QUIET_PERIOD.toSeconds();
		notifications.enqueue(OutboxEvent.NEW_MESSAGE, "message:" + requestId + ":" + recipient + ":" + slot, recipient, Map.of("requestId", requestId,
				"category", p.request().category(), "from", p.isProvider() ? "provider" : "customer", "providerName", p.request().providerName()));
	}

	private List<MessageView> history(String requestId, String accountId) {
		return mongo.find(Query.query(Criteria.where("requestId").is(requestId)).with(Sort.by("createdAt", "_id")).limit(HISTORY_LIMIT), RequestMessage.class)
				.stream().map(m -> new MessageView(m.id(), m.senderRole(), m.body(), m.senderAccountId().equals(accountId), m.createdAt())).toList();
	}
}
