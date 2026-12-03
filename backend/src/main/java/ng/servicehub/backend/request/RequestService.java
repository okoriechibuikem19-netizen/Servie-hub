package ng.servicehub.backend.request;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.mongodb.MongoException;
import ng.servicehub.backend.catalog.Category;
import ng.servicehub.backend.catalog.CategoryService;
import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import ng.servicehub.backend.notification.Notifications;
import ng.servicehub.backend.notification.OutboxEvent;
import ng.servicehub.backend.payment.PaymentProvider;
import ng.servicehub.backend.provider.ContactInfoGuard;
import ng.servicehub.backend.provider.ProviderDtos.PublicProfile;
import ng.servicehub.backend.provider.ProviderProfile;
import ng.servicehub.backend.provider.ProviderRepository;
import ng.servicehub.backend.request.RequestDtos.ArtisanView;
import ng.servicehub.backend.request.RequestDtos.ConnectionFee;
import ng.servicehub.backend.request.RequestDtos.CreateRequest;
import ng.servicehub.backend.request.RequestDtos.CustomerView;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Free requests: create, history, the artisan's inbox, reply and cancel.
 *
 * Three rules hold everywhere here:
 * <ol>
 *   <li>Who you are comes from the session (the accountId parameter), never from the body.</li>
 *   <li>Artisan-facing methods never read {@link RequestPrivateDetails}.</li>
 *   <li>Status changes are one findAndModify whose filter includes the allowed
 *       starting states, so two racing clicks cannot both succeed.</li>
 * </ol>
 */
@Service
public class RequestService {

	static final ZoneId LAGOS = ZoneId.of("Africa/Lagos");
	private static final int LIST_LIMIT = 100;
	private static final FindAndModifyOptions RETURN_NEW = FindAndModifyOptions.options().returnNew(true);

	private final MongoTemplate mongo;
	private final ProviderRepository providers;
	private final CategoryService categories;
	private final Notifications notifications;
	private final TransactionTemplate tx;
	private final JsonMapper json;
	private final Clock clock;
	private final ConnectionFee fee;

	public RequestService(MongoTemplate mongo, ProviderRepository providers, CategoryService categories, Notifications notifications,
			MongoTransactionManager transactions, JsonMapper json, Clock clock, PaymentProvider paymentProvider, @Value("${app.connection-fee.kobo}") long feeKobo,
			@Value("${app.connection-fee.currency}") String currency) {
		this.mongo = mongo;
		this.providers = providers;
		this.categories = categories;
		this.notifications = notifications;
		this.tx = new TransactionTemplate(transactions);
		this.json = json;
		this.clock = clock;
		// demoMode: the simulated gateway is on, so the app shows "no real money is taken".
		this.fee = new ConnectionFee(feeKobo, currency, true, paymentProvider.demoMode());
	}

	public ConnectionFee fee() {
		return fee;
	}

	// ----- create -------------------------------------------------------------

	/** replayed = true when the same Idempotency-Key was sent before (nothing new was created). */
	public record Created(ServiceRequest request, boolean replayed) {
	}

	public Created create(CreateRequest input, String idempotencyKey, String customerId) {
		String key = requireKey(idempotencyKey);
		String hash = hash(input);
		ServiceRequest earlier = findByKey(customerId, key);
		if (earlier != null) return replay(earlier, hash);

		Prepared prepared = prepare(input, customerId, key, hash);
		ServiceRequest request = prepared.request();
		try {
			// One transaction: the request, its private details and the artisan's
			// notification are saved together, or not at all.
			inTransaction(() -> {
				mongo.insert(request);
				mongo.insert(prepared.details());
				notifications.enqueue(OutboxEvent.NEW_REQUEST, "new-request:" + request.id(), request.providerOwnerAccountId(),
						Map.of("requestId", request.id(), "category", request.category(), "service", request.serviceName(), "area", request.area()));
				return null;
			});
			return new Created(request, false);
		}
		catch (DuplicateKeyException sameKeyAtTheSameTime) {
			// Two identical submissions raced; the unique index let only one in.
			ServiceRequest winner = findByKey(customerId, key);
			if (winner == null) throw sameKeyAtTheSameTime;
			return replay(winner, hash);
		}
	}

	private record Prepared(ServiceRequest request, RequestPrivateDetails details) {
	}

