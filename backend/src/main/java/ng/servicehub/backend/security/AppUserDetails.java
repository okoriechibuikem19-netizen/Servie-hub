package ng.servicehub.backend.security;

import java.io.Serial;
import java.util.Collection;
import java.util.List;

import ng.servicehub.backend.user.Role;
import ng.servicehub.backend.user.User;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * The logged-in user as Spring Security sees it. This object is stored inside
 * the session document in MongoDB, so it is Serializable and holds only what
 * is needed: id, email, name and roles. The password hash is wiped after login
 * via {@link #eraseCredentials()}.
 */
public final class AppUserDetails implements UserDetails, CredentialsContainer {

	@Serial
	private static final long serialVersionUID = 1L;

	private final String id;
	private final String email;
	private final String fullName;
	private final List<Role> roles;
	private final boolean enabled;
	private String passwordHash;

	public AppUserDetails(User user) {
		this.id = user.getId();
		this.email = user.getEmail();
		this.fullName = user.getFullName();
		this.roles = user.getRoles().stream().sorted().toList();
		this.enabled = user.isEnabled();
		this.passwordHash = user.getPasswordHash();
	}

	public String id() {
		return id;
	}

	public String fullName() {
		return fullName;
	}

	public List<Role> roles() {
		return roles;
	}

	@Override
	public Collection<? extends GrantedAuthority> getAuthorities() {
		return roles.stream().map(role -> new SimpleGrantedAuthority(role.authority())).toList();
	}

	@Override
	public String getPassword() {
		return passwordHash;
	}

	@Override
	public String getUsername() {
		return email;
	}

	@Override
	public boolean isEnabled() {
		return enabled;
	}

	@Override
	public void eraseCredentials() {
		this.passwordHash = null;
	}
}
