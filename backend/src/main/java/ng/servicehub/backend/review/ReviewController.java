package ng.servicehub.backend.review;

import java.util.List;

import ng.servicehub.backend.review.ReviewService.PublicReview;
import ng.servicehub.backend.review.ReviewService.Review;
import ng.servicehub.backend.security.AppUserDetails;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class ReviewController {

	private final ReviewService reviews;

	public ReviewController(ReviewService reviews) {
		this.reviews = reviews;
	}

	public record NewReview(Integer rating, String comment) {
	}

	/** The customer who connected, once the job is completed. One per request. */
	@PostMapping("/requests/{id}/review")
	@ResponseStatus(HttpStatus.CREATED)
	public PublicReview create(@PathVariable String id, @RequestBody NewReview body, @AuthenticationPrincipal AppUserDetails user) {
		return reviews.create(id, user.id(), body.rating(), body.comment());
	}

	@GetMapping("/requests/{id}/review")
	public PublicReview forRequest(@PathVariable String id, @AuthenticationPrincipal AppUserDetails user) {
		return reviews.forRequest(id, user.id());
	}

	public record ReplyBody(String text) {
	}

	/** The artisan who received the review; once. */
	@PostMapping("/reviews/{id}/reply")
	public PublicReview reply(@PathVariable String id, @RequestBody ReplyBody body, @AuthenticationPrincipal AppUserDetails user) {
		return reviews.reply(id, user.id(), body.text());
	}

	/** Public: visible reviews for an artisan, newest first. */
	@GetMapping("/providers/{id}/reviews")
	public List<PublicReview> forProvider(@PathVariable String id) {
		return reviews.forProvider(id);
	}

	// ----- staff ------------------------------------------------------------------

	/** status: visible (default), low (1–2 stars), hidden. */
	@GetMapping("/admin/reviews")
	@PreAuthorize("hasRole('ADMIN')")
	public List<Review> forStaff(@RequestParam(defaultValue = "visible") String status) {
		return reviews.forStaff(status);
	}

	public record Visibility(boolean hidden, String reason) {
	}

	@PostMapping("/admin/reviews/{id}/visibility")
	@PreAuthorize("hasRole('ADMIN')")
	public Review setHidden(@PathVariable String id, @RequestBody Visibility body, @AuthenticationPrincipal AppUserDetails user) {
		return reviews.setHidden(id, body.hidden(), body.reason(), user.id());
	}
}
