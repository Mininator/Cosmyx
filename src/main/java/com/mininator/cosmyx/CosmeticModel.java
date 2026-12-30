package com.mininator.cosmyx;

import net.minecraft.client.resource.language.I18n;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mininator.cosmyx.mixin.CuboidAccessor;
import com.mininator.cosmyx.mixin.ModelPartAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

/**
 * Convertit un .bbmodel (Blockbench, format "Free Model", avec Box UV ou UV par face) en ModelPart Minecraft,
 * exprime dans le repere de la tete ou du torse (leur pivot = (0, 24, 0) dans Blockbench).
 *
 * Les donnees viennent parfois d'autres joueurs : on les considere comme non fiables
 * (limites sur le nombre de cubes, la taille, la profondeur, la texture).
 * A appeler sur le thread de rendu.
 */
public final class CosmeticModel {
	private static final int MAX_CUBES = 128;
	private static final int MAX_DEPTH = 8;
	private static final float MAX_COORD = 128f;

	/** Un cube dont les UV sont donnes face par face (Box UV desactive dans Blockbench). */
	private record FaceFix(String path, JsonObject faces, float w, float h, float d) {
	}

	public final ModelPart root;
	public final Identifier textureId;

	/** Un os anime : sa partie Minecraft, sa pose de repos et ses keyframes. */
	private static final class Animated {
		ModelPart part;
		BbAnim.Bone[] perAnim;
		float ox, oy, oz, pitch, yaw, roll;
	}

	private final List<BbAnim> animations = new ArrayList<>();
	private final List<Animated> animated = new ArrayList<>();
	private final long birth = System.nanoTime();

	private CosmeticModel(ModelPart root, Identifier textureId) {
		this.root = root;
		this.textureId = textureId;
	}

	private void setupAnimations(JsonObject json, Map<String, String> groups) {
		animations.addAll(BbAnim.parse(json));
		if (animations.isEmpty()) {
			if (json.has("animations")) CosmyxClient.LOGGER.info("[Cosmyx] animations presentes dans le modele mais aucune utilisable");
			return;
		}
		Map<String, Animated> byPath = new HashMap<>();
		for (int i = 0; i < animations.size(); i++) {
			for (Map.Entry<String, BbAnim.Bone> e : animations.get(i).bones.entrySet()) {
				String path = groups.get(e.getKey());
				if (path == null) continue;
				Animated a = byPath.get(path);
				if (a == null) {
					ModelPart p = root;
					for (String seg : path.split("/")) p = p.getChild(seg);
					a = new Animated();
					a.part = p;
					a.perAnim = new BbAnim.Bone[animations.size()];
					a.ox = p.originX; a.oy = p.originY; a.oz = p.originZ;
					a.pitch = p.pitch; a.yaw = p.yaw; a.roll = p.roll;
					byPath.put(path, a);
					animated.add(a);
				}
				a.perAnim[i] = e.getValue();
			}
		}
		logAnimations(groups);
	}

	private void logAnimations(Map<String, String> groups) {
		CosmyxClient.LOGGER.info("[Cosmyx] {} animation(s), {} os animes sur {} groupes", animations.size(), animated.size(), groups.size());
	}

	public boolean isAnimated() {
		return !animated.isEmpty();
	}

	/**
	 * Place les os animes dans la pose du moment (a appeler juste avant de dessiner).
	 * Memes conventions que l'export Blockbench : position (-x, -y, +z), rotation (-x, -y, +z), echelle telle quelle.
	 */
	public void applyAnimation() {
		if (animated.isEmpty()) return;
		float elapsed = (System.nanoTime() - birth) / 1.0e9f;
		for (Animated a : animated) {
			float px = a.ox, py = a.oy, pz = a.oz, rx = a.pitch, ry = a.yaw, rz = a.roll;
			float sx = 1, sy = 1, sz = 1;
			for (int i = 0; i < animations.size(); i++) {
				BbAnim.Bone b = a.perAnim[i];
				if (b == null) continue;
				BbAnim anim = animations.get(i);
				float t = anim.timeAt(elapsed);
				if (t < 0) continue;
				float[] r = anim.sample(b.rotation, t);
				if (r != null) { rx += rad(-r[0]); ry += rad(-r[1]); rz += rad(r[2]); }
				float[] p = anim.sample(b.position, t);
				if (p != null) { px -= p[0]; py -= p[1]; pz += p[2]; }
				float[] s = anim.sample(b.scale, t);
				if (s != null) { sx *= s[0]; sy *= s[1]; sz *= s[2]; }
			}
			ModelPart m = a.part;
			m.originX = px; m.originY = py; m.originZ = pz;
			m.pitch = rx; m.yaw = ry; m.roll = rz;
			m.xScale = sx; m.yScale = sy; m.zScale = sz;
		}
	}

