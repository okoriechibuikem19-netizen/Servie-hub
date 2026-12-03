package ng.servicehub.backend.provider;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Adds the 12 fictional demo artisans when app.demo-data.enabled=true (the
 * "local" profile). They keep their frontend ids (p-emeka, ...), have no owner
 * account and are marked demo. Already-present demo profiles are left as they
 * are. Never enable this in production.
 */
@Component
@ConditionalOnProperty(name = "app.demo-data.enabled", havingValue = "true")
public class DemoDataSeeder implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

	record DemoService(String id, String category, String name, String description, String pricingType, Long priceKobo, Map<String, String> details) {
	}

	record DemoProvider(String id, String displayName, String primaryCategory, List<String> categories, String bio, int experienceYears,
			String state, String baseArea, List<String> serviceAreas, String availability, List<DemoService> services) {
	}

	private final ProviderRepository providers;
	private final JsonMapper json;
	private final Clock clock;

	public DemoDataSeeder(ProviderRepository providers, JsonMapper json, Clock clock) {
		this.providers = providers;
		this.json = json;
		this.clock = clock;
	}

	@Override
	public void run(ApplicationArguments args) {
		int added = 0;
		for (DemoProvider demo : load()) {
			if (providers.existsById(demo.id())) continue;
			ProviderProfile p = new ProviderProfile();
			p.setId(demo.id());
			p.setDemo(true);
			p.setDisplayName(demo.displayName());
			p.setPrimaryCategory(demo.primaryCategory());
			p.setCategories(demo.categories());
			p.setBio(demo.bio());
			p.setExperienceYears(demo.experienceYears());
			p.setState(demo.state());
			p.setBaseArea(demo.baseArea());
			p.setServiceAreas(demo.serviceAreas());
			p.setAvailability(demo.availability());
			p.setServices(demo.services().stream().map(s -> new ProviderProfile.ServiceListing(s.id(), s.category(), s.name(), s.description(),
					s.pricingType(), s.priceKobo(), s.details() == null ? Map.of() : s.details())).toList());
			// Fictional listings only: shown as checked so the demo looks like the real product.
			p.setVerification(new ProviderProfile.Verification(true, true, false, "Demo listing (fictional)", "demo-seed", clock.instant()));
			p.setPublished(true);
			p.recompute();
			providers.save(p);
			added++;
		}
		if (added > 0) log.info("Added {} demo artisan profiles", added);
	}

	private List<DemoProvider> load() {
		try (InputStream in = new ClassPathResource("demo/providers.json").getInputStream()) {
			return json.readValue(in, new TypeReference<List<DemoProvider>>() { });
		}
		catch (IOException ex) {
			throw new UncheckedIOException("demo/providers.json is missing or invalid", ex);
		}
	}
}
