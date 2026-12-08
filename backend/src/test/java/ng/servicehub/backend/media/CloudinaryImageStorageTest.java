package ng.servicehub.backend.media;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** No network: checks the private-image setup without a Cloudinary account. */
class CloudinaryImageStorageTest {

	private final CloudinaryImageStorage storage = new CloudinaryImageStorage("cloudinary://123:fake-secret@demo-cloud", "servicehub/work-images");

	@Test
	void imagesAreFetchedWithASignedAuthenticatedUrl() {
		String url = storage.signedUrl("0b6f9c1e-1111-2222-3333-444455556666", "jpg");
		assertThat(url).startsWith("https://res.cloudinary.com/demo-cloud/image/authenticated/s--")
				.endsWith("/servicehub/work-images/0b6f9c1e-1111-2222-3333-444455556666.jpg")
				.doesNotContain("fake-secret");
	}

	@Test
	void keysThatWeDidNotCreateAreIgnored() {
		assertThat(storage.load("../../etc/passwd")).isEmpty();
		assertThat(storage.load(null)).isEmpty();
		storage.delete("not-a-key.exe"); // no call, no error
	}

	@Test
	void aMissingAccountStopsStartup() {
		assertThatThrownBy(() -> new CloudinaryImageStorage("", "x")).hasMessageContaining("CLOUDINARY_URL");
	}

	@Test
	void spacesPastedIntoTheUrlAreIgnored() {
		CloudinaryImageStorage pasted = new CloudinaryImageStorage(" cloudinary://123: fake-secret@demo-cloud\n", "x");
		assertThat(pasted.signedUrl("0b6f9c1e-1111-2222-3333-444455556666", "jpg")).contains("/demo-cloud/");
	}

	@Test
	void aBrokenUrlStopsStartupWithoutPrintingTheSecret() {
		assertThatThrownBy(() -> new CloudinaryImageStorage("cloudinary://123:fake^secret@demo-cloud", "x"))
				.hasMessageContaining("CLOUDINARY_URL")
				.hasNoCause()
				.message().doesNotContain("fake");
	}
}
