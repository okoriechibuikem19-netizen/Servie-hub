package ng.servicehub.backend.request;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A customer's request to one artisan. Everything here may be shown to the
 * artisan before payment (after it is put through {@link RequestDtos.ArtisanView}).
 * The customer's name, phone, email and exact address are NOT here: they live
 * in {@link RequestPrivateDetails}, which artisan-facing code never reads.
 *
 * Status changes are made with a conditional findAndModify (see
 * RequestService), never by loading, editing and saving the whole document.
 */
@Document("service_requests")
public record ServiceRequest(
		@Id String id,
		String customerAccountId,
		String providerId,
		String providerOwnerAccountId, // null for demo artisans (nobody can reply)
		String providerName,
		String serviceId,
		String serviceName,
		String category,
		Map<String, String> answers,
		String summary,               // built by the server from the answers
		String state,
		String area,                  // neighbourhood only, never the exact address
		String date,                  // yyyy-MM-dd, optional
		String time,                  // HH:mm, optional
		Long budgetKobo,
		String status,
		String jobStatus,
		String connectionState,       // "unpaid" until stage 4 (payments)
		String idempotencyKey,
		String payloadHash,
		Instant createdAt,
		Instant updatedAt,
		Instant respondedAt,
		Instant cancelledAt) {

	// Request states, matching the frontend (BACKEND_HANDOFF.md state table).
	public static final String PENDING = "pending";
	public static final String AVAILABLE = "available";
	public static final String DECLINED = "declined";
	public static final String CONNECTED = "connected";
	public static final String CANCELLED = "cancelled";

	/** States a customer may still cancel from (before any payment). */
	public static final List<String> CANCELLABLE = List.of(PENDING, AVAILABLE);

	public static final String JOB_NOT_AGREED = "not_agreed";
	public static final String UNPAID = "unpaid";
}
