package ng.servicehub.backend.provider;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import ng.servicehub.backend.catalog.CategoryService;
import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import ng.servicehub.backend.media.WorkImageService;
import ng.servicehub.backend.provider.ProviderDtos.CreateProfileRequest;
import ng.servicehub.backend.provider.ProviderDtos.ServiceInput;
import ng.servicehub.backend.provider.ProviderDtos.UpdateProfileRequest;
import ng.servicehub.backend.provider.ProviderDtos.VerificationRequest;
import ng.servicehub.backend.provider.ProviderDtos.WorkInput;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * Creating, editing, publishing and verifying artisan profiles.
 *
 * Ownership rule: the owner account comes from the logged-in session, never
 * from the request body, and every change checks it again.
 */
@Service
public class ProviderService {

	private final ProviderRepository providers;
	private final CategoryService categories;
	private final WorkImageService images;
	private final Clock clock;

	public ProviderService(ProviderRepository providers, CategoryService categories, WorkImageService images, Clock clock) {
		this.providers = providers;
		this.categories = categories;
		this.images = images;
		this.clock = clock;
	}

	public ProviderProfile create(CreateProfileRequest request, String accountId) {
		if (providers.existsByOwnerAccountId(accountId)) {
			throw new ApiException(ErrorCode.PROFILE_EXISTS, "You already have an artisan profile. Edit it in your workspace.");
		}
		ProviderProfile profile = new ProviderProfile();
		profile.setOwnerAccountId(accountId);
		profile.setDisplayName(request.displayName().trim());
		profile.setPrimaryCategory(request.primaryCategory());
		profile.setCategories(mergeCategories(request.primaryCategory(), request.categories()));
		profile.setBio(request.bio().trim());
		profile.setExperienceYears(request.experienceYears() == null ? 0 : request.experienceYears());
		profile.setState(request.state() == null || request.state().isBlank() ? "Lagos" : request.state().trim());
		profile.setBaseArea(request.baseArea().trim());
		profile.setServiceAreas(areas(request.baseArea(), request.serviceAreas()));
		if (request.availability() != null) profile.setAvailability(request.availability());
		profile.setContactPhone(request.phone().trim());
		profile.setServices(services(request.services(), profile.getCategories()));
		profile.setWork(work(request.work(), accountId));
		profile.setPublished(false); // drafts are private until the owner publishes
		validate(profile);
		profile.recompute();
		try {
			return providers.insert(profile);
		}
		catch (DuplicateKeyException ex) {
			throw new ApiException(ErrorCode.PROFILE_EXISTS, "You already have an artisan profile. Edit it in your workspace.");
		}
	}

	public ProviderProfile update(String id, UpdateProfileRequest request, String accountId) {
		ProviderProfile profile = requireOwned(id, accountId);
		if (request.displayName() != null) profile.setDisplayName(request.displayName().trim());
		if (request.primaryCategory() != null || request.categories() != null) {
			String primary = request.primaryCategory() != null ? request.primaryCategory() : profile.getPrimaryCategory();
			profile.setPrimaryCategory(primary);
			profile.setCategories(mergeCategories(primary, request.categories() != null ? request.categories() : profile.getCategories()));
		}
		if (request.bio() != null) profile.setBio(request.bio().trim());
		if (request.experienceYears() != null) profile.setExperienceYears(request.experienceYears());
		if (request.state() != null) profile.setState(request.state().trim());
		if (request.baseArea() != null) profile.setBaseArea(request.baseArea().trim());
		if (request.serviceAreas() != null || request.baseArea() != null) {
			profile.setServiceAreas(areas(profile.getBaseArea(), request.serviceAreas() != null ? request.serviceAreas() : profile.getServiceAreas()));
		}
		if (request.availability() != null) profile.setAvailability(request.availability());
		if (request.phone() != null) profile.setContactPhone(request.phone().trim());
		if (request.services() != null) profile.setServices(services(request.services(), profile.getCategories()));
		if (request.work() != null) profile.setWork(work(request.work(), accountId));
		validate(profile);
		profile.recompute();
		return providers.save(profile);
	}

