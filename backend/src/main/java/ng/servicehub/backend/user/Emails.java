package ng.servicehub.backend.user;

import java.util.Locale;

/** One rule for comparing emails everywhere: trimmed and lower-case. */
public final class Emails {

	private Emails() {
	}

	public static String normalize(String email) {
		return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
	}
}
