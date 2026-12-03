package ng.servicehub.backend.request;

import java.time.Instant;
import java.util.Map;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import ng.servicehub.backend.provider.ProviderDtos.PublicProfile;

/** Request bodies and the two response shapes (customer and artisan). */
public final class RequestDtos {

	private RequestDtos() {
	}

	/**
	 * POST /requests. customerAccountId is never accepted from the client: it
	 * comes from the session. The job summary is built by the server.
	 */
	public record CreateRequest(
			@NotBlank @Size(max = 64) String providerId,
			@Size(max = 64) String serviceId,
			@NotBlank @Size(max = 120) String service,
			@NotBlank @Size(max = 60) String serviceCategory,
			Map<String, String> answers,
			@Size(max = 40) String state,
			@NotBlank(message = "Enter your town or neighbourhood.") @Size(min = 2, max = 60) String area,
			@NotBlank(message = "Add an address or nearby landmark.") @Size(min = 3, max = 200) String address,
			@Pattern(regexp = "^$|^\\d{4}-\\d{2}-\\d{2}$", message = "Choose a valid date.") String date,
			@Pattern(regexp = "^$|^\\d{2}:\\d{2}$", message = "Choose a valid time.") String time,
			@Positive(message = "Enter a positive budget.") @Max(10_000_000_000L) Long budgetKobo,
			@NotBlank(message = "Enter your name.") @Size(min = 2, max = 80) String customerName,
			@NotBlank @Pattern(regexp = "^\\+?[0-9\\s()-]{8,18}$", message = "Enter a valid phone number.") String phone,
			@Email(message = "Enter a valid email.") @Size(max = 120) String email) {
	}

	/** True once the connection fee is confirmed by the server (stage 4). Contacts and chat come in stage 5. */
	static boolean connected(ServiceRequest r) {
		// After a verified refund the chat and contacts are closed (stage 6).
		return "confirmed".equals(r.connectionState()) && !"refunded".equals(r.status());
	}

	public record ProviderResponse(@NotBlank @Pattern(regexp = "available|declined", message = "Choose available or declined.") String response) {
	}

	/** The server's connection fee (stage 4 will charge it). Money in kobo: 100000 = ₦1,000. */
	public record ConnectionFee(long amountKobo, String currency, boolean illustrative, boolean demoMode) {
	}

	public record Connection(String state) {
	}

	/**
	 * What the request's own customer sees: their whole submission, including
	 * their own contact details, plus only the artisan's PUBLIC profile.
	 */
	public record CustomerView(String id, String providerId, String providerName, PublicProfile provider, String service, String serviceCategory,
			Map<String, String> answers, String description, String state, String area, String address, String date, String time, Long budgetKobo,
			String customerName, String phone, String email, String status, String jobStatus, Connection connection, boolean communicationAvailable,
			ConnectionFee connectionFee, Instant createdAt, Instant updatedAt, Instant respondedAt, Instant cancelledAt) {

		static CustomerView from(ServiceRequest r, RequestPrivateDetails own, PublicProfile provider, ConnectionFee fee) {
			return new CustomerView(r.id(), r.providerId(), r.providerName(), provider, r.serviceName(), r.category(), r.answers(), r.summary(),
					r.state(), r.area(), own == null ? null : own.address(), r.date(), r.time(), r.budgetKobo(),
					own == null ? null : own.customerName(), own == null ? null : own.phone(), own == null ? null : own.email(),
					r.status(), r.jobStatus(), new Connection(r.connectionState()), connected(r), fee,
					r.createdAt(), r.updatedAt(), r.respondedAt(), r.cancelledAt());
		}
	}

	/**
	 * What the artisan sees before payment ("locked"). An explicit allowlist:
	 * no customer name, phone, email, exact address or account id. Note that
	 * {@link #from} only receives the ServiceRequest; it has no way to reach
	 * the private details even by mistake.
	 */
	public record ArtisanView(String id, String providerId, String service, String serviceCategory, Map<String, String> answers,
			String description, String state, String area, String date, String time, Long budgetKobo, String status, String jobStatus,
			Connection connection, boolean communicationAvailable, ConnectionFee connectionFee, Instant createdAt, Instant respondedAt) {

		static ArtisanView from(ServiceRequest r, ConnectionFee fee) {
			return new ArtisanView(r.id(), r.providerId(), r.serviceName(), r.category(), r.answers(), r.summary(), r.state(), r.area(),
					r.date(), r.time(), r.budgetKobo(), r.status(), r.jobStatus(), new Connection(r.connectionState()), connected(r), fee,
					r.createdAt(), r.respondedAt());
		}
	}
}
