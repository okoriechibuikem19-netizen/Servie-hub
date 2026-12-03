package ng.servicehub.backend.provider;

import java.util.regex.Pattern;

import ng.servicehub.backend.error.ApiException;

/**
 * Keeps contact details out of public profile text. Customers must pay the
 * connection fee to get an artisan's number, so a bio like "call 0803..." or
 * "find me on Instagram @..." would bypass that. Such text is rejected when it
 * is saved, rather than hidden later.
 */
public final class ContactInfoGuard {

	private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.-]+");
	private static final Pattern PHONE = Pattern.compile("(?:\\+?\\d[\\s().-]*){8,}");
	private static final Pattern LINK = Pattern.compile("(?i)(?:https?://|www\\.|\\b[a-z0-9-]+\\.(?:com|ng|net|org|io|me|co)\\b)");
	private static final Pattern HANDLE = Pattern.compile("(?i)(?:^|\\s)@[a-z0-9_.]{2,}|\\b(?:whatsapp|instagram|facebook|telegram|tiktok|wa\\.me)\\b");

	private ContactInfoGuard() {
	}

	public static void check(String field, String text) {
		if (containsContact(text)) {
			throw ApiException.field(field, "Remove phone numbers, emails, links and social handles. Customers get your number after they connect.");
		}
	}

	/** True if the text looks like it contains a phone number, email, link or social handle. */
	public static boolean containsContact(String text) {
		if (text == null || text.isBlank()) return false;
		return EMAIL.matcher(text).find() || PHONE.matcher(text).find() || LINK.matcher(text).find() || HANDLE.matcher(text).find();
	}
}
