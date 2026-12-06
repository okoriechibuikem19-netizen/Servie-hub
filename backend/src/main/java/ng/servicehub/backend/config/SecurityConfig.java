package ng.servicehub.backend.config;

import java.time.Duration;
import java.util.List;

import ng.servicehub.backend.security.AppSecurityProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.config.Customizer;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import ng.servicehub.backend.security.AppUserDetailsService;
import ng.servicehub.backend.security.JsonSecurityErrorHandlers;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionFixationProtectionStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

/**
 * Who may call what, and how logins, sessions and CSRF work.
 *
 * <pre>
 *  Browser                         API
 *  GET  /api/v1/auth/csrf   ─────▶ sets XSRF-TOKEN cookie (readable by JS)
 *  POST /api/v1/auth/login  ─────▶ header X-XSRF-TOKEN must match the cookie
 *       + X-XSRF-TOKEN             new session id, new CSRF token, SESSION cookie (HttpOnly)
 *  GET  /api/v1/me          ─────▶ SESSION cookie identifies the user
 * </pre>
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

	public static final String SESSION_COOKIE = "SESSION";

	/**
	 * BCrypt, wrapped so stored hashes look like "{bcrypt}$2a$10$...". The prefix
	 * lets us move to a stronger algorithm later without breaking old passwords.
	 */
	@Bean
	PasswordEncoder passwordEncoder() {
		return PasswordEncoderFactories.createDelegatingPasswordEncoder();
	}

	/** CSRF token in a cookie the frontend can read (but other sites cannot). */
	@Bean
	CsrfTokenRepository csrfTokenRepository(AppSecurityProperties props) {
		CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
		repository.setCookieCustomizer(cookie -> cookie.path("/").sameSite("Lax").secure(props.cookieSecure()));
		return repository;
	}

	/** Keeps the logged-in user in the HTTP session (which Spring Session stores in MongoDB). */
	@Bean
	SecurityContextRepository securityContextRepository() {
		return new HttpSessionSecurityContextRepository();
	}

	/**
	 * Runs at login (session fixation protection): if a session already
	 * exists, it is deleted from MongoDB and a brand-new one is created.
	 * Only renaming the id (changeSessionId) was not enough: the tests showed
	 * the old id could still be used with this session store.
	 * Nothing from the pre-login session is carried over.
	 */
	@Bean
	SessionAuthenticationStrategy sessionAuthenticationStrategy() {
		SessionFixationProtectionStrategy strategy = new SessionFixationProtectionStrategy();
		strategy.setMigrateSessionAttributes(false);
		return strategy;
	}

	/**
	 * Checks email and password. DaoAuthenticationProvider also hashes a dummy
	 * password when the email does not exist, so response times do not reveal
	 * which emails are registered.
	 */
	@Bean
	AuthenticationManager authenticationManager(AppUserDetailsService userDetailsService, PasswordEncoder passwordEncoder) {
		DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
		provider.setPasswordEncoder(passwordEncoder);
		return new ProviderManager(provider);
	}

	/**
	 * CORS: which OTHER websites may call this API from a browser with cookies.
	 * Normally none is needed: Vercel forwards /api/* so the browser sees one
	 * site. Only the exact origins in ALLOWED_ORIGINS (default: PUBLIC_URL) are
	 * accepted, never "*", so a stranger's page cannot read logged-in responses.
	 */
	@Bean
	CorsConfigurationSource corsConfigurationSource(@Value("${app.cors.allowed-origins:${app.public-url}}") List<String> origins) {
		CorsConfiguration config = new CorsConfiguration();
		config.setAllowedOrigins(origins.stream().map(String::trim).filter(o -> !o.isEmpty() && !o.contains("*"))
				.map(o -> o.endsWith("/") ? o.substring(0, o.length() - 1) : o).toList());
		config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE"));
		config.setAllowedHeaders(List.of("Content-Type", "Accept", "X-XSRF-TOKEN", "Idempotency-Key"));
		config.setAllowCredentials(true);
		config.setMaxAge(Duration.ofHours(1));
		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/api/**", config);
		return source;
	}

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, CsrfTokenRepository csrfTokenRepository,
			SecurityContextRepository securityContextRepository, JsonSecurityErrorHandlers errors,
			org.springframework.data.mongodb.core.MongoTemplate mongo) throws Exception {
		http
			// Logins that started before the last password change are ended (see StaleSessionFilter).
			.addFilterAfter(new ng.servicehub.backend.security.StaleSessionFilter(mongo),
					org.springframework.security.web.context.SecurityContextHolderFilter.class)
			.cors(Customizer.withDefaults())
			.authorizeHttpRequests(auth -> auth
				.requestMatchers(HttpMethod.GET, "/api/v1/auth/csrf").permitAll()
				.requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login", "/api/v1/auth/password-reset",
						"/api/v1/auth/reset-password", "/api/v1/auth/verify-email").permitAll()
				// Render's health check: Spring Boot Actuator, moved to /health in application.yml.
				.requestMatchers(HttpMethod.GET, "/health").permitAll()
				// Public catalogue: categories, published profiles and their images (filtered in the services).
				.requestMatchers(HttpMethod.GET, "/api/v1/categories", "/api/v1/providers", "/api/v1/providers/*", "/api/v1/work-images/*", "/api/v1/connection-fee", "/api/v1/providers/*/reviews").permitAll()
				// Payment provider webhooks: no session; the signature is checked instead (PaymentController).
				.requestMatchers(HttpMethod.POST, "/api/v1/payments/webhook").permitAll()
				// Contact us: anyone (CSRF still applies; rate-limited in ContactController).
				.requestMatchers(HttpMethod.POST, "/api/v1/contact").permitAll()
				.requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
				.requestMatchers("/error").permitAll()
				.anyRequest().authenticated())
			.csrf(csrf -> csrf
				.csrfTokenRepository(csrfTokenRepository)
				// Plain handler: the header must equal the cookie value, which is what the frontend sends.
				.csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
				// The only path without CSRF: browsers never call it, and an unsigned request is rejected.
				.ignoringRequestMatchers("/api/v1/payments/webhook"))
			.securityContext(context -> context.securityContextRepository(securityContextRepository))
			// API responses are data, never pages: forbid scripts, framing and referrer leaks.
			// (HSTS, nosniff and no-cache are Spring Security defaults; HSTS is sent over HTTPS.)
			.headers(headers -> headers
				.contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'"))
				.referrerPolicy(referrer -> referrer.policy(org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER)))
			.sessionManagement(session -> session.sessionFixation(fixation -> fixation.newSession()))
			// An API never redirects to a saved page after login, so don't store requests in the session.
			.requestCache(cache -> cache.disable())
			.formLogin(form -> form.disable())
			.httpBasic(basic -> basic.disable())
			.logout(logout -> logout
				.logoutUrl("/api/v1/auth/logout")
				.invalidateHttpSession(true)
				.clearAuthentication(true)
				.deleteCookies(SESSION_COOKIE)
				.logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
			.exceptionHandling(handling -> handling
				.authenticationEntryPoint(errors)
				.accessDeniedHandler(errors));
		return http.build();
	}
}
