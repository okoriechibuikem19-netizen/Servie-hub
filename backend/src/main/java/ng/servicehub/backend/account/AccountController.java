package ng.servicehub.backend.account;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import ng.servicehub.backend.account.AccountTokens.Purpose;
import ng.servicehub.backend.audit.AuditLog;
import ng.servicehub.backend.error.ApiError;
import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import ng.servicehub.backend.notification.EmailSender;
import ng.servicehub.backend.notification.EmailSender.EmailMessage;
import ng.servicehub.backend.security.AppUserDetails;
import ng.servicehub.backend.user.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Forgot / reset password and email verification.
 *
 * These emails are sent directly, not through the outbox: the outbox is
 * stored in the database, and the raw link token must never be stored. If
 * sending fails, the person simply asks again (rate-limited).
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AccountController {

	private static final Logger log = LoggerFactory.getLogger(AccountController.class);
	static final Duration RESET_VALID = Duration.ofMinutes(30);
	static final Duration VERIFY_VALID = Duration.ofHours(24);
	private static final String GENERIC = "If an account exists for that email, we have sent a link to reset the password. It works for 30 minutes.";

	private final MongoTemplate mongo;
	private final AccountTokens tokens;
	private final EmailSender email;
	private final PasswordEncoder passwords;
	private final AuditLog audit;
	private final Clock clock;
	private final String publicUrl;

	public AccountController(MongoTemplate mongo, AccountTokens tokens, EmailSender email, PasswordEncoder passwords, AuditLog audit, Clock clock,
			@Value("${app.public-url}") String publicUrl) {
		this.mongo = mongo;
		this.tokens = tokens;
		this.email = email;
		this.passwords = passwords;
		this.audit = audit;
		this.clock = clock;
		this.publicUrl = publicUrl.replaceAll("/+$", "");
	}

	public record ForgotPassword(@NotBlank @Size(max = 254) String email) {
	}

	public record ResetPassword(@NotBlank String token,
			@NotBlank(message = "Enter a password.") @Size(min = 8, max = 72, message = "Use 8 to 72 characters.")
			@Pattern(regexp = "^(?=.*\\p{L})(?=.*\\d).*$", message = "Include at least one letter and one number.") String password) {
	}

	public record TokenBody(@NotBlank String token) {
	}

	public record Message(String message) {
	}

	/** Always the same answer, so nobody can find out which emails have accounts. */
	@PostMapping("/password-reset")
	public ResponseEntity<Message> forgotPassword(@Valid @RequestBody ForgotPassword body) {
		User user = mongo.findOne(Query.query(Criteria.where("email").is(body.email().strip().toLowerCase())), User.class);
		if (user != null && user.isEnabled()) {
			String raw = tokens.issue(user.getId(), Purpose.PASSWORD_RESET, RESET_VALID);
			send(new EmailMessage(user.getEmail(), "Reset your Service Hub password",
					"Hello " + first(user) + ",\n\nSomeone (hopefully you) asked to reset your Service Hub password. Choose a new one here:\n"
							+ publicUrl + "/reset-password?token=" + raw + "\n\nThe link works once, for 30 minutes. If you didn't ask, ignore this email; "
							+ "your password stays the same.\n\nService Hub"));
			audit.record(user.getId(), "password.reset_requested", "user", user.getId(), Map.of());
		}
		return ResponseEntity.status(HttpStatus.ACCEPTED).body(new Message(GENERIC));
	}

	/** Sets the new password, marks the email verified (the link proved it), and signs out every session. */
	@PostMapping("/reset-password")
	public Message resetPassword(@Valid @RequestBody ResetPassword body, jakarta.servlet.http.HttpServletRequest http) {
		if (body.password().getBytes(StandardCharsets.UTF_8).length > 72) throw ApiException.field("password", "Use a shorter password (at most 72 bytes).");
		String accountId = tokens.consume(body.token(), Purpose.PASSWORD_RESET).orElseThrow(AccountController::badLink);
		User user = mongo.findById(accountId, User.class);
		if (user == null) throw badLink();
		Update update = new Update().set("passwordHash", passwords.encode(body.password())).set("credentialsChangedAt", clock.instant());
		if (user.getEmailVerifiedAt() == null) update.set("emailVerifiedAt", clock.instant());
		mongo.updateFirst(Query.query(Criteria.where("_id").is(accountId)), update, User.class);
		// Anyone who was logged in with the old password (maybe the reason for the reset) is signed out:
		// their sessions are deleted now, and any copy saved back by a request that was still running
		// (even this one, if this browser was logged in) is refused by StaleSessionFilter.
		if (http.getSession(false) != null) http.getSession(false).invalidate();
		long ended = mongo.remove(Query.query(Criteria.where("principal").is(user.getEmail())), "sessions").getDeletedCount();
		audit.record(accountId, "password.reset", "user", accountId, Map.of("sessionsEnded", String.valueOf(ended)));
		return new Message("Your password has been changed. Log in with the new one.");
	}

	@PostMapping("/verify-email")
	public Message verifyEmail(@Valid @RequestBody TokenBody body) {
		String accountId = tokens.consume(body.token(), Purpose.VERIFY_EMAIL).orElseThrow(AccountController::badLink);
		mongo.updateFirst(Query.query(Criteria.where("_id").is(accountId).and("emailVerifiedAt").is(null)), new Update().set("emailVerifiedAt", clock.instant()), User.class);
		audit.record(accountId, "email.verified", "user", accountId, Map.of());
		return new Message("Thanks, your email is verified.");
	}

	@PostMapping("/resend-verification")
	public ResponseEntity<Message> resend(@AuthenticationPrincipal AppUserDetails me) {
		User user = mongo.findById(me.id(), User.class);
		if (user.getEmailVerifiedAt() != null) throw new ApiException(ErrorCode.REQUEST_STATE_CONFLICT, "Your email is already verified.");
		sendVerification(user);
		return ResponseEntity.status(HttpStatus.ACCEPTED).body(new Message("We sent a new link to " + user.getEmail() + "."));
	}

	/** Called after registration too. Sending problems never fail the caller. */
	public void sendVerification(User user) {
		String raw = tokens.issue(user.getId(), Purpose.VERIFY_EMAIL, VERIFY_VALID);
		send(new EmailMessage(user.getEmail(), "Confirm your email for Service Hub",
				"Hello " + first(user) + ",\n\nPlease confirm this is your email address:\n" + publicUrl + "/verify-email?token=" + raw
						+ "\n\nThe link works for 24 hours. If you didn't create a Service Hub account, ignore this email.\n\nService Hub"));
	}

	private void send(EmailMessage message) {
		try {
			email.send(message);
		}
		catch (RuntimeException ex) {
			log.warn("Account email could not be sent ({}); the person can ask again", ex.getClass().getSimpleName());
		}
	}

	private static ApiException badLink() {
		return new ApiException(ErrorCode.VALIDATION_FAILED, "Check the highlighted fields.",
				List.of(new ApiError.FieldProblem("token", "This link is invalid, already used or expired. Ask for a new one.")), null);
	}

	private static String first(User user) {
		return user.getFullName() == null || user.getFullName().isBlank() ? "there" : user.getFullName().strip().split("\\s+")[0];
	}
}
