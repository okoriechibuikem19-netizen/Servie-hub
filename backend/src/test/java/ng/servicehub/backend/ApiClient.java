package ng.servicehub.backend;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import tools.jackson.databind.json.JsonMapper;

/**
 * A tiny browser stand-in for tests: it keeps cookies between requests and,
 * like the real frontend, copies the XSRF-TOKEN cookie into the X-XSRF-TOKEN
 * header on POST requests. Cookies are tracked by hand so tests can inspect
 * and tamper with them.
 */
public class ApiClient {

	public record Result(int status, Map<String, Object> json, HttpResponse<String> raw) {
		public String header(String name) {
			return raw.headers().firstValue(name).orElse(null);
		}

		public List<String> setCookies() {
			return raw.headers().allValues("Set-Cookie");
		}

		public String setCookie(String name) {
			return setCookies().stream().filter(c -> c.startsWith(name + "=")).findFirst().orElse(null);
		}

		@SuppressWarnings("unchecked")
		public List<Map<String, Object>> errors() {
			return (List<Map<String, Object>>) json.getOrDefault("errors", List.of());
		}
	}

	private final HttpClient http = HttpClient.newHttpClient();
	private final String baseUrl;
	private final JsonMapper json;
	private final Map<String, String> cookies = new LinkedHashMap<>();
	private boolean sendCsrfHeader = true;
	private String csrfHeaderOverride;

	public ApiClient(int port, JsonMapper json) {
		this.baseUrl = "http://localhost:" + port;
		this.json = json;
	}

	public Map<String, String> cookies() {
		return cookies;
	}

	public ApiClient withoutCsrfHeader() {
		this.sendCsrfHeader = false;
		return this;
	}

	/** Sends this value in X-XSRF-TOKEN instead of the cookie's (an attacker cannot read the cookie). */
	public ApiClient withForgedCsrfHeader(String value) {
		this.csrfHeaderOverride = value;
		return this;
	}

	public Result get(String path) {
		return send(HttpRequest.newBuilder(URI.create(baseUrl + path)).GET(), path);
	}

	public Result post(String path, Object body) {
		return withBody("POST", path, body);
	}

	/** POST with extra headers, e.g. Idempotency-Key. */
	public Result post(String path, Object body, Map<String, String> headers) {
		String payload = body == null ? "" : json.writeValueAsString(body);
		HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(payload));
		headers.forEach(builder::header);
		return send(csrf(builder), path);
	}

	/** GET of an endpoint that returns a JSON array. */
	@SuppressWarnings("unchecked")
	public List<Map<String, Object>> getList(String path) {
		Result result = get(path);
		if (result.status() != 200) throw new AssertionError("GET " + path + " returned " + result.status() + ": " + result.raw().body());
		return json.readValue(result.raw().body(), List.class);
	}

	public Result patch(String path, Object body) {
		return withBody("PATCH", path, body);
	}

	public Result put(String path, Object body) {
		return withBody("PUT", path, body);
	}

	public Result delete(String path) {
		return send(csrf(HttpRequest.newBuilder(URI.create(baseUrl + path)).DELETE()), path);
	}

	/** multipart/form-data upload of one file in the "file" field. */
	public Result upload(String path, String filename, String contentType, byte[] bytes) {
		String boundary = "----test" + System.nanoTime();
		String crlf = "\r\n";
		byte[] head = ("--" + boundary + crlf + "Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"" + crlf
				+ "Content-Type: " + contentType + crlf + crlf).getBytes(java.nio.charset.StandardCharsets.UTF_8);
		byte[] tail = (crlf + "--" + boundary + "--" + crlf).getBytes(java.nio.charset.StandardCharsets.UTF_8);
		byte[] body = new byte[head.length + bytes.length + tail.length];
		System.arraycopy(head, 0, body, 0, head.length);
		System.arraycopy(bytes, 0, body, head.length, bytes.length);
		System.arraycopy(tail, 0, body, head.length + bytes.length, tail.length);
		HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
				.header("Content-Type", "multipart/form-data; boundary=" + boundary)
				.POST(HttpRequest.BodyPublishers.ofByteArray(body));
		return send(csrf(builder), path);
	}

	private Result withBody(String method, String path, Object body) {
		String payload = body == null ? "" : json.writeValueAsString(body);
		HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
				.header("Content-Type", "application/json")
				.method(method, HttpRequest.BodyPublishers.ofString(payload));
		return send(csrf(builder), path);
	}

	private HttpRequest.Builder csrf(HttpRequest.Builder builder) {
		if (csrfHeaderOverride != null) {
			builder.header("X-XSRF-TOKEN", csrfHeaderOverride);
		}
		else if (sendCsrfHeader && cookies.containsKey("XSRF-TOKEN")) {
			builder.header("X-XSRF-TOKEN", cookies.get("XSRF-TOKEN"));
		}
		return builder;
	}

	/** Fetches a CSRF token the way the frontend does on start-up. */
	public String fetchCsrf() {
		return (String) get("/api/v1/auth/csrf").json().get("token");
	}

	public Result register(String fullName, String email, String password) {
		return post("/api/v1/auth/register", Map.of("fullName", fullName, "email", email, "password", password));
	}

	public Result login(String email, String password) {
		return post("/api/v1/auth/login", Map.of("email", email, "password", password));
	}

	@SuppressWarnings("unchecked")
	private Result send(HttpRequest.Builder builder, String path) {
		if (!cookies.isEmpty()) {
			builder.header("Cookie", String.join("; ", cookies.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).toList()));
		}
		try {
			HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
			for (String setCookie : response.headers().allValues("Set-Cookie")) {
				String pair = setCookie.split(";", 2)[0];
				String name = pair.substring(0, pair.indexOf('='));
				String value = pair.substring(pair.indexOf('=') + 1);
				boolean expired = setCookie.toLowerCase().contains("max-age=0") || value.isEmpty();
				if (expired) cookies.remove(name);
				else cookies.put(name, value);
			}
			boolean isJson = response.headers().firstValue("Content-Type").orElse("").contains("json");
			// Only JSON objects go into json(); arrays (e.g. /categories) are read from raw().body().
			boolean isObject = isJson && response.body().stripLeading().startsWith("{");
			Map<String, Object> body = isObject ? json.readValue(response.body(), Map.class) : Map.of();
			return new Result(response.statusCode(), body, response);
		}
		catch (IOException | InterruptedException ex) {
			throw new IllegalStateException("Request to " + path + " failed", ex);
		}
	}
}
