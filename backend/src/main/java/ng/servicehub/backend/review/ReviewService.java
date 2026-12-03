package ng.servicehub.backend.review;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.mongodb.MongoException;
import ng.servicehub.backend.audit.AuditLog;
import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import ng.servicehub.backend.payment.PaymentRecords.RequestConnection;
import ng.servicehub.backend.provider.ContactInfoGuard;
import ng.servicehub.backend.provider.ProviderProfile;
import ng.servicehub.backend.request.ServiceRequest;
import ng.servicehub.backend.user.User;
import org.bson.Document;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.annotation.Id;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Reviews: 1–5 stars, one per request, written only by the customer who paid
 * the connection fee, and only after the job is marked completed. The artisan
 * may reply once. Staff can hide abusive reviews. The artisan's rating and
 * review count are recalculated on the server from the visible reviews after
 * every change, never taken from the browser.
 */
@Service
public class ReviewService {

	/** _id = the request id: at most one review per request, guaranteed by MongoDB. */
	@org.springframework.data.mongodb.core.mapping.Document("reviews")
	public record Review(@Id String requestId, String providerId, String customerAccountId, String authorName, int rating, String comment,
			Reply reply, boolean hidden, String hiddenReason, String hiddenBy, Instant createdAt) {
	}

	public record Reply(String text, Instant at) {
	}

	/** What the public sees: first name and last initial only. */
	public record PublicReview(String id, int rating, String comment, String authorName, Instant createdAt, Reply reply) {
		static PublicReview from(Review r) {
			return new PublicReview(r.requestId(), r.rating(), r.comment(), r.authorName(), r.createdAt(), r.reply());
		}
	}

	static final int MAX_COMMENT = 1000;
	static final int MAX_REPLY = 600;

	private final MongoTemplate mongo;
	private final AuditLog audit;
	private final TransactionTemplate tx;
	private final Clock clock;

	public ReviewService(MongoTemplate mongo, AuditLog audit, MongoTransactionManager transactions, Clock clock) {
		this.mongo = mongo;
		this.audit = audit;
		this.tx = new TransactionTemplate(transactions);
		this.clock = clock;
	}

	// ----- customer ---------------------------------------------------------------

	public PublicReview create(String requestId, String customerId, Integer rating, String comment) {
		ServiceRequest request = mongo.findById(requestId, ServiceRequest.class);
		if (request == null || !request.customerAccountId().equals(customerId)) throw new ApiException(ErrorCode.NOT_FOUND, "Request not found.");
		if (!mongo.exists(Query.query(Criteria.where("_id").is(requestId).and("customerAccountId").is(customerId)), RequestConnection.class)) {
			throw new ApiException(ErrorCode.REQUEST_STATE_CONFLICT, "Only customers who connected with the artisan can leave a review.");
		}
		if (!"completed".equals(request.jobStatus())) throw new ApiException(ErrorCode.REQUEST_STATE_CONFLICT, "You can review the artisan once the job is marked done.");
		if (rating == null || rating < 1 || rating > 5) throw ApiException.field("rating", "Choose 1 to 5 stars.");
		String text = comment == null ? "" : comment.strip();
		if (text.length() > MAX_COMMENT) throw ApiException.field("comment", "Keep your review under 1,000 characters.");
		if (ContactInfoGuard.containsContact(text)) throw ApiException.field("comment", "Please leave out phone numbers, emails and links.");
		User author = mongo.findById(customerId, User.class);
		Review review = new Review(requestId, request.providerId(), customerId, shortName(author == null ? null : author.getFullName()), rating,
				text.isEmpty() ? null : text, null, false, null, null, clock.instant());
		try {
			inTransaction(() -> {
				mongo.insert(review);
				recalculate(request.providerId());
				return null;
			});
		}
		catch (DuplicateKeyException already) {
			throw new ApiException(ErrorCode.REQUEST_STATE_CONFLICT, "You have already reviewed this job.");
		}
		audit.record(customerId, "review.created", "review", requestId, Map.of("rating", String.valueOf(rating)));
		return PublicReview.from(review);
	}

	/** The review on one request, for its customer or artisan (404 for anyone else or when there is none). */
	public PublicReview forRequest(String requestId, String accountId) {
		ServiceRequest request = mongo.findById(requestId, ServiceRequest.class);
		boolean party = request != null && (accountId.equals(request.customerAccountId()) || accountId.equals(request.providerOwnerAccountId()));
		Review review = party ? mongo.findById(requestId, Review.class) : null;
		if (review == null) throw new ApiException(ErrorCode.NOT_FOUND, "No review yet.");
		return PublicReview.from(review);
	}

	// ----- artisan ----------------------------------------------------------------

