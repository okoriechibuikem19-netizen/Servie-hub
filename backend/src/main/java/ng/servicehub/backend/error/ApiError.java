package ng.servicehub.backend.error;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * The one shape every error response has, whether it comes from a controller,
 * validation, or the security filters (401/403/429).
 *
 * It follows RFC 9457 "Problem Details" (type, title, status, detail, instance)
 * and adds two fields the frontend can rely on:
 * <ul>
 *   <li>{@code code}: a stable, machine-readable reason such as {@code EMAIL_TAKEN}.
 *       The frontend should branch on this, never on the human text.</li>
 *   <li>{@code errors}: per-field problems for validation failures.</li>
 * </ul>
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ApiError(
		String type,
		String title,
		int status,
		String code,
		String detail,
		String instance,
		List<FieldProblem> errors) {

	public record FieldProblem(String field, String message) {
	}

	public static ApiError of(ErrorCode code, String detail, String instance) {
		return of(code, detail, instance, List.of());
	}

	public static ApiError of(ErrorCode code, String detail, String instance, List<FieldProblem> errors) {
		return new ApiError("about:blank", code.title(), code.status().value(), code.name(), detail, instance, errors);
	}
}
