package ng.servicehub.backend.migration;

import java.time.Clock;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

/**
 * Applies pending {@link Migration}s when the app starts.
 *
 * It runs after all beans are created but before the web server accepts
 * requests, so no request ever sees a database without its indexes. Applied
 * versions are recorded in the {@code schema_migrations} collection. If a
 * migration fails, startup fails: better than running against a database in
 * an unknown state.
 *
 * Limitation: if two servers start at exactly the same moment, both may run a
 * pending migration. That is harmless because migrations must be idempotent.
 */
@Component
public class MigrationRunner implements SmartInitializingSingleton {

	static final String COLLECTION = "schema_migrations";
	private static final Logger log = LoggerFactory.getLogger(MigrationRunner.class);

	private final MongoTemplate mongo;
	private final List<Migration> migrations;
	private final Clock clock;

	public MigrationRunner(MongoTemplate mongo, List<Migration> migrations, Clock clock) {
		this.mongo = mongo;
		this.migrations = migrations.stream().sorted(Comparator.comparingInt(Migration::version)).toList();
		this.clock = clock;
		checkVersionsAreUnique();
	}

	@Override
	public void afterSingletonsInstantiated() {
		Set<Integer> applied = new HashSet<>();
		mongo.getCollection(COLLECTION).find().forEach(doc -> applied.add(doc.getInteger("_id")));
		for (Migration migration : migrations) {
			if (applied.contains(migration.version())) {
				continue;
			}
			log.info("Applying migration V{}: {}", migration.version(), migration.description());
			migration.apply(mongo);
			mongo.getCollection(COLLECTION).insertOne(new Document("_id", migration.version())
					.append("description", migration.description())
					.append("appliedAt", clock.instant()));
		}
	}

	private void checkVersionsAreUnique() {
		Set<Integer> seen = new HashSet<>();
		for (Migration migration : migrations) {
			if (!seen.add(migration.version())) {
				throw new IllegalStateException("Two migrations share version " + migration.version());
			}
		}
	}
}
