package ng.servicehub.backend.catalog;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/categories")
public class CategoryController {

	public record CategoryResponse(String slug, String name, String groupId, String groupLabel) {
	}

	private final CategoryService categories;

	public CategoryController(CategoryService categories) {
		this.categories = categories;
	}

	/** Public: the categories customers can search and artisans can offer. */
	@GetMapping
	public List<CategoryResponse> enabled() {
		return categories.enabled().stream()
				.map(c -> new CategoryResponse(c.slug(), c.name(), c.groupId(), c.groupLabel()))
				.toList();
	}
}
