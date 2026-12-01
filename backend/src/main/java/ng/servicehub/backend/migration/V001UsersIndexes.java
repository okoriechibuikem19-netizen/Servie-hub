package ng.servicehub.backend.migration;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;

/** Unique email, so two accounts can never share one (even under concurrent sign-ups). */
@Component
class V001UsersIndexes implements Migration {

	@Override
	public int version() {
		return 1;
	}

	@Override
	public String description() {
		return "users: unique index on email";
	}

	@Override
	public void apply(MongoTemplate mongo) {
		mongo.indexOps("users").createIndex(new Index().on("email", Sort.Direction.ASC).unique().named("users_email_unique"));
	}
}
