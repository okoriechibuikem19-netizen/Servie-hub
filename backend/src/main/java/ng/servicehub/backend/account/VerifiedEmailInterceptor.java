package ng.servicehub.backend.account;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import ng.servicehub.backend.security.AppUserDetails;
import ng.servicehub.backend.user.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Before we rely on someone's email (to tell them about replies, payments and
 * refunds), they must have confirmed it: sending a request and creating an
 * artisan profile need a verified email when app.security.require-verified-email
 * is on (always in production). Answer: 403 EMAIL_NOT_VERIFIED.
 */
@Configuration
public class VerifiedEmailInterceptor implements HandlerInterceptor, WebMvcConfigurer {

	private final MongoTemplate mongo;
	private final boolean required;

	public VerifiedEmailInterceptor(MongoTemplate mongo, @Value("${app.security.require-verified-email:true}") boolean required) {
		this.mongo = mongo;
		this.required = required;
	}

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(this).addPathPatterns("/api/v1/requests", "/api/v1/providers").order(20);
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		if (!required || !"POST".equals(request.getMethod())) return true;
		var auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth == null || !(auth.getPrincipal() instanceof AppUserDetails me)) return true;
		User user = mongo.findById(me.id(), User.class);
		if (user != null && user.getEmailVerifiedAt() == null) {
			throw new ApiException(ErrorCode.EMAIL_NOT_VERIFIED, "Please confirm your email first. We sent you a link; you can ask for a new one.");
		}
		return true;
	}
}
