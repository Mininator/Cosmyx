package com.mininator.cosmyx;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * Animations Blockbench (onglet "Animer"), sans aucune classe Minecraft.
 * Reprend le calcul de Blockbench (timeline_animators.js / keyframe.js) : linear, step, catmullrom, bezier.
 * Seuls les nombres sont geres (pas de Molang) ; une expression non numerique vaut 0.
 * Les donnees peuvent venir d'autres joueurs : tout est borne.
 */
public final class BbAnim {
	public static final int MAX_ANIMS = 16;
	public static final int MAX_KEYS = 2048;
	public static final float MAX_LENGTH = 3600f;
	private static final double EPS = 1.0 / 1200.0;

	public enum Loop { LOOP, ONCE, HOLD }

	public static final class Key {
		float time;
		String interp = "linear";
		float[][] data = {{0, 0, 0}};      // un ou deux points (avant / apres)
		float[] bLeftTime = {-0.1f, -0.1f, -0.1f}, bRightTime = {0.1f, 0.1f, 0.1f};
		float[] bLeftVal = {0, 0, 0}, bRightVal = {0, 0, 0};

		float first(int a) { return data[0][a]; }
		float last(int a) { return data[data.length - 1][a]; }
	}

	/** Les trois canaux (rotation, position, scale) d'un os. */
	public static final class Bone {
		public final List<Key> rotation = new ArrayList<>();
		public final List<Key> position = new ArrayList<>();
		public final List<Key> scale = new ArrayList<>();
	}

	public final String name;
	public final Loop loop;
	public final float length;
	public final Map<String, Bone> bones = new HashMap<>();

	private BbAnim(String name, Loop loop, float length) {
		this.name = name;
		this.loop = loop;
		this.length = length;
	}

	// ---------------------------------------------------------------- lecture du JSON

	public static List<BbAnim> parse(JsonObject model) {
		List<BbAnim> out = new ArrayList<>();
		if (!model.has("animations") || !model.get("animations").isJsonArray()) return out;
		int[] keyBudget = {MAX_KEYS};
		for (JsonElement el : model.getAsJsonArray("animations")) {
			if (out.size() >= MAX_ANIMS || !el.isJsonObject()) break;
			JsonObject a = el.getAsJsonObject();
			String name = str(a, "name", "anim");
			if (name.startsWith("_")) continue; // nom commencant par "_" = animation ignoree
			Loop loop = switch (str(a, "loop", "once")) {
				case "loop" -> Loop.LOOP;
				case "hold" -> Loop.HOLD;
				default -> Loop.ONCE;
			};
			float length = clamp(num(a, "length", 1f), 0.01f, MAX_LENGTH);
			BbAnim anim = new BbAnim(name, loop, length);
			if (a.has("animators") && a.get("animators").isJsonObject()) {
				for (Map.Entry<String, JsonElement> e : a.getAsJsonObject("animators").entrySet()) {
					if (!e.getValue().isJsonObject()) continue;
					JsonObject an = e.getValue().getAsJsonObject();
					if (an.has("type") && !"bone".equals(an.get("type").getAsString())) continue;
					if (!an.has("keyframes") || !an.get("keyframes").isJsonArray()) continue;
					Bone bone = new Bone();
					for (JsonElement ke : an.getAsJsonArray("keyframes")) {
						if (keyBudget[0]-- <= 0) break;
						if (!ke.isJsonObject()) continue;
						JsonObject k = ke.getAsJsonObject();
						List<Key> target = switch (str(k, "channel", "")) {
							case "rotation" -> bone.rotation;
							case "position" -> bone.position;
							case "scale" -> bone.scale;
							default -> null;
						};
						if (target == null) continue;
						target.add(parseKey(k, length));
					}
					bone.rotation.sort(Comparator.comparingDouble(k -> k.time));
					bone.position.sort(Comparator.comparingDouble(k -> k.time));
					bone.scale.sort(Comparator.comparingDouble(k -> k.time));
					anim.bones.put(e.getKey(), bone);
				}
			}
			out.add(anim);
		}
		return out;
	}

