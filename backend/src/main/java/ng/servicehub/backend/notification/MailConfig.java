package ng.servicehub.backend.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Picks how emails go out, from the MAIL_MODE environment variable:
 * <ul>
 *   <li>{@code log} (default): the email is written to the server log only.
 *       Safe for development; no mail server needed.</li>
 *   <li>{@code smtp}: sent through the server in SPRING_MAIL_HOST, SPRING_MAIL_PORT,
 *       SPRING_MAIL_USERNAME and SPRING_MAIL_PASSWORD (Spring Boot reads these itself).</li>
 * </ul>
 */
@Configuration
@EnableScheduling
class MailConfig {

	@Bean
	@ConditionalOnProperty(name = "app.mail.mode", havingValue = "smtp")
	EmailSender smtpEmailSender(JavaMailSender mailSender, @Value("${app.mail.from}") String from) {
		return message -> {
			SimpleMailMessage mail = new SimpleMailMessage();
			mail.setFrom(from);
			mail.setTo(message.to());
			mail.setSubject(message.subject());
			mail.setText(message.body());
			mailSender.send(mail);
		};
	}

	@Bean
	@ConditionalOnProperty(name = "app.mail.mode", havingValue = "log", matchIfMissing = true)
	EmailSender logEmailSender() {
		Logger log = LoggerFactory.getLogger("ng.servicehub.backend.notification.EMAIL");
		// The address is masked: logs should not collect people's emails.
		return message -> log.info("Email (log only, not sent) to {}: {}\n{}", mask(message.to()), message.subject(), message.body());
	}

	static String mask(String email) {
		int at = email == null ? -1 : email.indexOf('@');
		return at < 1 ? "***" : email.charAt(0) + "***" + email.substring(at);
	}
}
