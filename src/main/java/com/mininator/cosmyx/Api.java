package com.mininator.cosmyx;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Client HTTP vers le serveur relais (backend/server.js). Toutes les methodes sont bloquantes : appeler hors thread de rendu. */
public final class Api {
	private static final HttpClient HTTP = HttpClient.newBuilder()
		.connectTimeout(Duration.ofSeconds(5))
		.followRedirects(HttpClient.Redirect.NEVER)
		.build();
	private static final int MAX_RESPONSE = 6 * 1024 * 1024;

	private Api() {
	}

	public enum Status { OK, NOT_MODIFIED, NOT_FOUND, ERROR }

	public record FetchResult(Status status, List<CosmeticData> items, String rev) {
	}

	public static boolean enabled() {
		return !Config.get().backendUrl().isEmpty();
	}

	public static FetchResult fetch(UUID id, CosmeticSlot slot, String knownRev) {
		try {
			String url = Config.get().backendUrl() + "/cosmetic/" + id + "/" + slot.id + (knownRev != null ? "?rev=" + knownRev : "");
			HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8)).GET().build();
			HttpResponse<InputStream> res = HTTP.send(req, HttpResponse.BodyHandlers.ofInputStream());
			try (InputStream in = res.body()) {
				switch (res.statusCode()) {
					case 304:
						return new FetchResult(Status.NOT_MODIFIED, List.of(), null);
					case 404:
						return new FetchResult(Status.NOT_FOUND, List.of(), null);
					case 200:
						JsonObject o = JsonParser.parseString(readLimited(in)).getAsJsonObject();
						List<CosmeticData> items = new ArrayList<>();
						for (JsonElement el : o.getAsJsonArray("items")) {
							if (items.size() >= Config.MAX_PER_SLOT) break;
							JsonObject item = el.getAsJsonObject();
							byte[] png = Base64.getDecoder().decode(item.get("texture").getAsString());
							String model = item.get("model").toString();
							if (model.length() > CosmeticData.MAX_MODEL_BYTES || png.length > CosmeticData.MAX_PNG_BYTES
								|| !CosmeticData.looksLikePng(png)) {
								continue;
							}
							items.add(new CosmeticData(model, png));
						}
						return new FetchResult(Status.OK, items, o.get("rev").getAsString());
					default:
						return new FetchResult(Status.ERROR, List.of(), null);
				}
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return new FetchResult(Status.ERROR, List.of(), null);
		} catch (Exception e) {
			CosmyxClient.LOGGER.debug("fetch {} a echoue: {}", id, e.toString());
			return new FetchResult(Status.ERROR, List.of(), null);
		}
	}

	/** Envoie (ou remplace) les cosmetiques d'un emplacement. */
	public static void upload(CosmeticSlot slot, List<CosmeticData> data) throws Exception {
		JsonArray items = new JsonArray();
		for (CosmeticData d : data) {
			JsonObject item = new JsonObject();
			item.add("model", JsonParser.parseString(d.modelJson));
			item.addProperty("texture", Base64.getEncoder().encodeToString(d.png));
			items.add(item);
		}
		JsonObject body = new JsonObject();
		body.add("items", items);
		send("PUT", "/cosmetic/" + slot.id, body.toString(), true);
	}

	public static void remove(CosmeticSlot slot) throws Exception {
		send("DELETE", "/cosmetic/" + slot.id, null, true);
	}

	// ---------------------------------------------------------------- bas niveau

	public static JsonObject postJson(String path, JsonObject body) throws Exception {
		String res = send("POST", path, body.toString(), false);
		return JsonParser.parseString(res).getAsJsonObject();
	}

	private static String send(String method, String path, String body, boolean auth) throws Exception {
		if (!enabled()) throw new IOException("Aucun serveur configure (config/cosmyx.json -> backend)");
		HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(Config.get().backendUrl() + path))
			.timeout(Duration.ofSeconds(15))
			.header("Content-Type", "application/json");
		if (auth) b.header("Authorization", "Bearer " + Auth.token());
		HttpRequest.BodyPublisher pub = body == null ? HttpRequest.BodyPublishers.noBody()
			: HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8);
		HttpResponse<InputStream> res = HTTP.send(b.method(method, pub).build(), HttpResponse.BodyHandlers.ofInputStream());
		try (InputStream in = res.body()) {
			String text = readLimited(in);
			if (res.statusCode() / 100 != 2) {
				if (res.statusCode() == 401) Auth.invalidate();
				String msg = text;
				try {
					msg = JsonParser.parseString(text).getAsJsonObject().get("error").getAsString();
				} catch (Exception ignored) {
				}
				throw new IOException("Serveur: " + res.statusCode() + " " + msg);
			}
			return text;
		}
	}

	private static String readLimited(InputStream in) throws IOException {
		byte[] b = in.readNBytes(MAX_RESPONSE + 1);
		if (b.length > MAX_RESPONSE) throw new IOException("Reponse trop grande");
		return new String(b, StandardCharsets.UTF_8);
	}
}
