package ng.servicehub.backend.notification;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import ng.servicehub.backend.notification.EmailSender.EmailMessage;
import ng.servicehub.backend.user.User;
import ng.servicehub.backend.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sends queued notifications every few seconds.
 *
 * Each event is "claimed" with findAndModify (PENDING → SENDING) so two
 * servers, or two runs, never send the same email. A claim that is never
 * finished (server crashed mid-send) expires after two minutes and is retried.
 * Failures retry with a growing delay; after 5 attempts the event is FAILED
 * and stays in the collection for someone to look at.
 */
@Component
public class OutboxDispatcher {

	private static final Logger log = LoggerFactory.getLogger(OutboxDispatcher.class);
	private static final int MAX_ATTEMPTS = 5;
	private static final Duration CLAIM_TIMEOUT = Duration.ofMinutes(2);

	private final MongoTemplate mongo;
	private final UserRepository users;
	private final EmailSender sender;
	private final Clock clock;
	private final String publicUrl;
	private final String supportEmail;

	public OutboxDispatcher(MongoTemplate mongo, UserRepository users, EmailSender sender, Clock clock,
			@Value("${app.public-url}") String publicUrl, @Value("${app.support.email}") String supportEmail) {
		this.supportEmail = supportEmail;
		this.mongo = mongo;
		this.users = users;
		this.sender = sender;
		this.clock = clock;
		this.publicUrl = publicUrl.replaceAll("/+$", "");
	}

	@Scheduled(fixedDelayString = "${app.notifications.poll-interval:5s}")
	public void scheduled() {
		dispatchDue();
	}

	/** Sends everything that is due. Returns how many emails were handed to the sender. */
	public int dispatchDue() {
		int sent = 0;
		for (int i = 0; i < 50; i++) {
			OutboxEvent event = claimNext();
			if (event == null) break;
			if (deliver(event)) sent++;
		}
		return sent;
	}

	private OutboxEvent claimNext() {
		Instant now = clock.instant();
		Query due = Query.query(new Criteria().orOperator(
				Criteria.where("status").is(OutboxEvent.PENDING).and("nextAttemptAt").lte(now),
				Criteria.where("status").is(OutboxEvent.SENDING).and("lockedUntil").lt(now)));
		Update claim = new Update().set("status", OutboxEvent.SENDING).set("lockedUntil", now.plus(CLAIM_TIMEOUT)).inc("attempts", 1);
		return mongo.findAndModify(due, claim, FindAndModifyOptions.options().returnNew(true), OutboxEvent.class);
	}

	private boolean deliver(OutboxEvent event) {
		// The support team's mailbox is not a user account.
		User recipient = OutboxEvent.SUPPORT_MAILBOX.equals(event.recipientAccountId())
				? new User(supportEmail, "Support team", null, java.util.Set.of())
				: users.findById(event.recipientAccountId()).orElse(null);
		if (recipient == null) {
			finish(event, OutboxEvent.FAILED, "recipient account no longer exists");
			return false;
		}
		try {
			sender.send(compose(event, recipient));
			finish(event, OutboxEvent.SENT, null);
			if (OutboxEvent.CONTACT_MESSAGE.equals(event.type())) {
				// Only now is a Contact us message really delivered.
				mongo.updateFirst(Query.query(Criteria.where("_id").is(event.payload().get("submissionId"))),
						new Update().set("status", "delivered").set("deliveredAt", clock.instant()), "contact_submissions");
			}
			return true;
		}
		catch (RuntimeException ex) {
			// Never log the address or message body here, only what went wrong.
			String reason = ex.getClass().getSimpleName() + ": " + String.valueOf(ex.getMessage());
			reason = reason.length() > 300 ? reason.substring(0, 300) : reason;
			boolean giveUp = event.attempts() >= MAX_ATTEMPTS;
			log.warn("Notification {} ({}) attempt {} failed{}: {}", event.id(), event.type(), event.attempts(), giveUp ? ", giving up" : "", reason);
			if (giveUp) {
				finish(event, OutboxEvent.FAILED, reason);
			}
			else {
				Duration wait = Duration.ofMinutes(1L << Math.min(event.attempts() - 1, 5)); // 1, 2, 4, 8 minutes…
				mongo.updateFirst(Query.query(Criteria.where("_id").is(event.id())), new Update().set("status", OutboxEvent.PENDING)
						.set("nextAttemptAt", clock.instant().plus(wait)).unset("lockedUntil").set("lastError", reason), OutboxEvent.class);
			}
			return false;
		}
	}

	private void finish(OutboxEvent event, String status, String error) {
		Update update = new Update().set("status", status).unset("lockedUntil");
		if (OutboxEvent.SENT.equals(status)) update.set("sentAt", clock.instant());
		if (error != null) update.set("lastError", error);
		mongo.updateFirst(Query.query(Criteria.where("_id").is(event.id())), update, OutboxEvent.class);
	}

