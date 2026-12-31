package com.mininator.cosmyx;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Un cosmetique "brut" : le modele Blockbench (JSON) + la texture PNG. */
public final class CosmeticData {
	public static final int MAX_MODEL_BYTES = 256 * 1024;
	public static final int MAX_PNG_BYTES = 512 * 1024;
	public static final int MAX_TEXTURE_SIZE = 512;

	public final String modelJson;
	public final byte[] png;
	public final String rev;

	public CosmeticData(String modelJson, byte[] png) {
		this.modelJson = modelJson;
		this.png = png;
		this.rev = sha1(modelJson, png);
	}

	private static String sha1(String json, byte[] png) {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-1");
			md.update(json.getBytes(StandardCharsets.UTF_8));
			md.update(png);
			StringBuilder sb = new StringBuilder();
			for (byte b : md.digest()) sb.append(String.format("%02x", b));
			return sb.toString();
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	public static boolean looksLikePng(byte[] b) {
		return b != null && b.length > 24
			&& (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
	}
}
