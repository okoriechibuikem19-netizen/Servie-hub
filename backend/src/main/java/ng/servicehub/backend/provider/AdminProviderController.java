package ng.servicehub.backend.provider;

import jakarta.validation.Valid;
import ng.servicehub.backend.provider.ProviderDtos.OwnerProfile;
import ng.servicehub.backend.provider.ProviderDtos.VerificationRequest;
import ng.servicehub.backend.security.AppUserDetails;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin-only actions. Protected twice: the URL rule in SecurityConfig
 * (/api/v1/admin/** needs ADMIN) and @PreAuthorize here, so moving the
 * controller cannot accidentally make it public.
 */
@RestController
@RequestMapping("/api/v1/admin/providers")
@PreAuthorize("hasRole('ADMIN')")
public class AdminProviderController {

	private final ProviderService service;
	private final ng.servicehub.backend.audit.AuditLog audit;

	public AdminProviderController(ProviderService service, ng.servicehub.backend.audit.AuditLog audit) {
		this.service = service;
		this.audit = audit;
	}

	/** Records the outcome of ID, guarantor and reference checks. */
	@PutMapping("/{id}/verification")
	public OwnerProfile verify(@PathVariable String id, @Valid @RequestBody VerificationRequest request, @AuthenticationPrincipal AppUserDetails admin) {
		OwnerProfile result = OwnerProfile.from(service.verify(id, request, admin.id()));
		// Unverifying is the same call with the boxes unticked; both are recorded.
		audit.record(admin.id(), "artisan.verification", "provider_profile", id, java.util.Map.of("idChecked", String.valueOf(request.idChecked()),
				"guarantorChecked", String.valueOf(request.guarantorChecked()), "referencesChecked", String.valueOf(request.referencesChecked())));
		return result;
	}
}
