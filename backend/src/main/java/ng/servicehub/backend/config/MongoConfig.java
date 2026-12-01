package ng.servicehub.backend.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.config.EnableMongoAuditing;

@Configuration
@EnableMongoAuditing
public class MongoConfig {

	/**
	 * Lets services use @Transactional for multi-document changes. This only
	 * works against a replica set, which is why docker-compose.yml starts
	 * MongoDB as one.
	 */
	@Bean
	MongoTransactionManager transactionManager(MongoDatabaseFactory factory) {
		return new MongoTransactionManager(factory);
	}

	/** One clock for the whole app, so tests can control time. */
	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}
}