	public void close() {
		try {
			MinecraftClient.getInstance().getTextureManager().destroyTexture(textureId);
		} catch (Exception e) {
			CosmyxClient.LOGGER.debug("destroyTexture a echoue", e);
		}
	}

	public static CosmeticModel build(String key, CosmeticData data) throws Exception {
		JsonObject json = JsonParser.parseString(data.modelJson).getAsJsonObject();

		// La texture est lue en premier : sa taille reelle (16x16, 32x32, 64x64...) sert d'espace UV
		// quand le modele n'indique pas de resolution. Sinon c'est la resolution / UV Size de Blockbench.
		NativeImage image = NativeImage.read(new ByteArrayInputStream(data.png));
		if (image.getWidth() > CosmeticData.MAX_TEXTURE_SIZE || image.getHeight() > CosmeticData.MAX_TEXTURE_SIZE) {
			image.close();
			throw new IllegalArgumentException(I18n.translate("cosmyx.error.texture_size", CosmeticData.MAX_TEXTURE_SIZE));
		}
		int tw = image.getWidth(), th = image.getHeight();
		if (json.has("resolution") && json.get("resolution").isJsonObject()) {
			JsonObject r = json.getAsJsonObject("resolution");
			tw = clampInt(num(r, "width", tw), 1, CosmeticData.MAX_TEXTURE_SIZE);
			th = clampInt(num(r, "height", th), 1, CosmeticData.MAX_TEXTURE_SIZE);
		}
		CosmyxClient.LOGGER.info("[Cosmyx] texture {}x{}, espace UV {}x{}", image.getWidth(), image.getHeight(), tw, th);

		ModelPart part;
		Map<String, String> groups = new HashMap<>();
		try {
		Map<String, JsonObject> cubes = new HashMap<>();
		JsonArray elements = json.has("elements") ? json.getAsJsonArray("elements") : new JsonArray();
		List<String> order = new ArrayList<>();
		for (JsonElement el : elements) {
			JsonObject o = el.getAsJsonObject();
			String type = o.has("type") ? o.get("type").getAsString() : "cube";
			if (!type.equals("cube")) continue;
			String id = o.has("uuid") ? o.get("uuid").getAsString() : "c" + order.size();
			if (cubes.size() >= MAX_CUBES) throw new IllegalArgumentException(I18n.translate("cosmyx.error.cubes", MAX_CUBES));
			cubes.put(id, o);
			order.add(id);
		}
		if (cubes.isEmpty()) throw new IllegalArgumentException(I18n.translate("cosmyx.error.no_cube"));

		ModelData md = new ModelData();
		ModelPartData rootData = md.getRoot();
		int[] counter = {0};
		List<FaceFix> fixes = new ArrayList<>();
		Map<String, JsonObject> groupDefs = new HashMap<>();
		if (json.has("groups") && json.get("groups").isJsonArray()) {
			for (JsonElement ge : json.getAsJsonArray("groups")) {
				if (ge.isJsonObject() && ge.getAsJsonObject().has("uuid")) groupDefs.put(ge.getAsJsonObject().get("uuid").getAsString(), ge.getAsJsonObject());
			}
		}
		boolean hasOutliner = json.has("outliner") && json.get("outliner").isJsonArray() && !json.getAsJsonArray("outliner").isEmpty();
		if (hasOutliner) {
			addChildren(json.getAsJsonArray("outliner"), cubes, rootData, 0f, 0f, 0f, 0, counter, "", fixes, groups, groupDefs);
		} else {
			for (String id : order) addCube(cubes.get(id), rootData, 0f, 0f, 0f, counter, "", fixes);
		}
		part = TexturedModelData.of(md, tw, th).createModel();
		for (FaceFix fix : fixes) applyFaces(part, fix, tw, th);
		} catch (Exception e) {
			image.close();
			throw e;
		}

		Identifier id = Identifier.of(CosmyxClient.MOD_ID, "cosmetic/" + key.toLowerCase().replaceAll("[^a-z0-9._-]", "_"));
		NativeImageBackedTexture tex = makeTexture(id.toString(), image);
		MinecraftClient.getInstance().getTextureManager().registerTexture(id, tex);
		CosmeticModel model = new CosmeticModel(part, id);
		model.setupAnimations(json, groups);
		return model;
	}

	// ---------------------------------------------------------------- outliner / cubes

