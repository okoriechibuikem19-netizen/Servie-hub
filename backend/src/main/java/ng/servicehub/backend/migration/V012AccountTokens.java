package ng.servicehub.backend.migration;

import java.time.Duration;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;

/**
 * Password-reset and email-verification tokens: removed automatically once
 * expired (TTL), and found by account to replace older unused ones.
 * Sessions by account (principal), so a password reset can sign out all of them.
 */
@Component
class V012AccountTokens implements Migration {

	@Override
	public int version() {
		return 12;
	}

	@Override
	public String description() {
		return "account_tokens TTL and lookup; sessions by principal";
	}

	@Override
	public void apply(MongoTemplate mongo) {
		if (!mongo.collectionExists("account_tokens")) mongo.createCollection("account_tokens");
		mongo.indexOps("account_tokens").createIndex(new Index().on("expiresAt", Sort.Direction.ASC).expire(Duration.ZERO).named("account_token_expiry"));
		mongo.indexOps("account_tokens").createIndex(new Index().on("accountId", Sort.Direction.ASC).on("purpose", Sort.Direction.ASC).named("account_token_owner"));
		if (!mongo.collectionExists("sessions")) mongo.createCollection("sessions");
		mongo.indexOps("sessions").createIndex(new Index().on("principal", Sort.Direction.ASC).named("session_principal"));
	}
}