	private static Key parseKey(JsonObject k, float length) {
		Key key = new Key();
		key.time = clamp(num(k, "time", 0f), 0f, length);
		key.interp = str(k, "interpolation", "linear");
		if (k.has("data_points") && k.get("data_points").isJsonArray()) {
			JsonArray dps = k.getAsJsonArray("data_points");
			int n = Math.max(1, Math.min(2, dps.size()));
			key.data = new float[n][3];
			for (int i = 0; i < n && i < dps.size(); i++) {
				if (!dps.get(i).isJsonObject()) continue;
				JsonObject d = dps.get(i).getAsJsonObject();
				key.data[i][0] = clamp(value(d, "x"), -1e4f, 1e4f);
				key.data[i][1] = clamp(value(d, "y"), -1e4f, 1e4f);
				key.data[i][2] = clamp(value(d, "z"), -1e4f, 1e4f);
			}
		}
		vec3(k, "bezier_left_time", key.bLeftTime);
		vec3(k, "bezier_right_time", key.bRightTime);
		vec3(k, "bezier_left_value", key.bLeftVal);
		vec3(k, "bezier_right_value", key.bRightVal);
		return key;
	}

	private static void vec3(JsonObject o, String key, float[] into) {
		if (!o.has(key) || !o.get(key).isJsonArray()) return;
		JsonArray a = o.getAsJsonArray(key);
		for (int i = 0; i < 3 && i < a.size(); i++) into[i] = clamp(asFloat(a.get(i)), -1e4f, 1e4f);
	}

	/** Un nombre, ou du texte numerique ; tout le reste (Molang, vide) vaut 0. */
	private static float value(JsonObject d, String k) {
		return d.has(k) ? asFloat(d.get(k)) : 0f;
	}

	private static float asFloat(JsonElement e) {
		try {
			if (!e.isJsonPrimitive()) return 0f;
			float f = Float.parseFloat(e.getAsString().trim());
			return Float.isNaN(f) || Float.isInfinite(f) ? 0f : f;
		} catch (RuntimeException ex) {
			return 0f;
		}
	}

	private static float num(JsonObject o, String k, float def) {
		return o.has(k) ? asFloat(o.get(k)) : def;
	}

	private static String str(JsonObject o, String k, String def) {
		return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : def;
	}

	private static float clamp(float v, float lo, float hi) {
		return Math.max(lo, Math.min(hi, v));
	}

	// ---------------------------------------------------------------- temps

	/** Temps dans l'animation, ou -1 si elle ne joue plus (mode "once" termine). */
	public float timeAt(float elapsedSeconds) {
		if (elapsedSeconds < 0) elapsedSeconds = 0;
		return switch (loop) {
			case LOOP -> elapsedSeconds % length;
			case HOLD -> Math.min(elapsedSeconds, length);
			case ONCE -> elapsedSeconds > length ? -1f : elapsedSeconds;
		};
	}

	// ---------------------------------------------------------------- interpolation (comme Blockbench)

	/** Valeur du canal a l'instant t (x, y, z en unites Blockbench), ou null s'il n'y a aucun keyframe. */
	public float[] sample(List<Key> keys, float t) {
		if (keys.isEmpty()) return null;
		Key before = null, after = null;
		double beforeTime = 0, afterTime = 0;
		for (Key k : keys) {
			if (k.time < t) {
				if (before == null || k.time > beforeTime) { before = k; beforeTime = k.time; }
			} else {
				if (after == null || k.time < afterTime) { after = k; afterTime = k.time; }
			}
		}
		if (loop == Loop.LOOP && keys.size() >= 2) {
			if (before == null) { before = keys.get(keys.size() - 1); beforeTime = before.time - length; }
			if (after == null) { after = keys.get(0); afterTime = after.time + length; }
		}
		Key single = null;
		if (before != null && Math.abs(beforeTime - t) < EPS) single = before;
		else if (after != null && Math.abs(afterTime - t) < EPS) single = after;
		else if (before != null && before.interp.equals("step")) single = before;
		else if (before != null && after == null) single = before;
		else if (after != null && before == null) single = after;
		else if (before == null) return null;

		if (single != null) {
			boolean useFirst = single.time > t || Math.abs(single.time - t) < EPS;
			float[] r = new float[3];
			for (int a = 0; a < 3; a++) r[a] = useFirst ? single.first(a) : single.last(a);
			return r;
		}

		double alpha = (t - beforeTime) / (afterTime - beforeTime);
		float[] r = new float[3];
		boolean linear = before.interp.equals("linear") && (after.interp.equals("linear") || after.interp.equals("step"));
		for (int a = 0; a < 3; a++) {
			float vb = before.last(a), va = after.first(a);
			if (linear) {
				r[a] = (float) (vb + (va - vb) * alpha);
			} else if (before.interp.equals("catmullrom") || after.interp.equals("catmullrom")) {
				r[a] = catmull(keys, before, after, a, alpha);
			} else {
				r[a] = bezier(before, after, beforeTime, afterTime, a, alpha);
			}
		}
		return r;
	}

