package ng.servicehub.backend.user;

import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface UserRepository extends MongoRepository<User, String> {

	/** Expects an already-normalised (trimmed, lower-case) email. */
	Optional<User> findByEmail(String email);
}
