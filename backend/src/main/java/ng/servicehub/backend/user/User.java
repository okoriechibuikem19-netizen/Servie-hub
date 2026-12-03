package ng.servicehub.backend.user;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * An account in the {@code users} collection.
 *
 * {@code email} is always stored lower-case and trimmed, and has a unique
 * index (see the V001 migration), so two accounts can never share an email
 * even if two registrations arrive at the same moment.
 */
@Document("users")
public class User {

	@Id
	private String id;
	private String email;
	private String fullName;
	private String passwordHash;
	private Set<Role> roles = EnumSet.noneOf(Role.class);
	private boolean enabled = true;
	/** "customer" or "provider": onboarding preference chosen at sign-up. Never a permission. */
	private String intent = "customer";
	/** When the person confirmed their email (link in the verification email); null until then. */
	private Instant emailVerifiedAt;
	/** Last password change; login sessions that started earlier are ended (StaleSessionFilter). */
	private Instant credentialsChangedAt;
	@CreatedDate
	private Instant createdAt;
	@LastModifiedDate
	private Instant updatedAt;
	@Version
	private Long version;

	protected User() {
	}

	public User(String email, String fullName, String passwordHash, Set<Role> roles, String intent) {
		this(email, fullName, passwordHash, roles);
		this.intent = intent;
	}

	public User(String email, String fullName, String passwordHash, Set<Role> roles) {
		this.email = email;
		this.fullName = fullName;
		this.passwordHash = passwordHash;
		this.roles = roles.isEmpty() ? EnumSet.noneOf(Role.class) : EnumSet.copyOf(roles);
	}

	public String getId() {
		return id;
	}

	public String getEmail() {
		return email;
	}

	public String getFullName() {
		return fullName;
	}

	public String getPasswordHash() {
		return passwordHash;
	}

	public Set<Role> getRoles() {
		return Set.copyOf(roles);
	}

	public String getIntent() {
		return intent == null ? "customer" : intent;
	}

	public boolean isEnabled() {
		return enabled;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getEmailVerifiedAt() {
		return emailVerifiedAt;
	}
}
