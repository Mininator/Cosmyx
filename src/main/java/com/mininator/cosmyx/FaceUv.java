package com.mininator.cosmyx;

/**
 * Maths des UV "par face" de Blockbench, sans aucune classe Minecraft.
 *
 * Idee : Minecraft sait deja construire un cube en Box UV (orientation des textures correcte sur chaque face).
 * On le construit avec u = v = 0, puis on repere chaque face grace a sa zone dans la texture,
 * et on remplace les coins de cette zone par ceux que Blockbench a ecrits pour la face.
 * Un rectangle Blockbench [x1, y1, x2, y2] a 4 coins numerotes dans l'ordre :
 * 0 = (x1, y1), 1 = (x2, y1), 2 = (x2, y2), 3 = (x1, y2).
 */
public final class FaceUv {
	public static final String[] FACES = {"north", "east", "south", "west", "up", "down"};

	private FaceUv() {
	}

	/** Rectangles du Box UV de Blockbench pour un cube de taille w x h x d, place en (0, 0). Meme ordre que FACES. */
	public static float[][] boxRects(float w, float h, float d) {
		return new float[][] {
			{d, d, d + w, d + h},                 // north
			{0, d, d, d + h},                     // east
			{2 * d + w, d, 2 * d + 2 * w, d + h}, // south
			{d + w, d, 2 * d + w, d + h},         // west
			{d + w, d, d, 0},                     // up   (inverse dans les deux sens, comme Blockbench)
			{d + 2 * w, 0, d + w, d}              // down
		};
	}

	/** Face dont la zone correspond a cette boite (en pixels de texture), ou -1. */
	public static int matchFace(float[][] rects, float minU, float minV, float maxU, float maxV) {
		int best = -1;
		float bestDiff = 0.05f;
		for (int i = 0; i < rects.length; i++) {
			float[] r = rects[i];
			float diff = Math.abs(Math.min(r[0], r[2]) - minU) + Math.abs(Math.max(r[0], r[2]) - maxU)
				+ Math.abs(Math.min(r[1], r[3]) - minV) + Math.abs(Math.max(r[1], r[3]) - maxV);
			if (diff < bestDiff) {
				bestDiff = diff;
				best = i;
			}
		}
		return best;
	}

	/** Numero du coin (0 a 3) du rectangle le plus proche du point, ou -1 si aucun coin ne correspond. */
	public static int corner(float[] rect, float u, float v) {
		float[][] c = corners(rect);
		int best = -1;
		float bestDiff = 0.05f;
		for (int i = 0; i < 4; i++) {
			float diff = Math.abs(c[i][0] - u) + Math.abs(c[i][1] - v);
			if (diff < bestDiff) {
				bestDiff = diff;
				best = i;
			}
		}
		return best;
	}

	/** Nouveau point de texture pour un sommet qui etait au coin "corner" : coin correspondant du rectangle de l'utilisateur. */
	public static float[] target(float[] userRect, int corner, int rotationDegrees) {
		int k = Math.floorMod(rotationDegrees / 90, 4);
		return corners(userRect)[Math.floorMod(corner - k, 4)];
	}

	private static float[][] corners(float[] r) {
		return new float[][] {{r[0], r[1]}, {r[2], r[1]}, {r[2], r[3]}, {r[0], r[3]}};
	}
}
