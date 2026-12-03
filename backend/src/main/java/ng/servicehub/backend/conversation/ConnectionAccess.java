package ng.servicehub.backend.conversation;

import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import ng.servicehub.backend.payment.PaymentRecords.RequestConnection;
import ng.servicehub.backend.request.ServiceRequest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

/**
 * The single gate in front of contacts, chat and job status. It runs on every
 * call (not just when a page opens):
 * <ol>
 *   <li>You must be this request's customer or its artisan, otherwise 404
 *       (we don't confirm that the request exists).</li>
 *   <li>A paid connection must exist for the request (request_connections,
 *       created only inside the payment transaction of stage 4) with
 *       communication enabled, otherwise 403 COMMUNICATION_LOCKED.</li>
 * </ol>
 */
@Component
public class ConnectionAccess {

	public enum Role { CUSTOMER, PROVIDER }

	public record Participant(ServiceRequest request, RequestConnection connection, Role role, String accountId) {
		public boolean isProvider() {
			return role == Role.PROVIDER;
		}

		/** "customer" or "provider", the words the frontend uses. */
		public String roleName() {
			return isProvider() ? "provider" : "customer";
		}
	}

	private final MongoTemplate mongo;

	public ConnectionAccess(MongoTemplate mongo) {
		this.mongo = mongo;
	}

	public Participant require(String requestId, String accountId) {
		ServiceRequest request = mongo.findById(requestId, ServiceRequest.class);
		Role role = request == null ? null
				: accountId.equals(request.customerAccountId()) ? Role.CUSTOMER
				: accountId.equals(request.providerOwnerAccountId()) ? Role.PROVIDER
				: null;
		if (role == null) throw new ApiException(ErrorCode.NOT_FOUND, "Request not found.");

		RequestConnection connection = mongo.findById(requestId, RequestConnection.class);
		boolean sameParties = connection != null && connection.customerAccountId().equals(request.customerAccountId())
				&& accountId.equals(role == Role.CUSTOMER ? connection.customerAccountId() : connection.providerOwnerAccountId());
		if (!sameParties || !connection.communicationEnabled()) {
			throw new ApiException(ErrorCode.COMMUNICATION_LOCKED, "Phone numbers and chat open after the connection fee is paid.");
		}
		return new Participant(request, connection, role, accountId);
	}
}
