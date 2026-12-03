package ng.servicehub.backend.error;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

/** Turns exceptions thrown inside controllers into the shared {@link ApiError} JSON. */
@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(ApiException.class)
	ResponseEntity<ApiError> handleApi(ApiException ex, HttpServletRequest request) {
		ResponseEntity.BodyBuilder builder = ResponseEntity.status(ex.code().status()).contentType(ApiErrorWriter.PROBLEM_JSON);
		if (ex.retryAfter() != null) {
			builder.header(HttpHeaders.RETRY_AFTER, String.valueOf(Math.max(1, ex.retryAfter().toSeconds())));
		}
		return builder.body(ApiError.of(ex.code(), ex.getMessage(), request.getRequestURI(), ex.fieldProblems()));
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
		List<ApiError.FieldProblem> problems = ex.getBindingResult().getFieldErrors().stream()
				.map(error -> new ApiError.FieldProblem(error.getField(), error.getDefaultMessage()))
				.toList();
		return respond(ErrorCode.VALIDATION_FAILED, "Check the highlighted fields.", request, problems);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	ResponseEntity<ApiError> handleUnreadable(HttpServletRequest request) {
		return respond(ErrorCode.MALFORMED_REQUEST, "Send a valid JSON body.", request, List.of());
	}

	@ExceptionHandler(MaxUploadSizeExceededException.class)
	ResponseEntity<ApiError> handleTooLarge(HttpServletRequest request) {
		return respond(ErrorCode.VALIDATION_FAILED, "Check the highlighted fields.", request, List.of(new ApiError.FieldProblem("file", "Each image must be 5 MB or smaller.")));
	}

	@ExceptionHandler({ MissingServletRequestPartException.class, MultipartException.class })
	ResponseEntity<ApiError> handleMultipart(HttpServletRequest request) {
		return respond(ErrorCode.VALIDATION_FAILED, "Check the highlighted fields.", request, List.of(new ApiError.FieldProblem("file", "Choose an image to upload.")));
	}

	@ExceptionHandler({ MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class })
	ResponseEntity<ApiError> handleBadParameter(Exception ex, HttpServletRequest request) {
		return respond(ErrorCode.MALFORMED_REQUEST, "One of the search or URL parameters is not valid.", request, List.of());
	}

	@ExceptionHandler(HttpMediaTypeNotSupportedException.class)
	ResponseEntity<ApiError> handleMediaType(HttpServletRequest request) {
		return respond(ErrorCode.MALFORMED_REQUEST, "Send the body as application/json.", request, List.of());
	}

	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	ResponseEntity<ApiError> handleMethod(HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
		return respond(ErrorCode.METHOD_NOT_ALLOWED, ex.getMethod() + " is not supported here.", request, List.of());
	}

	@ExceptionHandler(NoResourceFoundException.class)
	ResponseEntity<ApiError> handleNotFound(HttpServletRequest request) {
		return respond(ErrorCode.NOT_FOUND, "There is nothing at this address.", request, List.of());
	}

	// Rethrown so Spring Security's entry point / access-denied handler produce the 401/403 JSON.
	@ExceptionHandler({ AuthenticationException.class, AccessDeniedException.class })
	void rethrowSecurity(RuntimeException ex) {
		throw ex;
	}

	@ExceptionHandler(Exception.class)
	ResponseEntity<ApiError> handleUnexpected(Exception ex, HttpServletRequest request) {
		// Log the details for us; never send stack traces or internals to the client.
		log.error("Unhandled error on {} {}", request.getMethod(), request.getRequestURI(), ex);
		return respond(ErrorCode.INTERNAL_ERROR, "Try again in a moment.", request, List.of());
	}

	private ResponseEntity<ApiError> respond(ErrorCode code, String detail, HttpServletRequest request,
			List<ApiError.FieldProblem> problems) {
		return ResponseEntity.status(code.status()).contentType(ApiErrorWriter.PROBLEM_JSON)
				.body(ApiError.of(code, detail, request.getRequestURI(), problems));
	}
}
