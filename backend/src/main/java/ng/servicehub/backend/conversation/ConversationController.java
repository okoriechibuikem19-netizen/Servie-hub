package ng.servicehub.backend.conversation;

import java.util.List;

import jakarta.validation.constraints.Size;
import ng.servicehub.backend.conversation.ConversationService.Contact;
import ng.servicehub.backend.conversation.ConversationService.MessageView;
import ng.servicehub.backend.security.AppUserDetails;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Stage 5: contacts, chat and job progress for the paid pair only. */
@RestController
@RequestMapping("/api/v1/requests/{id}")
public class ConversationController {

	private final ConversationService conversations;

	public ConversationController(ConversationService conversations) {
		this.conversations = conversations;
	}

	@GetMapping("/contact")
	public Contact contact(@PathVariable String id, @AuthenticationPrincipal AppUserDetails user) {
		return conversations.contact(id, user.id());
	}

	@GetMapping("/messages")
	public List<MessageView> messages(@PathVariable String id, @AuthenticationPrincipal AppUserDetails user) {
		return conversations.messages(id, user.id());
	}

	public record NewMessage(@Size(max = 4000) String body, String clientMessageId) {
	}

	@PostMapping("/messages")
	public List<MessageView> send(@PathVariable String id, @RequestBody NewMessage message, @AuthenticationPrincipal AppUserDetails user) {
		return conversations.send(id, user.id(), message.body(), message.clientMessageId());
	}

	public record JobStatus(String status) {
	}

	/** { "status": "accepted" | "in_progress" | "completed" }; the paid pair only, one step at a time. */
	@PatchMapping("/job-status")
	public JobStatusResult jobStatus(@PathVariable String id, @RequestBody JobStatus body, @AuthenticationPrincipal AppUserDetails user) {
		var updated = conversations.advanceJob(id, user.id(), body.status());
		return new JobStatusResult(updated.id(), updated.status(), updated.jobStatus());
	}

	public record JobStatusResult(String id, String status, String jobStatus) {
	}
}
