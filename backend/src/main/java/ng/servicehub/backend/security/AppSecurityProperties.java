package ng.servicehub.backend.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param cookieSecure send the session and CSRF cookies only over HTTPS. Keep
 *                     true in production; the "local" profile turns it off
 *                     for http://localhost development.
 */
@ConfigurationProperties("app.security")
public record AppSecurityProperties(@DefaultValue("true") boolean cookieSecure) {
}
