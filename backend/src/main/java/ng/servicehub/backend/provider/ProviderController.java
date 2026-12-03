package ng.servicehub.backend.provider;

import jakarta.validation.Valid;
import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import ng.servicehub.backend.provider.ProviderDtos.CreateProfileRequest;
import ng.servicehub.backend.provider.ProviderDtos.OwnerProfile;
import ng.servicehub.backend.provider.ProviderDtos.PageResponse;
import ng.servicehub.backend.provider.ProviderDtos.PublicProfile;
import ng.servicehub.backend.provider.ProviderDtos.PublicationRequest;
import ng.servicehub.backend.provider.ProviderDtos.UpdateProfileRequest;
import ng.servicehub.backend.security.AppUserDetails;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class ProviderController {

	private final ProviderService service;
	private final ProviderSearch search;
	private final ProviderRepository providers;

	public ProviderController(ProviderService service, ProviderSearch search, ProviderRepository providers) {
		this.service = service;
		this.search = search;
		this.providers = providers;
	}

	/** Public search. maxPriceKobo is in kobo (₦1 = 100 kobo). */
	@GetMapping("/providers")
	public PageResponse<PublicProfile> search(@RequestParam(required = false) String category, @RequestParam(required = false) String state,
			@RequestParam(required = false) String area, @RequestParam(required = false) Long maxPriceKobo,
			@RequestParam(defaultValue = "false") boolean available, @RequestParam(defaultValue = "recommended") String sort,
			@RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return search.search(new ProviderSearch.Params(category, state, area, maxPriceKobo, available, sort, q, page, size));
	}

	/** Public profile. Unpublished profiles answer 404, as if they did not exist. */
	@GetMapping("/providers/{id}")
	public PublicProfile get(@PathVariable String id) {
		return providers.findById(id).filter(ProviderProfile::isPublished).map(PublicProfile::from)
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Artisan profile not found."));
	}

	/** The logged-in account's own profile, with private fields. 404 if none yet. */
	@GetMapping("/me/provider")
	public OwnerProfile mine(@AuthenticationPrincipal AppUserDetails user) {
		return OwnerProfile.from(service.ownedBy(user.id()));
	}

	@PostMapping("/providers")
	@ResponseStatus(HttpStatus.CREATED)
	public OwnerProfile create(@Valid @RequestBody CreateProfileRequest request, @AuthenticationPrincipal AppUserDetails user) {
		return OwnerProfile.from(service.create(request, user.id()));
	}

	@PatchMapping("/providers/{id}")
	public OwnerProfile update(@PathVariable String id, @Valid @RequestBody UpdateProfileRequest request, @AuthenticationPrincipal AppUserDetails user) {
		return OwnerProfile.from(service.update(id, request, user.id()));
	}

	@PostMapping("/providers/{id}/publication")
	public OwnerProfile publish(@PathVariable String id, @RequestBody PublicationRequest request, @AuthenticationPrincipal AppUserDetails user) {
		return OwnerProfile.from(service.setPublished(id, request.published(), user.id()));
	}
}