	/** The email text. Only safe facts: no customer or artisan contact details. */
	EmailMessage compose(OutboxEvent event, User recipient) {
		Map<String, String> p = event.payload();
		String greeting = "Hello " + firstName(recipient.getFullName()) + ",\n\n";
		String footer = "\n\nService Hub\n(You get this email because you use Service Hub in Lagos.)";
		return switch (event.type()) {
			case OutboxEvent.NEW_REQUEST -> new EmailMessage(recipient.getEmail(),
					"New " + p.get("category") + " request in " + p.get("area"),
					greeting + "A customer has asked for \"" + p.get("service") + "\" in " + p.get("area") + ".\n"
							+ "Replying is free. Tell them if you are available:\n" + publicUrl + "/provider" + footer);
			case OutboxEvent.PROVIDER_REPLY -> {
				boolean available = "available".equals(p.get("response"));
				yield new EmailMessage(recipient.getEmail(),
						p.get("providerName") + (available ? " is available" : " can't take your request"),
						greeting + (available
								? p.get("providerName") + " is available for your " + p.get("category") + " request.\n"
										+ "Connect for the fee to get each other's numbers and chat:\n"
								: p.get("providerName") + " is not available for your " + p.get("category") + " request. You paid nothing.\n"
										+ "You can ask another artisan:\n")
								+ publicUrl + "/booking-confirmation/" + p.get("requestId") + footer);
			}
			case OutboxEvent.CONNECTED -> new EmailMessage(recipient.getEmail(),
					"A customer connected with you: " + p.get("category") + " in " + p.get("area"),
					greeting + "The customer paid the connection fee for their " + p.get("category") + " request in " + p.get("area") + ".\n"
							+ "Open your workspace to continue and agree the price and time:\n" + publicUrl + "/provider" + footer);
			case OutboxEvent.NEW_MESSAGE -> {
				boolean fromArtisan = "provider".equals(p.get("from"));
				yield new EmailMessage(recipient.getEmail(),
						"New message about your " + p.get("category") + " request",
						greeting + (fromArtisan ? p.get("providerName") : "Your customer") + " sent you a message on Service Hub.\n"
								+ "Read and reply here:\n" + publicUrl + (fromArtisan ? "/booking-confirmation/" + p.get("requestId") : "/provider") + footer);
			}
			case OutboxEvent.SUPPORT_CASE -> new EmailMessage(recipient.getEmail(), "Support review requested: request " + p.get("requestId"),
					"A customer says the artisan did not engage after the connection fee was paid.\n"
							+ "Hours since connected: " + p.get("hours") + ". Messages from the artisan: " + p.get("artisanMessages") + ".\n"
							+ "Review it here:\n" + publicUrl + "/admin/support");
			case OutboxEvent.CONTACT_MESSAGE -> contactEmail(recipient, p.get("submissionId"));
			case OutboxEvent.SUPPORT_DECISION -> new EmailMessage(recipient.getEmail(), "Your support review is complete",
					greeting + "We looked into your request and did not issue a refund this time."
							+ (p.get("note") == null || p.get("note").isBlank() ? "" : "\nOur note: " + p.get("note"))
							+ "\nYour chat with the artisan is still open:\n" + publicUrl + "/booking-confirmation/" + p.get("requestId") + footer);
			case OutboxEvent.REFUNDED -> new EmailMessage(recipient.getEmail(), "Your connection fee was refunded",
					greeting + "We refunded your connection fee of ₦" + String.format("%,d", Long.parseLong(p.get("amountKobo")) / 100) + ".\n"
							+ "Depending on your bank it can take a few working days to show.\n" + publicUrl + "/booking-confirmation/" + p.get("requestId") + footer);
			default -> throw new IllegalStateException("Unknown notification type " + event.type());
		};
	}

	/** The Contact us text is read from its own record now, so the outbox never holds it. */
	private EmailMessage contactEmail(User supportTeam, String submissionId) {
		var s = mongo.findById(submissionId, org.bson.Document.class, "contact_submissions");
		if (s == null) throw new IllegalStateException("Contact submission " + submissionId + " no longer exists");
		return new EmailMessage(supportTeam.getEmail(), "Contact form: " + s.getString("name"),
				"From: " + s.getString("name") + " <" + s.getString("email") + ">\n"
						+ (s.getString("requestId") == null ? "" : "Request: " + s.getString("requestId") + "\n")
						+ "\n" + s.getString("message"));
	}

	private static String firstName(String fullName) {
		if (fullName == null || fullName.isBlank()) return "there";
		return fullName.trim().split("\\s+")[0];
	}
}
