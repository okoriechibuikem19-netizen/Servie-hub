package ng.servicehub.backend.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import ng.servicehub.backend.security.AdminMfa.Enrollment;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Enforces staff two-step login on every /api/v1/admin/** call except the
 * /api/v1/admin/mfa endpoints used to set it up and enter the code.
 * (Runs after AdminAuditInterceptor, so refused calls are still recorded.)
 */
@Configuration
public class AdminMfaInterceptor implements HandlerInterceptor, WebMvcConfigurer {

	private final boolean required;
	private final MongoTemplate mongo;
	private final java.time.Clock clock;

	// Reads the setting itself rather than from the AdminMfa bean: that bean is
	// wrapped in a security proxy, and a field read through a proxy is always empty.
	public AdminMfaInterceptor(@org.springframework.beans.factory.annotation.Value("${app.security.admin-mfa-required:true}") boolean required,
			MongoTemplate mongo, java.time.Clock clock) {
		this.required = required;
		this.mongo = mongo;
		this.clock = clock;
	}

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(this).addPathPatterns("/api/v1/admin/**").excludePathPatterns("/api/v1/admin/mfa", "/api/v1/admin/mfa/**").order(10);
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		if (!required) return true;
		var auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth == null || !(auth.getPrincipal() instanceof AppUserDetails admin)) return true; // Spring Security already answered 401/403
		if (AdminMfa.verifiedInSession(request.getSession(false), clock)) return true;
		Enrollment e = mongo.findById(admin.id(), Enrollment.class);
		if (e == null || !e.enabled()) throw new ApiException(ErrorCode.MFA_SETUP_REQUIRED, "Set up two-step login to use the admin area.");
		throw new ApiException(ErrorCode.MFA_REQUIRED, "Enter the 6-digit code from your authenticator app.");
	}
}
