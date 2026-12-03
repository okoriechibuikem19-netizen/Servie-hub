package ng.servicehub.backend.media;

import java.time.Duration;

import ng.servicehub.backend.security.AppUserDetails;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/work-images")
public class WorkImageController {

	public record UploadedImage(String id, String contentType, long sizeBytes) {
	}

	private final WorkImageService images;

	public WorkImageController(WorkImageService images) {
		this.images = images;
	}

	/** Logged-in users upload a work photo (multipart field "file"). */
	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	public UploadedImage upload(@RequestParam("file") MultipartFile file, @AuthenticationPrincipal AppUserDetails user) {
		WorkImage image = images.upload(file, user.id());
		return new UploadedImage(image.id(), image.contentType(), image.sizeBytes());
	}

	/** Public if on a published profile and not rejected; otherwise only the owner or staff. 404 when not visible. */
	@GetMapping("/{id}")
	public ResponseEntity<byte[]> get(@PathVariable String id, @AuthenticationPrincipal AppUserDetails user) {
		boolean staff = user != null && user.roles().contains(ng.servicehub.backend.user.Role.ADMIN);
		return images.loadVisible(id, user == null ? null : user.id(), staff)
				.map(img -> ResponseEntity.ok()
						.contentType(MediaType.parseMediaType(img.contentType()))
						.cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePrivate())
						.header("Content-Disposition", "inline")
						.body(img.bytes()))
				.orElseGet(() -> ResponseEntity.notFound().build());
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable String id, @AuthenticationPrincipal AppUserDetails user) {
		images.delete(id, user.id());
	}
}
