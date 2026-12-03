package ng.servicehub.backend.request;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import ng.servicehub.backend.catalog.Category.Question;
import ng.servicehub.backend.error.ApiError.FieldProblem;
import ng.servicehub.backend.error.ApiException;
import ng.servicehub.backend.error.ErrorCode;
import ng.servicehub.backend.provider.ContactInfoGuard;

/**
 * Checks a customer's answers against the category's questions (the same
 * ones the request form shows). Returns the cleaned answers, or throws one
 * VALIDATION_FAILED error listing every problem, keyed "answers.&lt;key&gt;".
 */
final class AnswerValidator {

	static final int TEXT_MAX = 200;
	static final int TEXTAREA_MAX = 1000;
	static final String CONTACT_MESSAGE = "Remove phone numbers, emails and links. The artisan gets your contact details only after you connect.";

	private AnswerValidator() {
	}

	static Map<String, String> validate(List<Question> questions, Map<String, String> answers, LocalDate today) {
		Map<String, String> given = answers == null ? Map.of() : answers;
		List<FieldProblem> problems = new ArrayList<>();
		Map<String, String> clean = new LinkedHashMap<>();

		for (String key : given.keySet()) {
			if (questions.stream().noneMatch(q -> q.key().equals(key))) problems.add(new FieldProblem("answers." + key, "This question is not part of the form."));
		}
		for (Question q : questions) {
			String field = "answers." + q.key();
			String value = given.get(q.key()) == null ? "" : given.get(q.key()).trim();
			if (value.isEmpty()) {
				if (q.required()) problems.add(new FieldProblem(field, "Complete: " + q.label()));
				continue;
			}
			String problem = check(q, value, today);
			if (problem != null) problems.add(new FieldProblem(field, problem));
			else clean.put(q.key(), value);
		}
		if (!problems.isEmpty()) throw new ApiException(ErrorCode.VALIDATION_FAILED, "Check the highlighted fields.", problems, null);
		return clean;
	}

	/** Null if the value is fine, otherwise what is wrong. */
	private static String check(Question q, String value, LocalDate today) {
		return switch (q.type()) {
			case "select" -> q.options() != null && q.options().contains(value) ? null : "Choose one of the options.";
			case "number" -> {
				try {
					long n = Long.parseLong(value);
					int min = q.min() == null ? 0 : q.min();
					yield n < min ? "Enter " + min + " or more." : n > 100_000 ? "Enter a smaller number." : null;
				}
				catch (NumberFormatException ex) {
					yield "Enter a whole number.";
				}
			}
			case "date" -> {
				try {
					LocalDate date = LocalDate.parse(value);
					yield date.isBefore(today) ? "Choose today or a later date." : date.isAfter(today.plusYears(1)) ? "Choose a date within a year." : null;
				}
				catch (DateTimeParseException ex) {
					yield "Choose a valid date.";
				}
			}
			case "text", "textarea" -> {
				int max = "text".equals(q.type()) ? TEXT_MAX : TEXTAREA_MAX;
				// Free text reaches the artisan before payment, so it must not carry contact details.
				yield value.length() > max ? "Keep this under " + max + " characters." : ContactInfoGuard.containsContact(value) ? CONTACT_MESSAGE : null;
			}
			default -> "This question cannot be answered.";
		};
	}
}