	public ProviderProfile setPublished(String id, boolean published, String accountId) {
		ProviderProfile profile = requireOwned(id, accountId);
		if (published && (profile.getServices().isEmpty() || profile.getBio() == null || profile.getServiceAreas().isEmpty())) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "Add a bio, at least one service and the areas you cover before publishing.");
		}
		profile.setPublished(published);
		return providers.save(profile);
	}

	/** ADMIN only (enforced in the controller and the security rules). */
	public ProviderProfile verify(String id, VerificationRequest request, String adminAccountId) {
		ProviderProfile profile = providers.findById(id).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Artisan profile not found."));
		profile.setVerification(new ProviderProfile.Verification(request.idChecked(), request.guarantorChecked(), request.referencesChecked(),
				request.note() == null ? null : request.note().trim(), adminAccountId, clock.instant()));
		return providers.save(profile);
	}

	public ProviderProfile ownedBy(String accountId) {
		return providers.findByOwnerAccountId(accountId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "You have no artisan profile yet."));
	}

	/** 404 if it does not exist, 403 if it belongs to someone else. */
	private ProviderProfile requireOwned(String id, String accountId) {
		ProviderProfile profile = providers.findById(id).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Artisan profile not found."));
		if (!profile.isOwnedBy(accountId)) throw new ApiException(ErrorCode.FORBIDDEN, "This artisan profile belongs to another account.");
		return profile;
	}

	private List<String> mergeCategories(String primary, List<String> extra) {
		LinkedHashSet<String> all = new LinkedHashSet<>();
		all.add(primary);
		if (extra != null) extra.forEach(all::add);
		for (String category : all) {
			if (!categories.isEnabled(category)) throw ApiException.field("categories", "\"" + category + "\" is not open for new artisans yet.");
		}
		return new ArrayList<>(all);
	}

	private static List<String> areas(String baseArea, List<String> serviceAreas) {
		LinkedHashSet<String> all = new LinkedHashSet<>();
		if (baseArea != null && !baseArea.isBlank()) all.add(baseArea.trim());
		if (serviceAreas != null) serviceAreas.stream().map(String::trim).filter(a -> !a.isEmpty()).forEach(all::add);
		return new ArrayList<>(all);
	}

	private static List<ProviderProfile.ServiceListing> services(List<ServiceInput> inputs, List<String> allowedCategories) {
		List<ProviderProfile.ServiceListing> result = new ArrayList<>();
		for (int i = 0; i < inputs.size(); i++) {
			ServiceInput s = inputs.get(i);
			if (!allowedCategories.contains(s.category())) throw ApiException.field("services[" + i + "].category", "Choose one of your service categories.");
			boolean quote = "quote".equals(s.pricingType());
			if (!quote && s.priceKobo() == null) throw ApiException.field("services[" + i + "].priceKobo", "Enter a price, or choose \"quote\".");
			ContactInfoGuard.check("services[" + i + "].description", s.description());
			ContactInfoGuard.check("services[" + i + "].name", s.name());
			String id = s.id() == null || s.id().isBlank() ? "service-" + UUID.randomUUID() : s.id();
			result.add(new ProviderProfile.ServiceListing(id, s.category(), s.name().trim(), s.description().trim(), s.pricingType(),
					quote ? null : s.priceKobo(), s.details() == null ? Map.of() : Map.copyOf(s.details())));
		}
		return result;
	}

	private List<ProviderProfile.WorkItem> work(List<WorkInput> inputs, String accountId) {
		if (inputs == null) return List.of();
		images.requireOwned(inputs.stream().map(WorkInput::imageId).toList(), accountId);
		inputs.forEach(w -> ContactInfoGuard.check("work", w.caption()));
		return inputs.stream().map(w -> new ProviderProfile.WorkItem(w.imageId(), w.caption() == null ? null : w.caption().trim())).toList();
	}

	private static void validate(ProviderProfile profile) {
		ContactInfoGuard.check("displayName", profile.getDisplayName());
		ContactInfoGuard.check("bio", profile.getBio());
	}
}
