package ng.servicehub.backend.provider;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * Request and response bodies for provider profiles.
 *
 * Requests never contain owner, verification, rating or demo fields: those
 * are set by the server only. Responses come in two shapes:
 * {@link PublicProfile} (anyone; no phone, email or owner id) and
 * {@link OwnerProfile} (the owner only; adds the private phone and status).
 */
public final class ProviderDtos {

	private ProviderDtos() {
	}

	private static final String AVAILABILITY_PATTERN = "Available today|Available this week|Weekdays|Weekends|By appointment";

	public record ServiceInput(
			@Size(max = 80) String id,
			@NotBlank(message = "Choose a category for this service.") String category,
			@NotBlank(message = "Enter a service name.") @Size(max = 80, message = "Use at most 80 characters.") String name,
			@NotBlank(message = "Describe what this service covers.") @Size(max = 300, message = "Use at most 300 characters.") String description,
			@NotBlank @Pattern(regexp = "fixed|starting|quote", message = "Choose fixed, starting or quote.") String pricingType,
			@Positive(message = "Enter a price above zero.") @Max(value = 100_000_000_00L, message = "That price is too high.") Long priceKobo,
			@Size(max = 5) Map<@Size(max = 40) String, @Size(max = 120) String> details) {
	}

	public record WorkInput(@NotBlank @Size(max = 64) String imageId, @Size(max = 120) String caption) {
	}

	public record CreateProfileRequest(
			@NotBlank(message = "Enter the name customers will see.") @Size(max = 80) String displayName,
			@NotBlank(message = "Choose your main service.") String primaryCategory,
			@Size(max = 5) List<@NotBlank String> categories,
			@NotBlank(message = "Introduce yourself in a few lines.") @Size(max = 600, message = "Use at most 600 characters.") String bio,
			@Min(0) @Max(60) Integer experienceYears,
			@Size(max = 40) String state,
			@NotBlank(message = "Enter your base area.") @Size(max = 60) String baseArea,
			@Size(max = 20) List<@NotBlank @Size(max = 60) String> serviceAreas,
			@Pattern(regexp = AVAILABILITY_PATTERN) String availability,
			@NotBlank(message = "Enter a phone number customers can reach after they connect.") @Pattern(regexp = "^\\+?[0-9 ()-]{8,18}$", message = "Enter a valid phone number.") String phone,
			@NotEmpty(message = "Add at least one service.") @Size(max = 12) List<@Valid ServiceInput> services,
			@Size(max = 12) List<@Valid WorkInput> work) {
	}

	/** Every field optional: only the ones sent are changed. */
	public record UpdateProfileRequest(
			@Size(min = 1, max = 80) String displayName,
			String primaryCategory,
			@Size(max = 5) List<@NotBlank String> categories,
			@Size(min = 1, max = 600) String bio,
			@Min(0) @Max(60) Integer experienceYears,
			@Size(max = 40) String state,
			@Size(min = 1, max = 60) String baseArea,
			@Size(max = 20) List<@NotBlank @Size(max = 60) String> serviceAreas,
			@Pattern(regexp = AVAILABILITY_PATTERN) String availability,
			@Pattern(regexp = "^\\+?[0-9 ()-]{8,18}$", message = "Enter a valid phone number.") String phone,
			@Size(min = 1, max = 12) List<@Valid ServiceInput> services,
			@Size(max = 12) List<@Valid WorkInput> work) {
	}

	public record PublicationRequest(boolean published) {
	}

	public record VerificationRequest(boolean idChecked, boolean guarantorChecked, boolean referencesChecked, @Size(max = 300) String note) {
	}

	public record ServiceView(String id, String category, String name, String description, String pricingType, Long priceKobo, Map<String, String> details) {
	}

	public record WorkView(String imageId, String caption) {
	}

	/** What anyone may see. Deliberately has no phone, email, owner id or social links. */
	public record PublicProfile(String id, String displayName, String primaryCategory, List<String> categories, String bio,
			int experienceYears, String state, String baseArea, List<String> serviceAreas, String availability, boolean availableNow,
			Long startingPriceKobo, List<ServiceView> services, List<WorkView> work, boolean idChecked, boolean guarantorChecked,
			boolean referencesChecked, Double rating, int reviewCount, int jobsCompleted, boolean demo) {

		public static PublicProfile from(ProviderProfile p) {
			ProviderProfile.Verification v = p.getVerification();
			return new PublicProfile(p.getId(), p.getDisplayName(), p.getPrimaryCategory(), List.copyOf(p.getCategories()), p.getBio(),
					p.getExperienceYears(), p.getState(), p.getBaseArea(), List.copyOf(p.getServiceAreas()), p.getAvailability(),
					p.isAvailableNow(), p.getMinPriceKobo(), serviceViews(p), workViews(p), v.idChecked(), v.guarantorChecked(), v.referencesChecked(),
					p.getRatingAverage(), p.getReviewCount(), p.getJobsCompleted(), p.isDemo());
		}
	}

	/** The owner's view of their own profile: the public fields plus private ones. */
	public record OwnerProfile(String id, String ownerAccountId, String displayName, String primaryCategory, List<String> categories,
			String bio, int experienceYears, String state, String baseArea, List<String> serviceAreas, String availability,
			boolean availableNow, Long startingPriceKobo, List<ServiceView> services, List<WorkView> work, String phone,
			boolean published, Instant publishedAt, boolean idChecked, boolean guarantorChecked, boolean referencesChecked,
			Double rating, int reviewCount, int jobsCompleted) {

		static OwnerProfile from(ProviderProfile p) {
			ProviderProfile.Verification v = p.getVerification();
			return new OwnerProfile(p.getId(), p.getOwnerAccountId(), p.getDisplayName(), p.getPrimaryCategory(), List.copyOf(p.getCategories()),
					p.getBio(), p.getExperienceYears(), p.getState(), p.getBaseArea(), List.copyOf(p.getServiceAreas()), p.getAvailability(),
					p.isAvailableNow(), p.getMinPriceKobo(), serviceViews(p), workViews(p), p.getContactPhone(), p.isPublished(), p.getPublishedAt(),
					v.idChecked(), v.guarantorChecked(), v.referencesChecked(), p.getRatingAverage(), p.getReviewCount(), p.getJobsCompleted());
		}
	}

	public record PageResponse<T>(List<T> items, int page, int size, long total) {
	}

	private static List<ServiceView> serviceViews(ProviderProfile p) {
		return p.getServices().stream()
				.map(s -> new ServiceView(s.id(), s.category(), s.name(), s.description(), s.pricingType(), s.priceKobo(), s.details() == null ? Map.of() : s.details()))
				.toList();
	}

	private static List<WorkView> workViews(ProviderProfile p) {
		return p.getWork().stream().map(w -> new WorkView(w.imageId(), w.caption())).toList();
	}
}
