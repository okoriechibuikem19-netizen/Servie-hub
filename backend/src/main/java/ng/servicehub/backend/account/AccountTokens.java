package ng.servicehub.backend.account;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

/**
 * Single-use, expiring tokens for links sent by email (password reset, email
 * verification).
 *
 * - The link holds 32 random bytes; the database keeps only their SHA-256
 *   hash, so a copy of the database can't be used to reset passwords.
 * - Using a token is one atomic update ("not used yet and not expired" →
 *   used), so a link works exactly once, even if clicked twice at once.
 * - Asking for a new link deletes the older unused ones of the same kind.
 * - Expired tokens are removed by a TTL index (migration V012).
 */
@Service
public class AccountTokens {

	public enum Purpose { PASSWORD_RESET, VERIFY_EMAIL }

	@Document("account_tokens")
	public record AccountToken(@Id String hash, String accountId, Purpose purpose, Instant createdAt, Instant expiresAt, Instant usedAt) {
	}

	private static final SecureRandom RANDOM = new SecureRandom();

	private final MongoTemplate mongo;
	private final Clock clock;

	public AccountTokens(MongoTemplate mongo, Clock clock) {
		this.mongo = mongo;
		this.clock = clock;
	}

	/** Creates a token and returns the raw value for the email link (it is never stored). */
	public String issue(String accountId, Purpose purpose, Duration validFor) {
		mongo.remove(Query.query(Criteria.where("accountId").is(accountId).and("purpose").is(purpose).and("usedAt").is(null)), AccountToken.class);
		byte[] bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		Instant now = clock.instant();
		mongo.insert(new AccountToken(hash(raw), accountId, purpose, now, now.plus(validFor), null));
		return raw;
	}

	/** Uses the token once. Empty if it is unknown, of another kind, already used or expired. */
	public Optional<String> consume(String raw, Purpose purpose) {
		if (raw == null || !raw.matches("[A-Za-z0-9_-]{20,100}")) return Optional.empty();
		Instant now = clock.instant();
		AccountToken used = mongo.findAndModify(
				Query.query(Criteria.where("_id").is(hash(raw)).and("purpose").is(purpose).and("usedAt").is(null).and("expiresAt").gt(now)),
				new Update().set("usedAt", now), FindAndModifyOptions.options().returnNew(true), AccountToken.class);
		return Optional.ofNullable(used).map(AccountToken::accountId);
	}

	static String hash(String raw) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}
}
