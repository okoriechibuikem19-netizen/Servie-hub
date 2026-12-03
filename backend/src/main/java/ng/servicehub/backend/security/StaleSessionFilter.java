package ng.servicehub.backend.security;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Ends any login session that started before the account's password was last
 * changed (users.credentialsChangedAt).
 *
 * Deleting the sessions alone is not enough: a request that is already
 * running (even the reset request itself, from a browser that is still logged
 * in) saves its session back when it finishes. Comparing the session's start
 * time with the password change catches every such copy, on every request.
 * Registered in SecurityConfig right after the session's login is loaded.
 */
public class StaleSessionFilter extends OncePerRequestFilter {

	private final MongoTemplate mongo;

	public StaleSessionFilter(MongoTemplate mongo) {
		this.mongo = mongo;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
		var auth = SecurityContextHolder.getContext().getAuthentication();
		HttpSession session = request.getSession(false);
		if (session != null && auth != null && auth.getPrincipal() instanceof AppUserDetails me) {
			Query byId = Query.query(Criteria.where("_id").is(me.id()));
			byId.fields().include("credentialsChangedAt");
			Document user = mongo.findOne(byId, Document.class, "users");
			java.util.Date changed = user == null ? null : user.getDate("credentialsChangedAt");
			if (user == null || (changed != null && session.getCreationTime() < changed.toInstant().toEpochMilli())) {
				session.invalidate();
				SecurityContextHolder.clearContext(); // the request continues as "not logged in" → 401 where needed
			}
		}
		chain.doFilter(request, response);
	}

}
