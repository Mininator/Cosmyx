package com.mininator.cosmyx;

import net.minecraft.client.resource.language.I18n;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Lit les cosmetiques que le joueur a poses dans .minecraft/cosmetics/ :
 *   cosmetics/head/monchapeau/model.bbmodel + texture.png   (dossier)
 *   cosmetics/torso/moncartable.zip                           (zip contenant model.bbmodel + texture.png)
 */
public final class LocalCosmetics {
	private LocalCosmetics() {
	}

	public static Path dir() {
		Path d = FabricLoader.getInstance().getGameDir().resolve("cosmetics");
		try {
			Files.createDirectories(d);
		} catch (IOException ignored) {
		}
		return d;
	}

	/** Dossier des modeles compatibles avec un emplacement : cosmetics/head/ ou cosmetics/dos/. */
	public static Path dir(CosmeticSlot slot) {
		Path d = dir().resolve(slot.id);
		try {
			Files.createDirectories(d);
		} catch (IOException ignored) {
		}
		return d;
	}

	/**
	 * Les modeles poses directement dans cosmetics/ restent proposes pour la tete et le torse
	 * (comme avant). Les bras et les jambes ont uniquement leur propre dossier.
	 */
	private static List<Path> roots(CosmeticSlot slot) {
		return switch (slot) {
			case HEAD -> List.of(dir(slot), dir());
			case TORSO -> List.of(dir(slot), dir().resolve("dos"), dir());
			default -> List.of(dir(slot));
		};
	}

	public static List<String> list(CosmeticSlot slot) {
		TreeSet<String> out = new TreeSet<>();
		for (Path root : roots(slot)) {
			try (Stream<Path> s = Files.list(root)) {
				s.forEach(p -> {
					String n = p.getFileName().toString();
					if (Files.isDirectory(p)) {
						if (CosmeticSlot.byId(n) == null && !n.equals("dos")) out.add(n);
					} else if (n.toLowerCase().endsWith(".zip")) {
						out.add(n.substring(0, n.length() - 4));
					}
				});
			} catch (IOException ignored) {
			}
		}
		return new ArrayList<>(out);
	}

	/** Icone et description affichees dans la liste du menu (facultatives). */
	public record Info(byte[] icon, String description) {
	}

	/** Cherche un cosmetique (dossier ou .zip) dans root, sans tenir compte des majuscules ni des espaces en fin de nom. */
	private static Path find(Path root, String name) throws IOException {
		Path folder = root.resolve(name);
		if (Files.isDirectory(folder)) return folder;
		Path zip = root.resolve(name.toLowerCase().endsWith(".zip") ? name : name + ".zip");
		if (Files.isRegularFile(zip)) return zip;
		String want = name.strip();
		if (want.toLowerCase().endsWith(".zip")) want = want.substring(0, want.length() - 4);
		try (Stream<Path> s = Files.list(root)) {
			for (Path p : (Iterable<Path>) s::iterator) {
				String n = p.getFileName().toString();
				boolean isZip = Files.isRegularFile(p) && n.toLowerCase().endsWith(".zip");
				String base = isZip ? n.substring(0, n.length() - 4) : n;
				if ((isZip || Files.isDirectory(p)) && base.strip().equalsIgnoreCase(want)) return p;
			}
		}
		return null;
	}

	private static boolean isIconName(String n) {
		n = n.toLowerCase();
		return n.equals("icon.png") || n.equals("pack.png");
	}

	private static final int MAX_ICON_BYTES = 256 * 1024;

	/** Lit icon.png (ou pack.png) et description.txt d'un cosmetique ; jamais d'erreur, au pire aucune info. */
	public static Info info(CosmeticSlot slot, String name) {
		if (name == null || name.isBlank() || name.contains("/") || name.contains("\\") || name.contains("..")) return new Info(null, "");
		try {
			for (Path root : roots(slot)) {
				Path found = find(root, name);
				if (found != null) return Files.isDirectory(found) ? infoFolder(found) : infoZip(found);
			}
		} catch (IOException | RuntimeException ignored) {
			// pas d'icone : le menu mettra l'icone par defaut
		}
		return new Info(null, "");
	}

