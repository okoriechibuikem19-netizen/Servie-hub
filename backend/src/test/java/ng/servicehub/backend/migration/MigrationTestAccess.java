package ng.servicehub.backend.migration;

import java.util.List;

import org.springframework.data.mongodb.core.MongoTemplate;

/** Lets tests re-run one migration directly (migrations are package-private). */
public class MigrationTestAccess {

	private final MongoTemplate mongo;
	private final List<Migration> migrations = List.of(new V001UsersIndexes(), new V002RemoveTechnicianRole());

	public MigrationTestAccess(MongoTemplate mongo) {
		this.mongo = mongo;
	}

	public void apply(int version) {
		migrations.stream().filter(m -> m.version() == version).findFirst()
				.orElseThrow(() -> new IllegalArgumentException("No migration V" + version))
				.apply(mongo);
	}
}
