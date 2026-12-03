package ng.servicehub.backend;

import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.mongodb.MongoDBContainer;

/**
 * Starts a real MongoDB 8 in Docker for the tests. @ServiceConnection points
 * spring.mongodb.uri at it automatically. The container runs as a single-node
 * replica set, like docker-compose.yml, so transactions work in tests too.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfig {

	// Fallback when Docker is unavailable: set SPRING_MONGODB_URI to your own
	// replica set (e.g. mongodb://127.0.0.1:27019/servicehub-test?replicaSet=rs0)
	// and the container is skipped. See backend/README.md.
	@Bean
	@ServiceConnection
	@ConditionalOnExpression("'${SPRING_MONGODB_URI:}'.isEmpty()")
	MongoDBContainer mongoDbContainer() {
		// withReplicaSet(): Testcontainers 2 no longer does this by default, and
		// transactions need a replica set.
		return new MongoDBContainer("mongo:8").withReplicaSet();
	}
}