	private float catmull(List<Key> keys, Key before, Key after, int axis, double alpha) {
		int bi = keys.indexOf(before);
		Key beforePlus = bi - 1 >= 0 ? keys.get(bi - 1) : null;
		Key afterPlus = bi + 2 < keys.size() ? keys.get(bi + 2) : null;
		if (loop == Loop.LOOP && keys.size() >= 3) {
			if (beforePlus == null) beforePlus = keys.get(keys.size() - 2);
			if (afterPlus == null) afterPlus = keys.get(1);
		}
		List<Double> ys = new ArrayList<>();
		if (beforePlus != null && before.data.length == 1) ys.add((double) beforePlus.last(axis));
		ys.add((double) before.last(axis));
		ys.add((double) after.first(axis));
		if (afterPlus != null && after.data.length == 1) ys.add((double) afterPlus.first(axis));
		int n = ys.size();
		double time = (alpha + (beforePlus != null ? 1 : 0)) / (n - 1);
		// THREE.SplineCurve.getPoint
		double p = (n - 1) * time;
		int ip = (int) Math.floor(p);
		double w = p - ip;
		double p0 = ys.get(ip == 0 ? ip : ip - 1);
		double p1 = ys.get(ip);
		double p2 = ys.get(ip > n - 2 ? n - 1 : ip + 1);
		double p3 = ys.get(ip > n - 3 ? n - 1 : ip + 2);
		double v0 = (p2 - p0) * 0.5, v1 = (p3 - p1) * 0.5;
		double w2 = w * w, w3 = w * w2;
		return (float) ((2 * p1 - 2 * p2 + v0 + v1) * w3 + (-3 * p1 + 3 * p2 - 2 * v0 - v1) * w2 + v0 * w + p1);
	}

	private static float bezier(Key before, Key after, double bt, double at, int axis, double alpha) {
		double vb = before.last(axis), va = after.first(axis);
		double gap = at - bt;
		double hb = before.interp.equals("bezier") ? before.bRightTime[axis] : 0;
		double ha = after.interp.equals("bezier") ? after.bLeftTime[axis] : 0;
		hb = Math.max(0, Math.min(gap, hb));
		ha = Math.max(-gap, Math.min(0, ha));
		double vbh = before.interp.equals("bezier") ? before.bRightVal[axis] : 0;
		double vah = after.interp.equals("bezier") ? after.bLeftVal[axis] : 0;
		double[] x = {bt, bt + hb, at + ha, at};
		double[] y = {vb, vb + vbh, va + vah, va};
		double time = bt + gap * alpha;
		// Blockbench : 200 segments, point le plus proche et deuxieme plus proche en temps, puis interpolation.
		int n = 200;
		double[] px = new double[n + 1], py = new double[n + 1];
		for (int i = 0; i <= n; i++) {
			double u = (double) i / n, m = 1 - u;
			px[i] = m * m * m * x[0] + 3 * m * m * u * x[1] + 3 * m * u * u * x[2] + u * u * u * x[3];
			py[i] = m * m * m * y[0] + 3 * m * m * u * y[1] + 3 * m * u * u * y[2] + u * u * u * y[3];
		}
		int c1 = -1, c2 = -1;
		double d1 = Double.MAX_VALUE, d2 = Double.MAX_VALUE;
		for (int i = 0; i <= n; i++) {
			double d = Math.abs(px[i] - time);
			if (d < d1) { d1 = d; c1 = i; }
		}
		for (int i = 0; i <= n; i++) {
			if (i == c1) continue;
			double d = Math.abs(px[i] - time);
			if (d < d2) { d2 = d; c2 = i; }
		}
		double span = px[c2] - px[c1];
		double f = span == 0 ? 0 : (time - px[c1]) / span;
		f = Math.max(0, Math.min(1, f));
		return (float) (py[c1] + (py[c2] - py[c1]) * f);
	}
}