	private static void addChildren(JsonArray items, Map<String, JsonObject> cubes, ModelPartData parent,
									float px, float py, float pz, int depth, int[] counter,
									String path, List<FaceFix> fixes, Map<String, String> groups, Map<String, JsonObject> groupDefs) {
		if (depth > MAX_DEPTH) throw new IllegalArgumentException(I18n.translate("cosmyx.error.depth"));
		for (JsonElement item : items) {
			if (item.isJsonPrimitive()) {
				JsonObject cube = cubes.get(item.getAsString());
				if (cube != null) addCube(cube, parent, px, py, pz, counter, path, fixes);
			} else if (item.isJsonObject()) {
				JsonObject g = item.getAsJsonObject();
				// Format 5.0 : pivot et rotation du groupe sont parfois dans le tableau "groups", pas dans l'outliner.
				JsonObject def = g.has("uuid") ? groupDefs.get(g.get("uuid").getAsString()) : null;
				float[] o = vec(g.has("origin") || def == null ? g : def, "origin", 0f);
				float[] r = vec(g.has("rotation") || def == null ? g : def, "rotation", 0f);
				float gx = -o[0], gy = 24f - o[1], gz = o[2];
				String name = "g" + counter[0]++;
				if (g.has("uuid")) groups.put(g.get("uuid").getAsString(), path + name);
				ModelPartData child = parent.addChild(name, ModelPartBuilder.create(),
					ModelTransform.of(gx - px, gy - py, gz - pz, rad(-r[0]), rad(-r[1]), rad(r[2])));
				if (g.has("children") && g.get("children").isJsonArray()) {
					addChildren(g.getAsJsonArray("children"), cubes, child, gx, gy, gz, depth + 1, counter, path + name + "/", fixes, groups, groupDefs);
				}
			}
		}
	}

	private static void addCube(JsonObject o, ModelPartData parent, float px, float py, float pz, int[] counter,
								String path, List<FaceFix> fixes) {
		float[] from = vec(o, "from", 0f);
		float[] to = vec(o, "to", 0f);
		float[] origin = vec(o, "origin", 0f);
		float[] rot = vec(o, "rotation", 0f);
		float sx = to[0] - from[0], sy = to[1] - from[1], sz = to[2] - from[2];
		if (sx < 0 || sy < 0 || sz < 0) throw new IllegalArgumentException(I18n.translate("cosmyx.error.negative"));

		boolean boxUv = !o.has("box_uv") || o.get("box_uv").getAsBoolean();
		int u = 0, v = 0;
		JsonObject faces = o.has("faces") && o.get("faces").isJsonObject() ? o.getAsJsonObject("faces") : null;
		if (boxUv) {
			if (o.has("uv_offset") && o.get("uv_offset").isJsonArray()) {
				JsonArray a = o.getAsJsonArray("uv_offset");
				u = a.get(0).getAsInt();
				v = a.get(1).getAsInt();
			} else {
				// Blockbench n'ecrit pas toujours uv_offset : on le retrouve avec la face "north" (u+d, v+d).
				if (faces == null || !faces.has("north")) throw new IllegalArgumentException(I18n.translate("cosmyx.error.no_uv"));
				JsonArray n = faces.getAsJsonObject("north").getAsJsonArray("uv");
				int d = Math.round(sz);
				u = Math.round(n.get(0).getAsFloat()) - d;
				v = Math.round(n.get(1).getAsFloat()) - d;
			}
		} else if (faces == null) {
			throw new IllegalArgumentException(I18n.translate("cosmyx.error.no_uv"));
		}
		boolean mirror = boxUv && o.has("mirror_uv") && o.get("mirror_uv").getAsBoolean();
		float inflate = o.has("inflate") ? o.get("inflate").getAsFloat() : 0f;
		inflate = Math.max(-8f, Math.min(8f, inflate));

		// Comme l'export "Modded Entity" de Blockbench : X et Y inverses, pivot (0, 24, 0) ramene en (0, 0, 0).
		float pivX = -origin[0], pivY = 24f - origin[1], pivZ = origin[2];
		String name = "c" + counter[0]++;
		if (!boxUv) fixes.add(new FaceFix(path + name, faces, sx, sy, sz));
		parent.addChild(name,
			ModelPartBuilder.create().uv(u, v).mirrored(mirror).cuboid(
				origin[0] - to[0], origin[1] - to[1], from[2] - origin[2], sx, sy, sz, new Dilation(inflate)),
			ModelTransform.of(pivX - px, pivY - py, pivZ - pz, rad(-rot[0]), rad(-rot[1]), rad(rot[2])));
	}

	// ---------------------------------------------------------------- UV par face

