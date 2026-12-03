package ng.servicehub.backend.admin;

import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ng.servicehub.backend.audit.AuditLog;
import ng.servicehub.backend.security.AppUserDetails;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Writes one audit_events row for EVERY call to /api/v1/admin/** that reaches
 * a controller, reads included: who, which endpoint, which record, and the
 * HTTP result. Only the route pattern and path ids are stored, never request
 * bodies, so notes, phone numbers and messages stay out of the log.
 *
 * (Calls refused by Spring Security before reaching here, e.g. a customer
 * trying an admin URL, are answered 403 and not stored.)
 */
@Configuration
public class AdminAuditInterceptor implements HandlerInterceptor, WebMvcConfigurer {

	private final AuditLog audit;

	public AdminAuditInterceptor(AuditLog audit) {
		this.audit = audit;
	}

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(this).addPathPatterns("/api/v1/admin/**").order(0); // before the two-step check, so refused calls are recorded too
	}

	@Override
	@SuppressWarnings("unchecked")
	public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		String actor = auth != null && auth.getPrincipal() instanceof AppUserDetails user ? user.id() : null;
		Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
		Map<String, String> ids = (Map<String, String>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
		Map<String, String> details = new LinkedHashMap<>();
		details.put("status", String.valueOf(ex != null && response.getStatus() < 400 ? 500 : response.getStatus()));
		if (request.getQueryString() != null) details.put("query", request.getQueryString().length() > 200 ? request.getQueryString().substring(0, 200) : request.getQueryString());
		audit.record(actor, "admin.request", request.getMethod() + " " + (pattern == null ? request.getRequestURI() : pattern),
				ids == null || ids.isEmpty() ? null : String.join(",", ids.values()), details);
	}
}
