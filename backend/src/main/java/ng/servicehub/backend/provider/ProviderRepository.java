package ng.servicehub.backend.provider;

import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface ProviderRepository extends MongoRepository<ProviderProfile, String> {

	Optional<ProviderProfile> findByOwnerAccountId(String ownerAccountId);

	boolean existsByOwnerAccountId(String ownerAccountId);

	boolean existsByPublishedTrueAndWorkImageId(String imageId);
}
