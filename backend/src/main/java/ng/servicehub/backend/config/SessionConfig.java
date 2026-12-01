package ng.servicehub.backend.config;

import ng.servicehub.backend.security.AppSecurityProperties;
import org.mongodb.spring.session.config.annotation.web.http.EnableMongoHttpSession;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.DefaultCookieSerializer;

/**
 * Server-side sessions stored in the MongoDB "sessions" collection.
 *
 * The browser only holds a random session id in an HttpOnly cookie (JavaScript
 * cannot read it). Because sessions live in the database, logins survive a
 * server restart and work across several servers. A session expires after 7
 * days without activity; MongoDB deletes expired ones automatically.
 */
@Configuration
@EnableMongoHttpSession(collectionName = "sessions", maxInactiveIntervalInSeconds = 7 * 24 * 60 * 60)
public class SessionConfig {

	@Bean
	CookieSerializer cookieSerializer(AppSecurityProperties props) {
		DefaultCookieSerializer serializer = new DefaultCookieSerializer();
		serializer.setCookieName(SecurityConfig.SESSION_COOKIE);
		serializer.setCookiePath("/");
		serializer.setUseHttpOnlyCookie(true);
		serializer.setSameSite("Lax");
		serializer.setUseSecureCookie(props.cookieSecure());
		return serializer;
	}
}
