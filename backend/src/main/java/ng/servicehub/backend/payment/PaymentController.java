package ng.servicehub.backend.payment;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import ng.servicehub.backend.payment.PaymentService.CheckoutResult;
import ng.servicehub.backend.payment.PaymentService.ConnectionStatus;
import ng.servicehub.backend.payment.PaymentService.DemoCheckout;
import ng.servicehub.backend.security.AppUserDetails;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Paying the connection fee (stage 4). Note what is NOT here: no endpoint
 * accepts "paid: true" or an amount from the browser.
 */
@RestController
@RequestMapping("/api/v1")
public class PaymentController {

	private final PaymentService payments;

	public PaymentController(PaymentService payments) {
		this.payments = payments;
	}

	/** Start (or resume) paying for a request. Idempotency-Key header required. */
	@PostMapping("/requests/{id}/payment-checkout")
	public CheckoutResult checkout(@PathVariable String id, @RequestHeader(name = "Idempotency-Key", required = false) String key,
			@AuthenticationPrincipal AppUserDetails user) {
		return payments.checkout(id, key, user.id());
	}

	@GetMapping("/requests/{id}/connection")
	public ConnectionStatus connection(@PathVariable String id, @AuthenticationPrincipal AppUserDetails user) {
		return payments.status(id, user.id());
	}

	/** After the gateway sends the customer back: ask the gateway what happened. */
	@PostMapping("/payments/{reference}/verify")
	public ConnectionStatus verify(@PathVariable String reference, @AuthenticationPrincipal AppUserDetails user) {
		return payments.verify(reference, user.id());
	}

	/**
	 * The gateway's server calls this. No session or CSRF; the raw body's
	 * signature is checked instead (401 if wrong). Repeats answer 200 and do nothing.
	 */
	@PostMapping("/payments/webhook")
	public ResponseEntity<Void> webhook(@RequestBody byte[] rawBody, HttpServletRequest request) {
		Map<String, String> headers = new LinkedHashMap<>();
		for (String name : Collections.list(request.getHeaderNames())) headers.put(name, request.getHeader(name));
		payments.webhook(rawBody, headers);
		return ResponseEntity.ok().build();
	}

	// ----- demo checkout page (simulated provider only) ---------------------------

	public record DemoOutcome(@NotBlank @Pattern(regexp = "success|failure", message = "Choose success or failure.") String outcome) {
	}

	@GetMapping("/demo-checkout/{reference}")
	public DemoCheckout demoCheckout(@PathVariable String reference, @AuthenticationPrincipal AppUserDetails user) {
		return payments.demoCheckout(reference, user.id());
	}

	@PostMapping("/demo-checkout/{reference}/outcome")
	public ConnectionStatus demoOutcome(@PathVariable String reference, @Valid @RequestBody DemoOutcome body,
			@AuthenticationPrincipal AppUserDetails user) {
		return payments.completeDemo(reference, "success".equals(body.outcome()), user.id());
	}
}
