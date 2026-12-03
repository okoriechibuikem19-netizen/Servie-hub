package ng.servicehub.backend.auth;

import java.util.List;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import ng.servicehub.backend.user.Role;
import ng.servicehub.backend.user.User;

/** Request and response bodies for the auth endpoints. */
public final class AuthDtos {

	private AuthDtos() {
	}

	/**
	 * Registration input. There is deliberately no "role" field: whatever a
	 * client sends, a new account is always a CUSTOMER.
	 * Password: 8 to 72 characters with a letter and a number. 72 is BCrypt's
	 * limit (it only reads the first 72 bytes), so longer passwords are refused
	 * instead of being silently cut short.
	 */
	public record RegisterRequest(
			@NotBlank(message = "Enter your full name.") @Size(min = 2, max = 100, message = "Use 2 to 100 characters.") String fullName,
			@NotBlank(message = "Enter your email address.") @Email(message = "Enter a valid email address.") @Size(max = 254, message = "Use at most 254 characters.") String email,
			@NotBlank(message = "Enter a password.") @Size(min = 8, max = 72, message = "Use 8 to 72 characters.")
			@Pattern(regexp = "^(?=.*\\p{L})(?=.*\\d).*$", message = "Include at least one letter and one number.") String password,
			// Onboarding preference only: where to send the user after their first login.
			// It never grants a role; offering services comes from owning a provider profile.
			@Pattern(regexp = "customer|provider", message = "Choose customer or provider.") String intent) {
		/** Trim before validation runs; passwords are left exactly as typed. Missing intent means customer. */
		public RegisterRequest {
			fullName = fullName == null ? null : fullName.trim();
			email = email == null ? null : email.trim();
			intent = intent == null || intent.isBlank() ? "customer" : intent.trim();
		}
	}

	public record LoginRequest(
			@NotBlank(message = "Enter your email address.") @Size(max = 254) String email,
			@NotBlank(message = "Enter your password.") @Size(max = 200) String password) {
		public LoginRequest {
			email = email == null ? null : email.trim();
		}
	}

	/** What the frontend may see about an account. Never includes the password hash. */
	public record UserResponse(String id, String fullName, String email, String intent, List<Role> roles, boolean emailVerified) {
		public static UserResponse from(User user) {
			return new UserResponse(user.getId(), user.getFullName(), user.getEmail(), user.getIntent(),
					user.getRoles().stream().sorted().toList(), user.getEmailVerifiedAt() != null);
		}
	}

	public record CsrfResponse(String token, String headerName, String parameterName) {
	}
}
