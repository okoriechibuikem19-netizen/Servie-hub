package ng.servicehub.backend.user;

import java.nio.charset.StandardCharsets;
import java.util.Set;

import ng.servicehub.backend.auth.AuthDtos.RegisterRequest;
import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class RegistrationService {

	private static final int BCRYPT_MAX_BYTES = 72;

	private final UserRepository users;
	private final PasswordEncoder passwordEncoder;

	public RegistrationService(UserRepository users, PasswordEncoder passwordEncoder) {
		this.users = users;
		this.passwordEncoder = passwordEncoder;
	}

	/** Creates a CUSTOMER account. Roles are never taken from the request. */
	public User registerCustomer(RegisterRequest request) {
		// 72 characters can still be more than 72 bytes (e.g. accented letters), so check bytes too.
		if (request.password().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
			throw ApiException.field("password", "Use a shorter password (at most 72 bytes).");
		}
		String email = Emails.normalize(request.email());
		User user = new User(email, request.fullName().trim(), passwordEncoder.encode(request.password()), Set.of(Role.CUSTOMER), request.intent());
		try {
			// No "check then insert": the unique index decides, which is safe even
			// if the same email registers twice at the same instant.
			return users.insert(user);
		}
		catch (DuplicateKeyException ex) {
			throw new ApiException(ErrorCode.EMAIL_TAKEN, "An account with this email already exists. Log in instead.");
		}
	}
}
