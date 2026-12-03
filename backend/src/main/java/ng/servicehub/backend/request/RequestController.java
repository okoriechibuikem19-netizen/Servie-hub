package ng.servicehub.backend.request;

import java.util.List;

import jakarta.validation.Valid;
import ng.servicehub.backend.request.RequestDtos.ArtisanView;
import ng.servicehub.backend.request.RequestDtos.ConnectionFee;
import ng.servicehub.backend.request.RequestDtos.CreateRequest;
import ng.servicehub.backend.request.RequestDtos.CustomerView;
import ng.servicehub.backend.request.RequestDtos.ProviderResponse;
import ng.servicehub.backend.security.AppUserDetails;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Free requests (stage 3). All routes need a logged-in session except /connection-fee. */
@RestController
@RequestMapping("/api/v1")
public class RequestController {

	private final RequestService requests;

	public RequestController(RequestService requests) {
		this.requests = requests;
	}

	/** The server's fee, so the browser never decides the price. Public. */
	@GetMapping("/connection-fee")
	public ConnectionFee fee() {
		return requests.fee();
	}

	/**
	 * Create a free request. Send a new Idempotency-Key header per request; if
	 * the same key arrives again (a retry), the first request is returned with
	 * 200 and Idempotent-Replayed: true instead of creating a second one.
	 */
	@PostMapping("/requests")
	public ResponseEntity<CustomerView> create(@Valid @RequestBody CreateRequest body,
			@RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey, @AuthenticationPrincipal AppUserDetails user) {
		RequestService.Created created = requests.create(body, idempotencyKey, user.id());
		CustomerView view = requests.customerView(created.request(), user.id());
		return created.replayed()
				? ResponseEntity.ok().header("Idempotent-Replayed", "true").body(view)
				: ResponseEntity.status(HttpStatus.CREATED).body(view);
	}

	@GetMapping("/requests")
	public List<CustomerView> history(@AuthenticationPrincipal AppUserDetails user) {
		return requests.history(user.id());
	}

	/** Customer view for its customer, locked view for its artisan, 404 for anyone else. */
	@GetMapping("/requests/{id}")
	public Object get(@PathVariable String id, @AuthenticationPrincipal AppUserDetails user) {
		return requests.view(id, user.id());
	}

	@GetMapping("/providers/{providerId}/requests")
	public List<ArtisanView> inbox(@PathVariable String providerId, @AuthenticationPrincipal AppUserDetails user) {
		return requests.forProvider(providerId, user.id());
	}

	@PostMapping("/requests/{id}/provider-response")
	public ArtisanView respond(@PathVariable String id, @Valid @RequestBody ProviderResponse body, @AuthenticationPrincipal AppUserDetails user) {
		return requests.respond(id, body.response(), user.id());
	}

	@PostMapping("/requests/{id}/cancel")
	public CustomerView cancel(@PathVariable String id, @AuthenticationPrincipal AppUserDetails user) {
		return requests.cancel(id, user.id());
	}
}
