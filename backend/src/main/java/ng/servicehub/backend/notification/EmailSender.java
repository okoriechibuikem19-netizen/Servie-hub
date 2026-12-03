package ng.servicehub.backend.notification;

/**
 * Sends one email. Two implementations, chosen by MAIL_MODE (see MailConfig):
 * log (default, for development: nothing leaves the machine) and smtp.
 */
public interface EmailSender {

	record EmailMessage(String to, String subject, String body) {
	}

	/** Throws if the email could not be handed to the mail server; the dispatcher retries. */
	void send(EmailMessage message);
}
