package ng.servicehub.backend.request;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * The customer's private contact details for one request, kept apart from
 * {@link ServiceRequest} on purpose.
 *
 * Rule: only code acting for the request's own customer reads this
 * collection (their own history). Anything an artisan can call never loads
 * it, so it cannot leak into an artisan response by mistake. After the
 * connection fee is paid (stage 4/5), a separate contact endpoint will read
 * it for the paid pair only.
 */
@Document("request_private_details")
public record RequestPrivateDetails(@Id String requestId, String customerAccountId, String customerName, String phone, String email,
		String address, Instant createdAt) {
}
