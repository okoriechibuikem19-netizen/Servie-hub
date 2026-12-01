package ng.servicehub.backend.migration;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/**
 * The TECHNICIAN role was removed (being an artisan now comes from owning a
 * provider profile). Strip it from any stored account so loading those users
 * cannot fail, and make sure every account still has CUSTOMER.
 * Safe to run twice: both updates only touch documents that still need them.
 */
@Component
class V002RemoveTechnicianRole implements Migration {

	@Override
	public int version() {
		return 2;
	}

	@Override
	public String description() {
		return "users: remove the retired TECHNICIAN role";
	}

	@Override
	public void apply(MongoTemplate mongo) {
		mongo.updateMulti(new Query(Criteria.where("roles").is("TECHNICIAN")), new Update().pull("roles", "TECHNICIAN"), "users");
		mongo.updateMulti(new Query(Criteria.where("roles").ne("CUSTOMER")), new Update().addToSet("roles", "CUSTOMER"), "users");
	}
}
