package ng.servicehub.backend.error;

import java.time.Duration;
import java.util.List;

/** Thrown by application code to return a specific {@link ErrorCode}. */
public class ApiException extends RuntimeException {

	private final ErrorCode code;
	private final List<ApiError.FieldProblem> fieldProblems;
	private final Duration retryAfter;

	public ApiException(ErrorCode code, String detail) {
		this(code, detail, List.of(), null);
	}

	public ApiException(ErrorCode code, String detail, List<ApiError.FieldProblem> fieldProblems, Duration retryAfter) {
		super(detail);
		this.code = code;
		this.fieldProblems = fieldProblems;
		this.retryAfter = retryAfter;
	}

	public static ApiException field(String field, String message) {
		return new ApiException(ErrorCode.VALIDATION_FAILED, "Check the highlighted fields.",
				List.of(new ApiError.FieldProblem(field, message)), null);
	}

	public static ApiException tooManyAttempts(Duration retryAfter) {
		long minutes = Math.max(1, (retryAfter.toSeconds() + 59) / 60);
		return new ApiException(ErrorCode.TOO_MANY_ATTEMPTS,
				"Too many login attempts. Try again in " + minutes + (minutes == 1 ? " minute." : " minutes."),
				List.of(), retryAfter);
	}

	public ErrorCode code() {
		return code;
	}

	public List<ApiError.FieldProblem> fieldProblems() {
		return fieldProblems;
	}

	public Duration retryAfter() {
		return retryAfter;
	}
}
