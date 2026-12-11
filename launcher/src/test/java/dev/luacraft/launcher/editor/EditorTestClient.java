package dev.luacraft.launcher.editor;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** Minimal HTTP client for the editor API. */
final class EditorTestClient {
	record Response(int status, byte[] body) {
		String text() {
			return new String(body, StandardCharsets.UTF_8);
		}

		JsonObject json() {
			return JsonParser.parseString(text()).getAsJsonObject();
		}

		JsonArray array() {
			return JsonParser.parseString(text()).getAsJsonArray();
		}
	}

	private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
	final String base;
	final String token;

	EditorTestClient(EditorServer server) {
		this.base = "http://127.0.0.1:" + server.port();
		this.token = server.token();
	}

	Response get(String path) throws IOException, InterruptedException {
		return send(HttpRequest.newBuilder(URI.create(base + path)).GET(), token);
	}

	Response post(String path, JsonElement body) throws IOException, InterruptedException {
		return send(HttpRequest.newBuilder(URI.create(base + path)).header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(body == null ? "{}" : body.toString())), token);
	}

	Response put(String path, JsonElement body) throws IOException, InterruptedException {
		return send(HttpRequest.newBuilder(URI.create(base + path)).header("Content-Type", "application/json")
				.PUT(HttpRequest.BodyPublishers.ofString(body.toString())), token);
	}

	Response putBytes(String path, byte[] data) throws IOException, InterruptedException {
		return send(HttpRequest.newBuilder(URI.create(base + path)).PUT(HttpRequest.BodyPublishers.ofByteArray(data)), token);
	}

	Response putText(String path, String text) throws IOException, InterruptedException {
		return send(HttpRequest.newBuilder(URI.create(base + path)).PUT(HttpRequest.BodyPublishers.ofString(text)), token);
	}

	Response delete(String path) throws IOException, InterruptedException {
		return send(HttpRequest.newBuilder(URI.create(base + path)).DELETE(), token);
	}

	Response send(HttpRequest.Builder b, String tok) throws IOException, InterruptedException {
		if (tok != null) {
			b.header("X-LuaCraft-Token", tok);
		}
		HttpResponse<byte[]> r = client.send(b.timeout(Duration.ofSeconds(60)).build(), HttpResponse.BodyHandlers.ofByteArray());
		return new Response(r.statusCode(), r.body());
	}

	Response getWithoutToken(String path) throws IOException, InterruptedException {
		return send(HttpRequest.newBuilder(URI.create(base + path)).GET(), null);
	}
}
