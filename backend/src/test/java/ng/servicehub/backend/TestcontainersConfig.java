package ng.servicehub.backend;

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

	@Bean
	@ServiceConnection
	MongoDBContainer mongoDbContainer() {
		// withReplicaSet(): Testcontainers 2 no longer does this by default, and
		// transactions need a replica set.
		return new MongoDBContainer("mongo:8").withReplicaSet();
	}
}
