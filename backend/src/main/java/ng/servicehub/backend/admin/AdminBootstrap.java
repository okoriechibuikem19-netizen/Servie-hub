package ng.servicehub.backend.admin;

import java.util.Map;

import ng.servicehub.backend.audit.AuditLog;
import ng.servicehub.backend.user.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/**
 * Creates the FIRST admin safely, once.
 *
 * How: register a normal account in the app (with your own strong password),
 * then start the server once with ADMIN_BOOTSTRAP_EMAIL set to that email.
 * Then remove the variable and restart.
 *
 * Why it is safe:
 * <ul>
 *   <li>It never creates an account or a password: it only promotes an account
 *       that already exists, whose password only its owner knows.</li>
 *   <li>It does nothing if ANY admin already exists, so leaving the variable
 *       set by mistake can't be used to add more admins later.</li>
 *   <li>Only someone who controls the server's environment can set it, and the
 *       promotion is written to audit_events.</li>
 * </ul>
 * Further admins: promote them directly in the database (see README).
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

	private final MongoTemplate mongo;
	private final AuditLog audit;
	private final String email;

	public AdminBootstrap(MongoTemplate mongo, AuditLog audit, @Value("${app.admin.bootstrap-email:}") String email) {
		this.mongo = mongo;
		this.audit = audit;
		this.email = email == null ? "" : email.strip().toLowerCase();
	}

	/** What happened, for logs and tests. */
	public enum Result { NOT_REQUESTED, ADMIN_ALREADY_EXISTS, NO_SUCH_ACCOUNT, PROMOTED }

	@Override
	public void run(ApplicationArguments args) {
		run();
	}

	public Result run() {
		if (email.isEmpty()) return Result.NOT_REQUESTED;
		if (mongo.exists(Query.query(Criteria.where("roles").is("ADMIN")), User.class)) {
			log.warn("ADMIN_BOOTSTRAP_EMAIL ignored: an admin already exists. Remove the variable.");
			return Result.ADMIN_ALREADY_EXISTS;
		}
		User user = mongo.findOne(Query.query(Criteria.where("email").is(email)), User.class);
		if (user == null) {
			log.warn("ADMIN_BOOTSTRAP_EMAIL: no account with that email. Register it in the app first, then restart.");
			return Result.NO_SUCH_ACCOUNT;
		}
		mongo.updateFirst(Query.query(Criteria.where("_id").is(user.getId())), new Update().addToSet("roles", "ADMIN"), User.class);
		audit.record(null, "admin.bootstrap", "user", user.getId(), Map.of("via", "ADMIN_BOOTSTRAP_EMAIL"));
		log.warn("First admin created for account {}. Remove ADMIN_BOOTSTRAP_EMAIL and restart. The account must log in again.", user.getId());
		return Result.PROMOTED;
	}
}
