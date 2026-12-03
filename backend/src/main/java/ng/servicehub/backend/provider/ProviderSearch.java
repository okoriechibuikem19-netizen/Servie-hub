package ng.servicehub.backend.provider;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import ng.servicehub.backend.catalog.CategoryService;
import ng.servicehub.backend.provider.ProviderDtos.PageResponse;
import ng.servicehub.backend.provider.ProviderDtos.PublicProfile;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

/**
 * Public search. Always limited to published profiles in enabled categories;
 * the filters only narrow that set further. Sort keys are a fixed list (never
 * passed straight from the URL), and text search is escaped.
 */
@Component
public class ProviderSearch {

	public static final int MAX_PAGE_SIZE = 50;

	public record Params(String category, String state, String area, Long maxPriceKobo, boolean available, String sort, String q, int page, int size) {
	}

	private final MongoTemplate mongo;
	private final CategoryService categories;

	public ProviderSearch(MongoTemplate mongo, CategoryService categories) {
		this.mongo = mongo;
		this.categories = categories;
	}

	public PageResponse<PublicProfile> search(Params p) {
		Set<String> enabled = categories.enabledNames();
		List<Criteria> rules = new ArrayList<>();
		rules.add(Criteria.where("published").is(true));
		if (p.category() != null && !p.category().isBlank()) {
			// A disabled category simply matches nothing.
			rules.add(Criteria.where("categories").is(enabled.contains(p.category()) ? p.category() : "\u0000none"));
		}
		else {
			rules.add(Criteria.where("categories").in(enabled));
		}
		if (p.state() != null && !p.state().isBlank()) rules.add(Criteria.where("state").is(p.state().trim()));
		if (p.area() != null && !p.area().isBlank()) rules.add(Criteria.where("areaKeys").is(ProviderProfile.areaKey(p.area())));
		if (p.maxPriceKobo() != null) rules.add(Criteria.where("minPriceKobo").ne(null).lte(p.maxPriceKobo()));
		if (p.available()) rules.add(Criteria.where("availableNow").is(true));
		if (p.q() != null && !p.q().isBlank()) {
			Pattern text = Pattern.compile(Pattern.quote(p.q().trim().substring(0, Math.min(60, p.q().trim().length()))), Pattern.CASE_INSENSITIVE);
			rules.add(new Criteria().orOperator(Criteria.where("displayName").regex(text), Criteria.where("bio").regex(text),
					Criteria.where("services.name").regex(text), Criteria.where("services.description").regex(text), Criteria.where("areaKeys").regex(text)));
		}

		int size = Math.max(1, Math.min(MAX_PAGE_SIZE, p.size()));
		int page = Math.max(0, p.page());
		Query query = new Query(new Criteria().andOperator(rules));
		long total = mongo.count(query, ProviderProfile.class);
		query.with(sort(p.sort())).skip((long) page * size).limit(size);
		List<PublicProfile> items = mongo.find(query, ProviderProfile.class).stream().map(PublicProfile::from).toList();
		return new PageResponse<>(items, page, size, total);
	}

	private static Sort sort(String sort) {
		return switch (sort == null ? "" : sort) {
			case "price" -> Sort.by(Sort.Order.asc("sortPriceKobo"), Sort.Order.asc("displayName"));
			case "rating" -> Sort.by(Sort.Order.desc("ratingAverage"), Sort.Order.desc("reviewCount"), Sort.Order.asc("displayName"));
			default -> Sort.by(Sort.Order.desc("availableNow"), Sort.Order.desc("ratingAverage"), Sort.Order.asc("displayName"));
		};
	}
}
