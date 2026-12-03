package ng.servicehub.backend.admin;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import ng.servicehub.backend.audit.AuditLog;
import ng.servicehub.backend.audit.AuditLog.AuditEvent;
import ng.servicehub.backend.contact.ContactController.ContactSubmission;
import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import ng.servicehub.backend.payment.PaymentProvider;
import ng.servicehub.backend.payment.PaymentRecords.PaymentOrder;
import ng.servicehub.backend.payment.PaymentRecords.RefundRecord;
import ng.servicehub.backend.provider.ProviderProfile;
import ng.servicehub.backend.request.ServiceRequest;
import ng.servicehub.backend.security.AppUserDetails;
import ng.servicehub.backend.user.User;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The /admin area's data: artisans, contact messages, weekly numbers and the
 * audit trail. Support reviews and refunds live in SupportController;
 * verification in AdminProviderController.
 *
 * Protected twice: SecurityConfig (/api/v1/admin/** needs ADMIN) and
 * @PreAuthorize here. Every call is also written to audit_events by
 * AdminAuditInterceptor.
 */
@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

	static final ZoneId LAGOS = ZoneId.of("Africa/Lagos");

	private final MongoTemplate mongo;
	private final PaymentProvider payments;
	private final AuditLog audit;
	private final ng.servicehub.backend.media.WorkImageService images;

	public AdminController(MongoTemplate mongo, PaymentProvider payments, AuditLog audit, ng.servicehub.backend.media.WorkImageService images) {
		this.mongo = mongo;
		this.payments = payments;
		this.audit = audit;
		this.images = images;
	}

	// ----- artisans ---------------------------------------------------------------

	/** What staff see about an artisan, including the owner's login email to get in touch. */
	public record AdminArtisan(String id, String displayName, String primaryCategory, String baseArea, boolean published, boolean demo,
			ProviderProfile.Verification verification, String ownerEmail, Instant createdAt) {
	}

	/** filter: all, published, unpublished, unverified (ID or guarantor not checked), demo. q searches the name. */
	@GetMapping("/providers")
	public List<AdminArtisan> artisans(@RequestParam(defaultValue = "all") String filter, @RequestParam(required = false) String q) {
		Criteria c = new Criteria();
		switch (filter) {
			case "published" -> c = Criteria.where("published").is(true);
			case "unpublished" -> c = Criteria.where("published").is(false);
			case "unverified" -> c = new Criteria().orOperator(Criteria.where("verification.idChecked").ne(true), Criteria.where("verification.guarantorChecked").ne(true));
			case "demo" -> c = Criteria.where("demo").is(true);
			default -> { }
		}
		Query query = Query.query(c).with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(200);
		if (q != null && !q.isBlank()) query.addCriteria(Criteria.where("displayName").regex(Pattern.quote(q.strip()), "i"));
		List<AdminArtisan> result = new ArrayList<>();
		for (ProviderProfile p : mongo.find(query, ProviderProfile.class)) result.add(view(p));
		return result;
	}

	public record Publication(boolean published, String reason) {
	}

	/**
	 * Takes a listing out of search (or puts it back). Unpublishing works on any
	 * profile; republishing needs the same basics as the owner's own publish.
	 */
	@PostMapping("/providers/{id}/publication")
	public AdminArtisan setPublished(@PathVariable String id, @RequestBody Publication body, @AuthenticationPrincipal AppUserDetails admin) {
		ProviderProfile p = mongo.findById(id, ProviderProfile.class);
		if (p == null) throw new ApiException(ErrorCode.NOT_FOUND, "Artisan profile not found.");
		if (!body.published() && (body.reason() == null || body.reason().strip().length() < 5)) {
			throw ApiException.field("reason", "Say why the listing is being taken down (at least 5 characters).");
		}
		if (body.published() && (p.getServices().isEmpty() || p.getBio() == null || p.getServiceAreas().isEmpty())) {
			throw new ApiException(ErrorCode.REQUEST_STATE_CONFLICT, "This profile is incomplete; the artisan has to finish it first.");
		}
		Update update = new Update().set("published", body.published()).set("moderation",
				body.published() ? null : Map.of("unpublishedBy", admin.id(), "reason", body.reason().strip(), "at", Instant.now()));
		mongo.updateFirst(Query.query(Criteria.where("_id").is(id)), update, ProviderProfile.class);
		audit.record(admin.id(), body.published() ? "artisan.republished" : "artisan.unpublished", "provider_profile", id,
				body.published() ? Map.of() : Map.of("reason", body.reason().strip()));
		return view(mongo.findById(id, ProviderProfile.class));
	}

	private AdminArtisan view(ProviderProfile p) {
		User owner = p.getOwnerAccountId() == null ? null : mongo.findById(p.getOwnerAccountId(), User.class);
		return new AdminArtisan(p.getId(), p.getDisplayName(), p.getPrimaryCategory(), p.getBaseArea(), p.isPublished(), p.isDemo(),
				p.getVerification(), owner == null ? null : owner.getEmail(), p.getCreatedAt());
	}

	// ----- contact messages ---------------------------------------------------------

	/** status: open (received or delivered, not handled yet), handled, all. Newest first. */
	@GetMapping("/contact")
	public List<ContactSubmission> contactMessages(@RequestParam(defaultValue = "open") String status) {
		Query query = switch (status) {
			case "handled" -> Query.query(Criteria.where("status").is("handled"));
			case "all" -> new Query();
			default -> Query.query(Criteria.where("status").ne("handled"));
		};
		return mongo.find(query.with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(200), ContactSubmission.class);
	}

	@PostMapping("/contact/{id}/handled")
	public ContactSubmission markHandled(@PathVariable String id, @AuthenticationPrincipal AppUserDetails admin) {
		ContactSubmission found = mongo.findById(id, ContactSubmission.class);
		if (found == null) throw new ApiException(ErrorCode.NOT_FOUND, "Message not found.");
		mongo.updateFirst(Query.query(Criteria.where("_id").is(id)), new Update().set("status", "handled").set("handledBy", admin.id())
				.set("handledAt", Instant.now()), ContactSubmission.class);
		audit.record(admin.id(), "contact.handled", "contact_submission", id, Map.of());
		return mongo.findById(id, ContactSubmission.class);
	}

	// ----- weekly numbers -----------------------------------------------------------

	/**
	 * One row per week (Monday to Sunday, Lagos time), newest first.
	 * availableReplies counts artisans who said "available" that week (a reply
	 * that was later cancelled still counts; declined ones don't).
	 * paidConnections counts confirmed connection fees; payRate = paid ÷ available.
	 */
	public record WeekStats(LocalDate weekStart, long requests, long availableReplies, long declined, long paidConnections, long revenueKobo,
			long refunds, long refundedKobo, Integer payRatePercent) {
	}

	public record Stats(boolean simulatedPayments, List<WeekStats> weeks) {
	}

	@GetMapping("/stats")
	public Stats stats(@RequestParam(defaultValue = "8") int weeks) {
		int count = Math.max(1, Math.min(weeks, 52));
		LocalDate monday = LocalDate.now(LAGOS).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
		List<WeekStats> rows = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			LocalDate start = monday.minusWeeks(i);
			Instant from = start.atStartOfDay(LAGOS).toInstant();
			Instant to = start.plusWeeks(1).atStartOfDay(LAGOS).toInstant();
			long requests = mongo.count(Query.query(Criteria.where("createdAt").gte(from).lt(to)), ServiceRequest.class);
			long available = mongo.count(Query.query(Criteria.where("respondedAt").gte(from).lt(to).and("status").ne(ServiceRequest.DECLINED)), ServiceRequest.class);
			long declined = mongo.count(Query.query(Criteria.where("respondedAt").gte(from).lt(to).and("status").is(ServiceRequest.DECLINED)), ServiceRequest.class);
			List<PaymentOrder> paid = mongo.find(Query.query(Criteria.where("confirmedAt").gte(from).lt(to)), PaymentOrder.class);
			List<RefundRecord> refunded = mongo.find(Query.query(Criteria.where("status").is(RefundRecord.PROCESSED).and("processedAt").gte(from).lt(to)), RefundRecord.class);
			Integer payRate = available == 0 ? null : (int) Math.round(100.0 * paid.size() / available);
			rows.add(new WeekStats(start, requests, available, declined, paid.size(), paid.stream().mapToLong(PaymentOrder::amountKobo).sum(),
					refunded.size(), refunded.stream().mapToLong(RefundRecord::amountKobo).sum(), payRate));
		}
		return new Stats(payments.demoMode(), rows);
	}

	// ----- work photos ----------------------------------------------------------------

	/** Uploaded photos to check, newest first (status: unreviewed, approved, rejected, all). Staff can view any of them. */
	@GetMapping("/work-images")
	public List<ng.servicehub.backend.media.WorkImage> workImages(@RequestParam(defaultValue = "unreviewed") String status) {
		return images.forReview(status);
	}

	public record Moderation(String decision, String reason) {
	}

	/** { "decision": "approve" | "reject", "reason" }. Rejecting hides the photo and removes it from profiles. */
	@PostMapping("/work-images/{id}/moderation")
	public ng.servicehub.backend.media.WorkImage moderate(@PathVariable String id, @RequestBody Moderation body, @AuthenticationPrincipal AppUserDetails admin) {
		return images.moderate(id, body.decision(), body.reason(), admin.id());
	}

	// ----- audit trail ----------------------------------------------------------------

	@GetMapping("/audit")
	public List<AuditEvent> auditTrail(@RequestParam(defaultValue = "100") int limit) {
		return mongo.find(new Query().with(Sort.by(Sort.Direction.DESC, "at")).limit(Math.max(1, Math.min(limit, 500))), AuditEvent.class);
	}
}
