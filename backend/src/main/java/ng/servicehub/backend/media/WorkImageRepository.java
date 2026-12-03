package ng.servicehub.backend.media;

import java.util.Collection;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface WorkImageRepository extends MongoRepository<WorkImage, String> {

	long countByOwnerAccountId(String ownerAccountId);

	long countByIdInAndOwnerAccountId(Collection<String> ids, String ownerAccountId);
}
