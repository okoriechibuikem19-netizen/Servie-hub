package ng.servicehub.backend.user;

/**
 * What an account is allowed to do.
 * <ul>
 *   <li>CUSTOMER: every account. Registering always gives this role and nothing else.</li>
 *   <li>ADMIN: runs the marketplace. Never self-assigned; granted only by another
 *       admin or directly in the database.</li>
 * </ul>
 *
 * There is deliberately no ARTISAN or TECHNICIAN role. Being an artisan comes
 * from owning a provider profile (to be added), so one account can both request
 * services and offer them, and ownership checks happen on the profile itself.
 */
public enum Role {
	CUSTOMER, ADMIN;

	/** The Spring Security authority name, e.g. ROLE_CUSTOMER. */
	public String authority() {
		return "ROLE_" + name();
	}
}
