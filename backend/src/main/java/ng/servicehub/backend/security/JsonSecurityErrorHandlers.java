package ng.servicehub.backend.security;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ng.servicehub.backend.error.ApiErrorWriter;
import ng.servicehub.backend.error.ErrorCode;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;

/**
 * Replaces Spring Security's default HTML/redirect responses with the shared
 * JSON error shape: 401 when not logged in, 403 for a bad CSRF token or a
 * missing role.
 */
@Component
public class JsonSecurityErrorHandlers implements AuthenticationEntryPoint, AccessDeniedHandler {

	private final ApiErrorWriter writer;

	public JsonSecurityErrorHandlers(ApiErrorWriter writer) {
		this.writer = writer;
	}

	@Override
	public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException ex)
			throws IOException {
		writer.write(request, response, ErrorCode.UNAUTHENTICATED, "Log in to continue.");
	}

	@Override
	public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex)
			throws IOException {
		if (ex instanceof CsrfException) {
			writer.write(request, response, ErrorCode.CSRF_INVALID,
					"Fetch a fresh token from GET /api/v1/auth/csrf and send it in the X-XSRF-TOKEN header.");
		}
		else {
			writer.write(request, response, ErrorCode.FORBIDDEN, "Your account does not have access to this.");
		}
	}
}
