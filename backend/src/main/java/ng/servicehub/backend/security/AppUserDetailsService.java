package ng.servicehub.backend.security;

import ng.servicehub.backend.user.Emails;
import ng.servicehub.backend.user.UserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** Looks an account up by email for Spring Security's password check. */
@Service
public class AppUserDetailsService implements UserDetailsService {

	private final UserRepository users;

	public AppUserDetailsService(UserRepository users) {
		this.users = users;
	}

	@Override
	public UserDetails loadUserByUsername(String email) {
		return users.findByEmail(Emails.normalize(email))
				.map(AppUserDetails::new)
				.orElseThrow(() -> new UsernameNotFoundException("No account for this email"));
	}
}
