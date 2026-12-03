package ng.servicehub.backend.auth;

import java.time.Duration;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import ng.servicehub.backend.auth.AuthDtos.CsrfResponse;
import ng.servicehub.backend.auth.AuthDtos.LoginRequest;
import ng.servicehub.backend.auth.AuthDtos.RegisterRequest;
import ng.servicehub.backend.auth.AuthDtos.UserResponse;
import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import ng.servicehub.backend.security.AppUserDetails;
import ng.servicehub.backend.security.LoginRateLimiter;
import ng.servicehub.backend.user.RegistrationService;
import ng.servicehub.backend.user.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Registration, login and the CSRF token. Logout is handled by Spring
 * Security's logout filter at POST /api/v1/auth/logout (see SecurityConfig).
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

	private final RegistrationService registrationService;
	private final AuthenticationManager authenticationManager;
	private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
	private final SecurityContextRepository securityContextRepository;
	private final LoginRateLimiter rateLimiter;
	private final UserRepository users;
	private final CsrfTokenRepository csrfTokenRepository;
	private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();

	private final ng.servicehub.backend.account.AccountController accounts;

	public AuthController(RegistrationService registrationService, AuthenticationManager authenticationManager,
			SessionAuthenticationStrategy sessionAuthenticationStrategy, SecurityContextRepository securityContextRepository,
			LoginRateLimiter rateLimiter, UserRepository users, CsrfTokenRepository csrfTokenRepository,
			ng.servicehub.backend.account.AccountController accounts) {
		this.accounts = accounts;
		this.registrationService = registrationService;
		this.authenticationManager = authenticationManager;
		this.sessionAuthenticationStrategy = sessionAuthenticationStrategy;
		this.securityContextRepository = securityContextRepository;
		this.rateLimiter = rateLimiter;
		this.users = users;
		this.csrfTokenRepository = csrfTokenRepository;
	}

	/**
	 * Gives the frontend a CSRF token. Reading the token also sets the
	 * XSRF-TOKEN cookie. Call this once on app start, and again after login or
	 * logout (both replace the token).
	 */
	@GetMapping("/csrf")
	public CsrfResponse csrf(CsrfToken token) {
		return new CsrfResponse(token.getToken(), token.getHeaderName(), token.getParameterName());
	}

	/** Creates a CUSTOMER account. Does not log in; the client calls /login next. */
	@PostMapping("/register")
	@ResponseStatus(HttpStatus.CREATED)
	public UserResponse register(@Valid @RequestBody RegisterRequest request) {
		var user = registrationService.registerCustomer(request);
		accounts.sendVerification(user); // "Confirm your email" link; sending problems never fail sign-up
		return UserResponse.from(user);
	}

	@PostMapping("/login")
	public UserResponse login(@Valid @RequestBody LoginRequest body, HttpServletRequest request,
			HttpServletResponse response) {
		String ip = request.getRemoteAddr();

		// 1. Refuse early if this email or IP has had too many recent attempts.
		Optional<Duration> wait = rateLimiter.blockedFor(ip, body.email());
		if (wait.isPresent()) {
			throw ApiException.tooManyAttempts(wait.get());
		}
		rateLimiter.recordAttempt(ip);

		// 2. Check the password. Same answer for "no such email" and "wrong password".
		Authentication authentication;
		try {
			authentication = authenticationManager.authenticate(
					UsernamePasswordAuthenticationToken.unauthenticated(body.email(), body.password()));
		}
		catch (AuthenticationException ex) {
			rateLimiter.recordFailure(body.email());
			throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "Check your email and password and try again.");
		}
		rateLimiter.recordSuccess(body.email());

		// 3. Throw away any pre-login session (session fixation) and issue a new CSRF token,
		//    so nothing an attacker planted before login is still valid afterwards.
		sessionAuthenticationStrategy.onAuthentication(authentication, request, response);
		CsrfToken freshToken = csrfTokenRepository.generateToken(request);
		csrfTokenRepository.saveToken(freshToken, request, response);
		request.setAttribute(CsrfToken.class.getName(), freshToken);
		request.setAttribute(freshToken.getParameterName(), freshToken);

		// 4. Store the logged-in user in the session (saved to MongoDB by Spring Session).
		SecurityContext context = contextHolder.createEmptyContext();
		context.setAuthentication(authentication);
		contextHolder.setContext(context);
		securityContextRepository.saveContext(context, request, response);

		AppUserDetails principal = (AppUserDetails) authentication.getPrincipal();
		return users.findById(principal.id()).map(UserResponse::from)
				.orElseThrow(() -> new ApiException(ErrorCode.INVALID_CREDENTIALS, "Check your email and password and try again."));
	}
}
