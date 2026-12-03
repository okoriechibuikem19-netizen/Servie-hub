package ng.servicehub.backend.provider;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * An artisan's profile in the {@code provider_profiles} collection.
 *
 * Owned by one account ({@code ownerAccountId}); only that account may edit or
 * publish it. Seeded demo profiles have no owner. The private phone number is
 * stored here but never put into a public response.
 *
 * Money is stored in kobo as whole numbers (₦1 = 100 kobo), never as a decimal.
 */
@Document("provider_profiles")
public class ProviderProfile {

	public static final List<String> AVAILABILITY = List.of("Available today", "Available this week", "Weekdays", "Weekends", "By appointment");

	/** One priced service, e.g. "Leak repair, from ₦7,000". priceKobo is null for "quote on request". */
	public record ServiceListing(String id, String category, String name, String description, String pricingType, Long priceKobo, Map<String, String> details) {
	}

	/** A work photo shown on the profile (the image itself is in work_images). */
	public record WorkItem(String imageId, String caption) {
	}

	/** Set only by an ADMIN after real checks. Artisans can never change this. */
	public record Verification(boolean idChecked, boolean guarantorChecked, boolean referencesChecked, String note, String verifiedBy, Instant verifiedAt) {
		public static Verification none() {
			return new Verification(false, false, false, null, null, null);
		}
	}

	@Id
	private String id;
	private String ownerAccountId;
	private String displayName;
	private String primaryCategory;
	private List<String> categories = new ArrayList<>();
	private String bio;
	private int experienceYears;
	private String state = "Lagos";
	private String baseArea;
	private List<String> serviceAreas = new ArrayList<>();
	private String availability = "Available this week";
	private List<ServiceListing> services = new ArrayList<>();
	private List<WorkItem> work = new ArrayList<>();
	private String contactPhone;
	private boolean published;
	private Instant publishedAt;
	private Verification verification = Verification.none();
	private boolean demo;
	private Double ratingAverage;
	private int reviewCount;
	private int jobsCompleted;

	// Derived fields kept in the document so search can filter and sort with indexes.
	private List<String> areaKeys = new ArrayList<>();
	private boolean availableNow;
	private Long minPriceKobo;
	private long sortPriceKobo = Long.MAX_VALUE;

	@CreatedDate
	private Instant createdAt;
	@LastModifiedDate
	private Instant updatedAt;
	@Version
	private Long version;

	/** Recalculates the derived search fields. Call after every change. */
	public void recompute() {
		LinkedHashSet<String> keys = new LinkedHashSet<>();
		if (baseArea != null) keys.add(areaKey(baseArea));
		serviceAreas.forEach(area -> keys.add(areaKey(area)));
		keys.remove("");
		areaKeys = new ArrayList<>(keys);
		availableNow = "Available today".equals(availability) || "Available this week".equals(availability);
		minPriceKobo = services.stream().filter(s -> !"quote".equals(s.pricingType()) && s.priceKobo() != null && s.priceKobo() > 0)
				.map(ServiceListing::priceKobo).min(Long::compare).orElse(null);
		sortPriceKobo = minPriceKobo == null ? Long.MAX_VALUE : minPriceKobo;
		if (!categories.contains(primaryCategory) && primaryCategory != null) categories.add(0, primaryCategory);
	}

	public static String areaKey(String area) {
		return area == null ? "" : area.trim().toLowerCase(Locale.ROOT);
	}

	public boolean isOwnedBy(String accountId) {
		return ownerAccountId != null && Objects.equals(ownerAccountId, accountId);
	}

	// --- getters and setters -------------------------------------------------
	public String getId() { return id; }
	public void setId(String id) { this.id = id; }
	public String getOwnerAccountId() { return ownerAccountId; }
	public void setOwnerAccountId(String ownerAccountId) { this.ownerAccountId = ownerAccountId; }
	public String getDisplayName() { return displayName; }
	public void setDisplayName(String displayName) { this.displayName = displayName; }
	public String getPrimaryCategory() { return primaryCategory; }
	public void setPrimaryCategory(String primaryCategory) { this.primaryCategory = primaryCategory; }
	public List<String> getCategories() { return categories; }
	public void setCategories(List<String> categories) { this.categories = new ArrayList<>(categories); }
	public String getBio() { return bio; }
	public void setBio(String bio) { this.bio = bio; }
	public int getExperienceYears() { return experienceYears; }
	public void setExperienceYears(int experienceYears) { this.experienceYears = experienceYears; }
	public String getState() { return state; }
	public void setState(String state) { this.state = state; }
	public String getBaseArea() { return baseArea; }
	public void setBaseArea(String baseArea) { this.baseArea = baseArea; }
	public List<String> getServiceAreas() { return serviceAreas; }
	public void setServiceAreas(List<String> serviceAreas) { this.serviceAreas = new ArrayList<>(serviceAreas); }
	public String getAvailability() { return availability; }
	public void setAvailability(String availability) { this.availability = availability; }
	public List<ServiceListing> getServices() { return services; }
	public void setServices(List<ServiceListing> services) { this.services = new ArrayList<>(services); }
	public List<WorkItem> getWork() { return work; }
	public void setWork(List<WorkItem> work) { this.work = new ArrayList<>(work); }
	public String getContactPhone() { return contactPhone; }
	public void setContactPhone(String contactPhone) { this.contactPhone = contactPhone; }
	public boolean isPublished() { return published; }
	public void setPublished(boolean published) { this.published = published; if (published && publishedAt == null) publishedAt = Instant.now(); }
	public Instant getPublishedAt() { return publishedAt; }
	public Verification getVerification() { return verification == null ? Verification.none() : verification; }
	public void setVerification(Verification verification) { this.verification = verification; }
	public boolean isDemo() { return demo; }
	public void setDemo(boolean demo) { this.demo = demo; }
	public Double getRatingAverage() { return ratingAverage; }
	public int getReviewCount() { return reviewCount; }
	public int getJobsCompleted() { return jobsCompleted; }
	public boolean isAvailableNow() { return availableNow; }
	public Long getMinPriceKobo() { return minPriceKobo; }
	public Instant getCreatedAt() { return createdAt; }
}