	private static Info infoFolder(Path folder) throws IOException {
		byte[] icon = null;
		String desc = "";
		try (Stream<Path> s = Files.walk(folder, 2)) {
			List<Path> files = s.filter(Files::isRegularFile).sorted(Comparator.comparing(Path::toString)).toList();
			for (Path p : files) {
				String n = p.getFileName().toString().toLowerCase();
				if (icon == null && isIconName(n) && Files.size(p) <= MAX_ICON_BYTES) icon = Files.readAllBytes(p);
				if (desc.isEmpty() && n.equals("description.txt") && Files.size(p) <= 4096) desc = firstLine(Files.readString(p, StandardCharsets.UTF_8));
			}
		}
		return new Info(icon, desc);
	}

	private static Info infoZip(Path zipPath) throws IOException {
		byte[] icon = null;
		String desc = "";
		try (ZipFile zf = new ZipFile(zipPath.toFile())) {
			List<ZipEntry> entries = new ArrayList<>();
			zf.stream().filter(e -> !e.isDirectory()).forEach(entries::add);
			entries.sort(Comparator.comparing(ZipEntry::getName));
			for (ZipEntry e : entries) {
				String n = e.getName().substring(e.getName().lastIndexOf('/') + 1).toLowerCase();
				if (icon == null && isIconName(n) && e.getSize() <= MAX_ICON_BYTES) icon = readEntry(zf, e, MAX_ICON_BYTES);
				if (desc.isEmpty() && n.equals("description.txt") && e.getSize() <= 4096)
					desc = firstLine(new String(readEntry(zf, e, 4096), StandardCharsets.UTF_8));
			}
		}
		return new Info(icon, desc);
	}

	private static String firstLine(String text) {
		String t = text.strip();
		int nl = t.indexOf('\n');
		return (nl < 0 ? t : t.substring(0, nl)).strip();
	}

	public static CosmeticData load(CosmeticSlot slot, String name) throws IOException {
		if (name == null || name.isBlank() || name.contains("/") || name.contains("\\") || name.contains("..")) {
			throw new IOException(I18n.translate("cosmyx.error.name"));
		}
		for (Path root : roots(slot)) {
			Path found = find(root, name);
			if (found != null) return Files.isDirectory(found) ? loadFolder(found) : loadZip(found);
		}
		throw new IOException(I18n.translate("cosmyx.error.not_found", dir(slot), name));
	}

