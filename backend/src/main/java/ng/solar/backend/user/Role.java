package ng.solar.backend.user;

/**
 * What an account is allowed to do.
 * <ul>
 *   <li>CUSTOMER: books check-ups. The only role anyone can give themselves, by registering.</li>
 *   <li>TECHNICIAN: receives and handles requests. Granted by an admin after vetting.</li>
 *   <li>ADMIN: runs the service. Granted only by another admin or directly in the database.</li>
 * </ul>
 */
public enum Role {
	CUSTOMER, TECHNICIAN, ADMIN;

	/** The Spring Security authority name, e.g. ROLE_CUSTOMER. */
	public String authority() {
		return "ROLE_" + name();
	}
}