	/** The artisan who received the review may reply once. */
	public PublicReview reply(String reviewId, String accountId, String text) {
		Review review = mongo.findById(reviewId, Review.class);
		ProviderProfile profile = review == null ? null : mongo.findById(review.providerId(), ProviderProfile.class);
		if (profile == null || !profile.isOwnedBy(accountId)) throw new ApiException(ErrorCode.NOT_FOUND, "Review not found.");
		String clean = text == null ? "" : text.strip();
		if (clean.length() < 2 || clean.length() > MAX_REPLY) throw ApiException.field("text", "Write a reply between 2 and 600 characters.");
		if (ContactInfoGuard.containsContact(clean)) throw ApiException.field("text", "Please leave out phone numbers, emails and links.");
		var updated = mongo.updateFirst(Query.query(Criteria.where("_id").is(reviewId).and("reply").is(null)),
				new Update().set("reply", new Reply(clean, clock.instant())), Review.class);
		if (updated.getModifiedCount() == 0) throw new ApiException(ErrorCode.REQUEST_STATE_CONFLICT, "You have already replied to this review.");
		audit.record(accountId, "review.replied", "review", reviewId, Map.of());
		return PublicReview.from(mongo.findById(reviewId, Review.class));
	}

	// ----- public -----------------------------------------------------------------

	public List<PublicReview> forProvider(String providerId) {
		return mongo.find(Query.query(Criteria.where("providerId").is(providerId).and("hidden").is(false))
				.with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(50), Review.class).stream().map(PublicReview::from).toList();
	}

	// ----- staff ------------------------------------------------------------------

	public List<Review> forStaff(String status) {
		Criteria c = switch (status) {
			case "hidden" -> Criteria.where("hidden").is(true);
			case "low" -> Criteria.where("hidden").is(false).and("rating").lte(2);
			default -> Criteria.where("hidden").is(false);
		};
		return mongo.find(Query.query(c).with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(200), Review.class);
	}

	/** Hide (reason required) or show again; the rating is recalculated either way. */
	public Review setHidden(String reviewId, boolean hidden, String reason, String staffId) {
		Review review = mongo.findById(reviewId, Review.class);
		if (review == null) throw new ApiException(ErrorCode.NOT_FOUND, "Review not found.");
		if (hidden && (reason == null || reason.strip().length() < 3)) throw ApiException.field("reason", "Say why the review is hidden.");
		inTransaction(() -> {
			mongo.updateFirst(Query.query(Criteria.where("_id").is(reviewId)), new Update().set("hidden", hidden)
					.set("hiddenReason", hidden ? reason.strip() : null).set("hiddenBy", hidden ? staffId : null), Review.class);
			recalculate(review.providerId());
			return null;
		});
		audit.record(staffId, hidden ? "review.hidden" : "review.shown", "review", reviewId, hidden ? Map.of("reason", reason.strip()) : Map.of());
		return mongo.findById(reviewId, Review.class);
	}

	// ----- helpers ------------------------------------------------------------------

	/** Average and count from the visible reviews, rounded to one decimal place. */
	private void recalculate(String providerId) {
		Aggregation agg = Aggregation.newAggregation(
				Aggregation.match(Criteria.where("providerId").is(providerId).and("hidden").is(false)),
				Aggregation.group("providerId").avg("rating").as("average").count().as("count"));
		Document result = mongo.aggregate(agg, "reviews", Document.class).getUniqueMappedResult();
		Double average = result == null ? null : Math.round(((Number) result.get("average")).doubleValue() * 10) / 10.0;
		int count = result == null ? 0 : ((Number) result.get("count")).intValue();
		mongo.updateFirst(Query.query(Criteria.where("_id").is(providerId)), new Update().set("ratingAverage", average).set("reviewCount", count),
				ProviderProfile.class);
	}

	/** "Tola Bello" → "Tola B." (privacy on a public page). */
	static String shortName(String fullName) {
		if (fullName == null || fullName.isBlank()) return "Customer";
		String[] parts = fullName.strip().split("\\s+");
		return parts.length == 1 ? parts[0] : parts[0] + " " + parts[parts.length - 1].charAt(0) + ".";
	}

	private <T> T inTransaction(Supplier<T> work) {
		for (int attempt = 1; ; attempt++) {
			try {
				return tx.execute(status -> work.get());
			}
			catch (RuntimeException ex) {
				if (attempt < 5 && isTransient(ex)) continue;
				throw ex;
			}
		}
	}

	private static boolean isTransient(Throwable error) {
		for (Throwable t = error; t != null; t = t.getCause()) {
			if (t instanceof MongoException m && (m.hasErrorLabel(MongoException.TRANSIENT_TRANSACTION_ERROR_LABEL) || m.getCode() == 112)) return true;
		}
		return false;
	}
}
