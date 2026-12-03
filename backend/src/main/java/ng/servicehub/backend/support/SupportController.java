package ng.servicehub.backend.support;

import ng.servicehub.backend.payment.PaymentRecords.RefundRecord;
import ng.servicehub.backend.payment.RefundService;
import ng.servicehub.backend.security.AppUserDetails;
import ng.servicehub.backend.support.SupportService.CaseView;
import ng.servicehub.backend.support.SupportService.StaffCaseView;
import ng.servicehub.backend.support.SupportService.StaffQueue;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Stage 6: reviews of paid connections, and refunds. */
@RestController
@RequestMapping("/api/v1")
public class SupportController {

	private final SupportService support;
	private final RefundService refunds;

	public SupportController(SupportService support, RefundService refunds) {
		this.support = support;
		this.refunds = refunds;
	}

	public record ReviewRequest(String reason) {
	}

	/** The paid customer: "the artisan never engaged". */
	@PostMapping("/requests/{id}/support")
	public CaseView open(@PathVariable String id, @RequestBody ReviewRequest body, @AuthenticationPrincipal AppUserDetails user) {
		return support.open(id, user.id(), body.reason());
	}

	@GetMapping("/requests/{id}/support")
	public CaseView status(@PathVariable String id, @AuthenticationPrincipal AppUserDetails user) {
		return support.status(id, user.id());
	}

	// ----- staff (ADMIN only; also enforced for /api/v1/admin/** in SecurityConfig) -----

	@GetMapping("/admin/support")
	@PreAuthorize("hasRole('ADMIN')")
	public StaffQueue queue() {
		return support.queue();
	}

	public record Decision(String decision, String note) {
	}

	/** { "decision": "refund" | "no_refund", "note": "…" } */
	@PostMapping("/admin/support/{caseId}/decision")
	@PreAuthorize("hasRole('ADMIN')")
	public StaffCaseView decide(@PathVariable String caseId, @RequestBody Decision body, @AuthenticationPrincipal AppUserDetails user) {
		return support.decide(caseId, body.decision(), body.note(), user.id());
	}

	/** Refund a payment with no case, e.g. one that arrived after the request was cancelled. */
	@PostMapping("/admin/orders/{orderId}/refund")
	@PreAuthorize("hasRole('ADMIN')")
	public RefundRecord refund(@PathVariable String orderId, @AuthenticationPrincipal AppUserDetails user) {
		return refunds.refund(orderId, null, user.id(), "Paid after the request was cancelled");
	}

	/** Ask the gateway again about a refund that was still pending. */
	@PostMapping("/admin/orders/{orderId}/refund/check")
	@PreAuthorize("hasRole('ADMIN')")
	public RefundRecord check(@PathVariable String orderId, @AuthenticationPrincipal AppUserDetails user) {
		return refunds.check(orderId, user.id());
	}
}