	private Prepared prepare(CreateRequest in, String customerId, String key, String hash) {
		ProviderProfile provider = providers.findById(in.providerId()).filter(ProviderProfile::isPublished)
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "This artisan is no longer available."));
		if (customerId.equals(provider.getOwnerAccountId())) {
			throw ApiException.field("providerId", "You can't send a request to your own artisan profile.");
		}
		Category category = categories.enabledByName(in.serviceCategory()).filter(c -> provider.getCategories().contains(c.name()))
				.orElseThrow(() -> ApiException.field("serviceCategory", "This artisan does not offer that service."));
		boolean byId = in.serviceId() != null && !in.serviceId().isBlank();
		ProviderProfile.ServiceListing listing = provider.getServices().stream()
				.filter(s -> category.name().equals(s.category()) && (byId ? s.id().equals(in.serviceId()) : s.name().equals(in.service().trim())))
				.findFirst().orElseThrow(() -> ApiException.field("service", "Choose one of this artisan's services."));

		LocalDate today = LocalDate.now(clock.withZone(LAGOS));
		Map<String, String> answers = AnswerValidator.validate(category.questions(), in.answers(), today);

		String providerState = provider.getState() == null ? "Lagos" : provider.getState();
		if (in.state() != null && !in.state().isBlank() && !in.state().trim().equalsIgnoreCase(providerState)) {
			throw ApiException.field("state", "This artisan works in " + providerState + ".");
		}
		String area = in.area().trim();
		if (ContactInfoGuard.containsContact(area)) throw ApiException.field("area", AnswerValidator.CONTACT_MESSAGE);
		String date = blankToNull(in.date());
		if (date != null) {
			try {
				if (LocalDate.parse(date).isBefore(today)) throw ApiException.field("date", "Choose today or a later date.");
			}
			catch (DateTimeParseException ex) {
				throw ApiException.field("date", "Choose a valid date.");
			}
		}

		Instant now = clock.instant();
		String id = UUID.randomUUID().toString();
		ServiceRequest request = new ServiceRequest(id, customerId, provider.getId(), provider.getOwnerAccountId(), provider.getDisplayName(),
				listing.id(), listing.name(), category.name(), answers, summary(category, answers, listing.name()), providerState, area, date,
				blankToNull(in.time()), in.budgetKobo(), ServiceRequest.PENDING, ServiceRequest.JOB_NOT_AGREED, ServiceRequest.UNPAID, key, hash,
				now, now, null, null);
		RequestPrivateDetails details = new RequestPrivateDetails(id, customerId, in.customerName().trim(), in.phone().trim(),
				blankToNull(in.email()) == null ? null : in.email().trim().toLowerCase(), in.address().trim(), now);
		return new Prepared(request, details);
	}

	/** A short job description for the artisan, built only from validated answers. */
	private static String summary(Category category, Map<String, String> answers, String serviceName) {
		String text = category.questions().stream().filter(q -> "textarea".equals(q.type())).map(q -> answers.get(q.key()))
				.filter(v -> v != null && !v.isBlank()).findFirst().orElse(serviceName);
		return text.length() > 280 ? text.substring(0, 277) + "…" : text;
	}

	private ServiceRequest findByKey(String customerId, String key) {
		return mongo.findOne(Query.query(Criteria.where("customerAccountId").is(customerId).and("idempotencyKey").is(key)), ServiceRequest.class);
	}

	private static Created replay(ServiceRequest earlier, String hash) {
		if (!earlier.payloadHash().equals(hash)) {
			throw new ApiException(ErrorCode.IDEMPOTENCY_KEY_REUSED, "This Idempotency-Key was already used for a different request. Send a new key.");
		}
		return new Created(earlier, true);
	}

	private static String requireKey(String key) {
		if (key == null || !key.matches("[A-Za-z0-9_.:-]{8,100}")) {
			throw ApiException.field("Idempotency-Key", "Send an Idempotency-Key header (8–100 letters, digits, - or _), new for each request.");
		}
		return key;
	}

	private String hash(CreateRequest input) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(json.writeValueAsString(input).getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

	// ----- read ---------------------------------------------------------------

	/** The customer view of one of the customer's own requests. */
	public CustomerView customerView(ServiceRequest request, String customerId) {
		return customerViews(List.of(request), customerId).getFirst();
	}

	/** The customer's own requests, newest first. */
	public List<CustomerView> history(String customerId) {
		List<ServiceRequest> requests = mongo.find(Query.query(Criteria.where("customerAccountId").is(customerId))
				.with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(LIST_LIMIT), ServiceRequest.class);
		return customerViews(requests, customerId);
	}

	/** GET /requests/{id}: the customer view for its customer, the locked view for its artisan, otherwise 404. */
	public Object view(String id, String accountId) {
		ServiceRequest request = mongo.findById(id, ServiceRequest.class);
		if (request != null && request.customerAccountId().equals(accountId)) return customerViews(List.of(request), accountId).getFirst();
		if (request != null && accountId.equals(request.providerOwnerAccountId())) return ArtisanView.from(request, fee);
		throw notFound();
	}

	/** The artisan's inbox. Only the profile's owner; always the locked view in stage 3. */
	public List<ArtisanView> forProvider(String providerId, String accountId) {
		ProviderProfile profile = providers.findById(providerId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Artisan profile not found."));
		if (!profile.isOwnedBy(accountId)) throw new ApiException(ErrorCode.FORBIDDEN, "These requests belong to another artisan.");
		// Reads service_requests only. request_private_details is never touched here.
		return mongo.find(Query.query(Criteria.where("providerId").is(providerId).and("providerOwnerAccountId").is(accountId))
				.with(Sort.by(Sort.Direction.DESC, "createdAt")).limit(LIST_LIMIT), ServiceRequest.class)
				.stream().map(r -> ArtisanView.from(r, fee)).toList();
	}

	private List<CustomerView> customerViews(List<ServiceRequest> requests, String customerId) {
		List<String> ids = requests.stream().map(ServiceRequest::id).toList();
		// The customer's own private details, filtered by customer as well as by id.
		Map<String, RequestPrivateDetails> own = mongo.find(Query.query(Criteria.where("_id").in(ids).and("customerAccountId").is(customerId)),
				RequestPrivateDetails.class).stream().collect(Collectors.toMap(RequestPrivateDetails::requestId, Function.identity()));
		Map<String, PublicProfile> profiles = providers.findAllById(requests.stream().map(ServiceRequest::providerId).distinct().toList())
				.stream().filter(ProviderProfile::isPublished).collect(Collectors.toMap(ProviderProfile::getId, PublicProfile::from));
		return requests.stream().map(r -> CustomerView.from(r, own.get(r.id()), profiles.get(r.providerId()), fee)).toList();
	}

	// ----- state changes -------------------------------------------------------

	/** The artisan says available or declined. Free. Only from pending. */
	public ArtisanView respond(String id, String response, String accountId) {
		ServiceRequest result = inTransaction(() -> {
			Instant now = clock.instant();
			ServiceRequest updated = mongo.findAndModify(
					Query.query(Criteria.where("_id").is(id).and("providerOwnerAccountId").is(accountId).and("status").is(ServiceRequest.PENDING)),
					new Update().set("status", response).set("respondedAt", now).set("updatedAt", now), RETURN_NEW, ServiceRequest.class);
			if (updated == null) {
				ServiceRequest current = mongo.findOne(Query.query(Criteria.where("_id").is(id).and("providerOwnerAccountId").is(accountId)), ServiceRequest.class);
				if (current == null) throw notFound();
				if (current.status().equals(response)) return current; // a repeated click: same answer, nothing to do
				throw conflict(current.status());
			}
			notifications.enqueue(OutboxEvent.PROVIDER_REPLY, "reply:" + id, updated.customerAccountId(), Map.of("requestId", id,
					"category", updated.category(), "providerName", updated.providerName(), "response", response));
			return updated;
		});
		return ArtisanView.from(result, fee);
	}

	/** The customer cancels. Only before any payment (pending or available). */
	public CustomerView cancel(String id, String accountId) {
		ServiceRequest result = inTransaction(() -> {
			Instant now = clock.instant();
			ServiceRequest updated = mongo.findAndModify(
					Query.query(Criteria.where("_id").is(id).and("customerAccountId").is(accountId).and("status").in(ServiceRequest.CANCELLABLE)),
					new Update().set("status", ServiceRequest.CANCELLED).set("cancelledAt", now).set("updatedAt", now), RETURN_NEW, ServiceRequest.class);
			if (updated != null) return updated;
			ServiceRequest current = mongo.findOne(Query.query(Criteria.where("_id").is(id).and("customerAccountId").is(accountId)), ServiceRequest.class);
			if (current == null) throw notFound();
			if (ServiceRequest.CANCELLED.equals(current.status())) return current;
			throw conflict(current.status());
		});
		return customerViews(List.of(result), accountId).getFirst();
	}

	private static ApiException notFound() {
		// The same answer whether it does not exist or belongs to someone else.
		return new ApiException(ErrorCode.NOT_FOUND, "Request not found.");
	}

	private static ApiException conflict(String status) {
		return new ApiException(ErrorCode.REQUEST_STATE_CONFLICT, switch (status) {
			case ServiceRequest.DECLINED -> "The artisan has already declined this request.";
			case ServiceRequest.CANCELLED -> "This request was cancelled.";
			case ServiceRequest.AVAILABLE -> "The artisan has already said they are available.";
			default -> "This request is " + status + " and can't change that way.";
		});
	}

	/**
	 * Runs work in a MongoDB transaction. If MongoDB reports a temporary write
	 * conflict (two transactions touched the same document), the work is run
	 * again; on the second run the status filter decides who won.
	 */
	private <T> T inTransaction(Supplier<T> work) {
		for (int attempt = 1; ; attempt++) {
			try {
				return tx.execute(status -> work.get());
			}
			catch (RuntimeException ex) {
				if (attempt < 3 && isTransient(ex)) continue;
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

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
