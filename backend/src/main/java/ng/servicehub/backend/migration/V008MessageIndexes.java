package ng.servicehub.backend.migration;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;

/**
 * Chat messages:
 * - a conversation in time order (requestId, createdAt);
 * - the per-sender "too many messages" check (senderAccountId, createdAt);
 * - a resent message is stored once (unique requestId + sender + clientMessageId).
 */
@Component
class V008MessageIndexes implements Migration {

	@Override
	public int version() {
		return 8;
	}

	@Override
	public String description() {
		return "request_messages: collection and indexes";
	}

	@Override
	public void apply(MongoTemplate mongo) {
		if (!mongo.collectionExists("request_messages")) mongo.createCollection("request_messages");
		var messages = mongo.indexOps("request_messages");
		messages.createIndex(new Index().on("requestId", Sort.Direction.ASC).on("createdAt", Sort.Direction.ASC).named("message_conversation"));
		messages.createIndex(new Index().on("senderAccountId", Sort.Direction.ASC).on("createdAt", Sort.Direction.DESC).named("message_sender_recent"));
		messages.createIndex(new Index().on("requestId", Sort.Direction.ASC).on("senderAccountId", Sort.Direction.ASC).on("clientMessageId", Sort.Direction.ASC)
				.unique().named("message_client_id_unique"));
	}
}
