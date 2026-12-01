package ng.servicehub.backend.migration;

import org.springframework.data.mongodb.core.MongoTemplate;

/**
 * One numbered change to the database (indexes, renamed fields, backfills).
 *
 * Rules:
 * <ol>
 *   <li>Never edit or renumber a migration that has shipped; add a new one.</li>
 *   <li>Make {@link #apply} safe to run twice (e.g. createIndex is). If a server
 *       crashes halfway, the migration runs again on the next start.</li>
 * </ol>
 */
public interface Migration {

	/** 1, 2, 3… Applied in this order, each exactly once per database. */
	int version();

	String description();

	void apply(MongoTemplate mongo);
}