	private static CosmeticData loadFolder(Path folder) throws IOException {
		Path model = null;
		try (Stream<Path> s = Files.walk(folder, 2)) {
			model = s.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().toLowerCase().endsWith(".bbmodel"))
				.sorted(Comparator.comparing(Path::toString)).findFirst().orElse(null);
		}
		if (model == null) throw new IOException(I18n.translate("cosmyx.error.no_model", folder));
		String json = readLimited(model, CosmeticData.MAX_MODEL_BYTES * 8);
		Path parent = model.getParent();
		byte[] png = null;
		Path tex = parent.resolve("texture.png");
		if (Files.isRegularFile(tex)) {
			png = Files.readAllBytes(tex);
		} else {
			try (Stream<Path> s = Files.list(parent)) {
				Path any = s.filter(p -> p.getFileName().toString().toLowerCase().endsWith(".png") && !isIconName(p.getFileName().toString())).sorted().findFirst().orElse(null);
				if (any != null) png = Files.readAllBytes(any);
			}
		}
		return finish(json, png);
	}

	private static CosmeticData loadZip(Path zipPath) throws IOException {
		try (ZipFile zf = new ZipFile(zipPath.toFile())) {
			List<ZipEntry> entries = new ArrayList<>();
			zf.stream().filter(e -> !e.isDirectory()).forEach(entries::add);
			entries.sort(Comparator.comparing(ZipEntry::getName));
			ZipEntry model = entries.stream().filter(e -> e.getName().toLowerCase().endsWith(".bbmodel")).findFirst()
				.orElseThrow(() -> new IOException(I18n.translate("cosmyx.error.no_model_zip")));
			String name = model.getName();
			String prefix = name.contains("/") ? name.substring(0, name.lastIndexOf('/') + 1) : "";
			ZipEntry tex = entries.stream().filter(e -> e.getName().equals(prefix + "texture.png")).findFirst()
				.orElseGet(() -> entries.stream()
					.filter(e -> e.getName().startsWith(prefix) && e.getName().toLowerCase().endsWith(".png")
						&& !isIconName(e.getName().substring(e.getName().lastIndexOf('/') + 1))).findFirst().orElse(null));
			String json = new String(readEntry(zf, model, CosmeticData.MAX_MODEL_BYTES * 8), StandardCharsets.UTF_8);
			byte[] png = tex == null ? null : readEntry(zf, tex, CosmeticData.MAX_PNG_BYTES);
			return finish(json, png);
		}
	}

	private static byte[] readEntry(ZipFile zf, ZipEntry e, int max) throws IOException {
		try (InputStream in = zf.getInputStream(e)) {
			byte[] b = in.readNBytes(max + 1);
			if (b.length > max) throw new IOException(I18n.translate("cosmyx.error.file_big", e.getName()));
			return b;
		}
	}

	private static String readLimited(Path p, int max) throws IOException {
		if (Files.size(p) > max) throw new IOException(I18n.translate("cosmyx.error.file_big", p.getFileName()));
		return Files.readString(p, StandardCharsets.UTF_8);
	}

	/** Valide, retire la texture embarquee du JSON (elle est envoyee a part) et fabrique le CosmeticData. */
	private static CosmeticData finish(String json, byte[] png) throws IOException {
		JsonObject root;
		try {
			root = JsonParser.parseString(json).getAsJsonObject();
		} catch (Exception e) {
			throw new IOException(I18n.translate("cosmyx.error.json"));
		}
		if (png == null) png = embeddedTexture(root);
		if (!CosmeticData.looksLikePng(png)) throw new IOException(I18n.translate("cosmyx.error.no_texture"));
		if (png.length > CosmeticData.MAX_PNG_BYTES) throw new IOException(I18n.translate("cosmyx.error.texture_heavy"));
		useTextureUvSize(root);
		root.remove("textures");
		String compact = root.toString();
		if (compact.length() > CosmeticData.MAX_MODEL_BYTES) throw new IOException(I18n.translate("cosmyx.error.model_big"));
		return new CosmeticData(compact, png);
	}

	/**
	 * Les UV de Blockbench sont dans l'espace "UV size" de la texture (Edit UV Size), qui peut differer
	 * de la resolution du projet : on prend celui de la texture, comme Blockbench pour afficher le modele.
	 */
	private static void useTextureUvSize(JsonObject root) {
		try {
			JsonArray arr = root.getAsJsonArray("textures");
			if (arr == null || arr.isEmpty()) return;
			JsonObject t = arr.get(0).getAsJsonObject();
			if (!t.has("uv_width") || !t.has("uv_height")) return;
			int w = t.get("uv_width").getAsInt(), h = t.get("uv_height").getAsInt();
			if (w < 1 || h < 1) return;
			JsonObject res = new JsonObject();
			res.addProperty("width", w);
			res.addProperty("height", h);
			root.add("resolution", res);
		} catch (RuntimeException ignored) {
			// on garde la resolution du projet
		}
	}

	private static byte[] embeddedTexture(JsonObject root) {
		try {
			JsonArray arr = root.getAsJsonArray("textures");
			if (arr == null || arr.isEmpty()) return null;
			JsonElement src = arr.get(0).getAsJsonObject().get("source");
			if (src == null) return null;
			String s = src.getAsString();
			int i = s.indexOf("base64,");
			if (i < 0) return null;
			return Base64.getDecoder().decode(s.substring(i + 7));
		} catch (Exception e) {
			return null;
		}
	}
}
