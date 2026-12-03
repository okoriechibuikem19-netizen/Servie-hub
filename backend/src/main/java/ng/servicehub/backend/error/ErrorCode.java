package ng.servicehub.backend.error;

import org.springframework.http.HttpStatus;

/** Every error the API can return, with its HTTP status and a short title. */
public enum ErrorCode {
	VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Some fields need attention"),
	MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "The request body could not be read"),
	UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "Log in to continue"),
	INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Email or password is incorrect"),
	CSRF_INVALID(HttpStatus.FORBIDDEN, "Security token missing or expired"),
	FORBIDDEN(HttpStatus.FORBIDDEN, "You do not have access to this"),
	NOT_FOUND(HttpStatus.NOT_FOUND, "Not found"),
	METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "Method not allowed"),
	EMAIL_TAKEN(HttpStatus.CONFLICT, "Email already registered"),
	PROFILE_EXISTS(HttpStatus.CONFLICT, "Artisan profile already exists"),
	REQUEST_STATE_CONFLICT(HttpStatus.CONFLICT, "This request can no longer change that way"),
	IDEMPOTENCY_KEY_REUSED(HttpStatus.CONFLICT, "This Idempotency-Key was already used for a different request"),
	PAYMENT_NOT_ALLOWED(HttpStatus.CONFLICT, "This request cannot be paid for now"),
	COMMUNICATION_LOCKED(HttpStatus.FORBIDDEN, "Contacts and chat open after the connection fee is paid"),
	EMAIL_NOT_VERIFIED(HttpStatus.FORBIDDEN, "Please confirm your email first"),
	MFA_SETUP_REQUIRED(HttpStatus.FORBIDDEN, "Set up two-step login first"),
	MFA_REQUIRED(HttpStatus.FORBIDDEN, "Enter your two-step login code"),
	INVALID_SIGNATURE(HttpStatus.UNAUTHORIZED, "Signature check failed"),
	PAYMENT_GATEWAY_ERROR(HttpStatus.BAD_GATEWAY, "The payment provider could not be reached"),
	TOO_MANY_ATTEMPTS(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts"),
	INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong");

	private final HttpStatus status;
	private final String title;

	ErrorCode(HttpStatus status, String title) {
		this.status = status;
		this.title = title;
	}

	public HttpStatus status() {
		return status;
	}

	public String title() {
		return title;
	}
}
