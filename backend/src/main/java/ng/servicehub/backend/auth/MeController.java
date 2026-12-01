package ng.servicehub.backend.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import ng.servicehub.backend.auth.AuthDtos.UserResponse;
import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import ng.servicehub.backend.security.AppUserDetails;
import ng.servicehub.backend.user.User;
import ng.servicehub.backend.user.UserRepository;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class MeController {

	private final UserRepository users;

	public MeController(UserRepository users) {
		this.users = users;
	}

	/**
	 * The current user, read fresh from the database (so role changes or a
	 * disabled account take effect immediately, not at next login).
	 */
	@GetMapping("/me")
	public UserResponse me(@AuthenticationPrincipal AppUserDetails principal, HttpServletRequest request) {
		User user = users.findById(principal.id()).filter(User::isEnabled).orElse(null);
		if (user == null) {
			HttpSession session = request.getSession(false);
			if (session != null) {
				session.invalidate();
			}
			throw new ApiException(ErrorCode.UNAUTHENTICATED, "Log in to continue.");
		}
		return UserResponse.from(user);
	}
}