	/**
	 * Le cube a ete construit en Box UV a l'origine de la texture ; on remplace les UV de chaque face
	 * par ceux de Blockbench (voir FaceUv). Une face sans texture dans Blockbench n'est pas dessinee.
	 */
	private static void applyFaces(ModelPart root, FaceFix fix, int tw, int th) {
		ModelPart p = root;
		for (String seg : fix.path().split("/")) p = p.getChild(seg);
		List<ModelPart.Cuboid> cuboids = ((ModelPartAccessor) (Object) p).cosmyx$getCuboids();
		if (cuboids.isEmpty()) return;
		CuboidAccessor access = (CuboidAccessor) (Object) cuboids.get(0);
		ModelPart.Quad[] quads = access.cosmyx$getSides();

		float[][] rects = FaceUv.boxRects(fix.w(), fix.h(), fix.d());
		List<ModelPart.Quad> kept = new ArrayList<>();
		for (ModelPart.Quad quad : quads) {
			ModelPart.Vertex[] vs = quad.vertices();
			float minU = Float.MAX_VALUE, minV = Float.MAX_VALUE, maxU = -Float.MAX_VALUE, maxV = -Float.MAX_VALUE;
			for (ModelPart.Vertex vx : vs) {
				minU = Math.min(minU, vx.u() * tw);
				maxU = Math.max(maxU, vx.u() * tw);
				minV = Math.min(minV, vx.v() * th);
				maxV = Math.max(maxV, vx.v() * th);
			}
			int face = FaceUv.matchFace(rects, minU, minV, maxU, maxV);
			if (face < 0) {
				kept.add(quad);
				continue;
			}
			JsonObject f = fix.faces().has(FaceUv.FACES[face]) && fix.faces().get(FaceUv.FACES[face]).isJsonObject()
				? fix.faces().getAsJsonObject(FaceUv.FACES[face]) : null;
			if (f == null || !f.has("uv") || !f.get("uv").isJsonArray() || f.getAsJsonArray("uv").size() < 4
				|| (f.has("texture") && f.get("texture").isJsonNull())) {
				continue; // face non dessinee
			}
			JsonArray uv = f.getAsJsonArray("uv");
			float[] user = new float[4];
			for (int i = 0; i < 4; i++) {
				float val = uv.get(i).getAsFloat();
				if (Float.isNaN(val) || Float.isInfinite(val) || Math.abs(val) > MAX_COORD * 8) {
					throw new IllegalArgumentException(I18n.translate("cosmyx.error.range", "uv"));
				}
				user[i] = val;
			}
			int rotation = f.has("rotation") ? f.get("rotation").getAsInt() : 0;
			for (int i = 0; i < vs.length; i++) {
				int corner = FaceUv.corner(rects[face], vs[i].u() * tw, vs[i].v() * th);
				if (corner < 0) continue;
				float[] t = FaceUv.target(user, corner, rotation);
				vs[i] = vs[i].remap(t[0] / tw, t[1] / th);
			}
			kept.add(quad);
		}
		if (kept.size() != quads.length) access.cosmyx$setSides(kept.toArray(new ModelPart.Quad[0]));
	}

	// ---------------------------------------------------------------- utilitaires

	private static float[] vec(JsonObject o, String key, float def) {
		float[] r = {def, def, def};
		if (o.has(key) && o.get(key).isJsonArray()) {
			JsonArray a = o.getAsJsonArray(key);
			for (int i = 0; i < 3 && i < a.size(); i++) {
				float f = a.get(i).getAsFloat();
				if (Float.isNaN(f) || Float.isInfinite(f) || Math.abs(f) > MAX_COORD * 4) {
					throw new IllegalArgumentException(I18n.translate("cosmyx.error.range", key));
				}
				r[i] = f;
			}
		}
		return r;
	}

	private static float rad(float deg) {
		return (float) Math.toRadians(deg);
	}

	private static int num(JsonObject o, String k, int def) {
		return o.has(k) ? o.get(k).getAsInt() : def;
	}

	private static int clampInt(int v, int lo, int hi) {
		return Math.max(lo, Math.min(hi, v));
	}

	/**
	 * Le constructeur de NativeImageBackedTexture a change entre versions (Supplier<String> ou String
	 * pour le nom). On prend celui qui existe, pour ne pas dependre d'une signature precise.
	 */
	@SuppressWarnings("unchecked")
	static NativeImageBackedTexture makeTexture(String name, NativeImage img) throws Exception {
		NativeImageBackedTexture tex = null;
		for (Constructor<?> c : NativeImageBackedTexture.class.getConstructors()) {
			Class<?>[] p = c.getParameterTypes();
			if (p.length == 2 && p[1] == NativeImage.class) {
				if (p[0] == String.class) {
					tex = (NativeImageBackedTexture) c.newInstance(name, img);
					break;
				} else if (p[0] == Supplier.class) {
					Supplier<String> s = () -> name;
					tex = (NativeImageBackedTexture) c.newInstance(s, img);
					break;
				}
			} else if (p.length == 1 && p[0] == NativeImage.class) {
				tex = (NativeImageBackedTexture) c.newInstance(img);
				break;
			}
		}
		if (tex == null) throw new IllegalStateException("Constructeur NativeImageBackedTexture introuvable");
		tex.upload();
		return tex;
	}
}
