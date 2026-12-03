package ng.servicehub.backend.security;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import ng.servicehub.backend.audit.AuditLog;
import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Two-step login for staff (ADMIN). When app.security.admin-mfa-required is
 * on (always in production), every /api/v1/admin/** call needs, in THIS login
 * session, a 6-digit code from the staff member's authenticator app within the
 * last 12 hours. Without set-up: 403 MFA_SETUP_REQUIRED; not yet entered:
 * 403 MFA_REQUIRED. The /api/v1/admin/mfa endpoints themselves are exempt.
 *
 * The secret is stored encrypted (AES-GCM, key from MFA_ENCRYPTION_KEY), and a
 * code can be used once only.
 */
@RestController
@RequestMapping("/api/v1/admin/mfa")
@PreAuthorize("hasRole('ADMIN')")
public class AdminMfa {

	private static final Logger log = LoggerFactory.getLogger(AdminMfa.class);
	static final String SESSION_VERIFIED_AT = "adminMfaVerifiedAtMillis";
	static final Duration VALID_FOR = Duration.ofHours(12);
	/** Used only when no key is configured outside production; ProductionGuard requires a real one. */
	private static final String DEV_KEY = "c2VydmljZWh1Yi1kZXYtbWZhLWtleS0zMi1ieXRlcyE=";

	@Document("admin_mfa")
	public record Enrollment(@Id String accountId, String secretEncrypted, boolean enabled, long lastUsedStep, Instant createdAt, Instant enabledAt) {
	}

	public record Status(boolean required, boolean enabled, boolean verified) {
	}

	public record Setup(String secret, String otpauthUri) {
	}

	public record Code(String code) {
	}

	private final MongoTemplate mongo;
	private final AuditLog audit;
	private final Clock clock;
	private final boolean required;
	private final SecretKeySpec key;

	public AdminMfa(MongoTemplate mongo, AuditLog audit, Clock clock, @Value("${app.security.admin-mfa-required:true}") boolean required,
			@Value("${app.mfa.encryption-key:}") String encryptionKey) {
		this.mongo = mongo;
		this.audit = audit;
		this.clock = clock;
		this.required = required;
		String k = encryptionKey == null || encryptionKey.isBlank() ? DEV_KEY : encryptionKey;
		if (k.equals(DEV_KEY)) log.warn("MFA_ENCRYPTION_KEY is not set; using the development key. Never do this in production.");
		byte[] raw = Base64.getDecoder().decode(k);
		if (raw.length != 32) throw new IllegalStateException("MFA_ENCRYPTION_KEY must be 32 bytes, base64-encoded");
		this.key = new SecretKeySpec(raw, "AES");
	}

	// ----- endpoints ------------------------------------------------------------------

	@GetMapping
	public Status status(@AuthenticationPrincipal AppUserDetails admin, HttpServletRequest request) {
		Enrollment e = mongo.findById(admin.id(), Enrollment.class);
		return new Status(required, e != null && e.enabled(), verifiedInSession(request.getSession(false)));
	}

	/** Creates (or replaces, while not yet enabled) a secret to add to the authenticator app. */
	@PostMapping("/setup")
	public Setup setup(@AuthenticationPrincipal AppUserDetails admin) {
		Enrollment existing = mongo.findById(admin.id(), Enrollment.class);
		if (existing != null && existing.enabled()) throw new ApiException(ErrorCode.REQUEST_STATE_CONFLICT, "Two-step login is already set up.");
		String secret = Totp.newSecret();
		mongo.save(new Enrollment(admin.id(), encrypt(secret), false, 0, clock.instant(), null));
		return new Setup(secret, Totp.otpauthUri(secret, admin.getUsername()));
	}

	/** Confirms the app works by entering its first code; turns two-step login on. */
	@PostMapping("/enable")
	public Status enable(@AuthenticationPrincipal AppUserDetails admin, @RequestBody Code body, HttpServletRequest request) {
		Enrollment e = mongo.findById(admin.id(), Enrollment.class);
		if (e == null) throw new ApiException(ErrorCode.REQUEST_STATE_CONFLICT, "Start the set-up first.");
		if (e.enabled()) throw new ApiException(ErrorCode.REQUEST_STATE_CONFLICT, "Two-step login is already set up.");
		long step = check(e, body.code());
		mongo.updateFirst(Query.query(Criteria.where("_id").is(admin.id())), new Update().set("enabled", true).set("enabledAt", clock.instant())
				.set("lastUsedStep", step), Enrollment.class);
		markVerified(request);
		audit.record(admin.id(), "admin.mfa.enabled", "user", admin.id(), Map.of());
		return status(admin, request);
	}

	/** The 6-digit code for this login session. */
	@PostMapping("/verify")
	public Status verify(@AuthenticationPrincipal AppUserDetails admin, @RequestBody Code body, HttpServletRequest request) {
		Enrollment e = mongo.findById(admin.id(), Enrollment.class);
		if (e == null || !e.enabled()) throw new ApiException(ErrorCode.MFA_SETUP_REQUIRED, "Set up two-step login first.");
		long step = check(e, body.code());
		// Only move forward: a code (step) can never be accepted twice.
		mongo.updateFirst(Query.query(Criteria.where("_id").is(admin.id()).and("lastUsedStep").lt(step)), new Update().set("lastUsedStep", step), Enrollment.class);
		markVerified(request);
		audit.record(admin.id(), "admin.mfa.verified", "user", admin.id(), Map.of());
		return status(admin, request);
	}

	// ----- helpers ------------------------------------------------------------------------------

	private long check(Enrollment e, String code) {
		OptionalLong step = Totp.verify(decrypt(e.secretEncrypted()), code, clock.instant(), e.lastUsedStep());
		if (step.isEmpty()) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "Check the highlighted fields.",
					List.of(new ng.servicehub.backend.error.ApiError.FieldProblem("code", "That code is not right. Use the current code from your app.")), null);
		}
		return step.getAsLong();
	}

	private void markVerified(HttpServletRequest request) {
		request.getSession(true).setAttribute(SESSION_VERIFIED_AT, clock.millis());
	}

	private boolean verifiedInSession(HttpSession session) {
		return verifiedInSession(session, clock);
	}

	/**
	 * Static on purpose: AdminMfaInterceptor uses it without going through this
	 * class's security proxy (fields read through a proxy are always empty).
	 */
	static boolean verifiedInSession(HttpSession session, Clock clock) {
		Object at = session == null ? null : session.getAttribute(SESSION_VERIFIED_AT);
		return at instanceof Long millis && clock.millis() - millis < VALID_FOR.toMillis();
	}

	private String encrypt(String secret) {
		try {
			byte[] iv = new byte[12];
			new SecureRandom().nextBytes(iv);
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
			byte[] sealed = cipher.doFinal(secret.getBytes(StandardCharsets.UTF_8));
			return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + sealed.length).put(iv).put(sealed).array());
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private String decrypt(String stored) {
		try {
			byte[] all = Base64.getDecoder().decode(stored);
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, all, 0, 12));
			return new String(cipher.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException("Could not decrypt the two-step secret (was MFA_ENCRYPTION_KEY changed?)", ex);
		}
	}
}
