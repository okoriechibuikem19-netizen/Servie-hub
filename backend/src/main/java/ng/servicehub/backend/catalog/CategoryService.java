package ng.servicehub.backend.catalog;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

@Service
public class CategoryService {

	private final CategoryRepository categories;

	public CategoryService(CategoryRepository categories) {
		this.categories = categories;
	}

	public List<Category> enabled() {
		return categories.findByEnabledTrueOrderBySortOrderAsc();
	}

	/** Names of enabled categories, e.g. "Electrician". Read per call so an admin change applies at once. */
	public Set<String> enabledNames() {
		return enabled().stream().map(Category::name).collect(Collectors.toSet());
	}

	public boolean isEnabled(String name) {
		return name != null && enabledNames().contains(name);
	}

	/** The enabled category with this name, if any. */
	public java.util.Optional<Category> enabledByName(String name) {
		return enabled().stream().filter(c -> c.name().equals(name)).findFirst();
	}
}
