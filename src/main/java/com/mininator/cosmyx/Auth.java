package com.mininator.cosmyx;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;

/**
 * Prouve au serveur relais que tu es bien le proprietaire de ton compte Minecraft, avec le meme
 * mecanisme que la connexion a un serveur de jeu (sessionserver.mojang.com : joinServer / hasJoined).
 * Sans ca, n'importe qui pourrait envoyer un cosmetique a la place d'un autre joueur.
 *
 * Aucun mot de passe et aucun token Minecraft ne quitte ton PC : seul un token temporaire du relais est garde.
 * Ne marche pas avec un compte non premium.
 */
public final class Auth {
	private static String token;
	private static long expiresAt;

	private Auth() {
	}

	/** Le compte connecte (classe User en 26.x) : on le trouve par type puis par noms de methodes, pour survivre aux renommages. */
	private static Object user(Minecraft mc) throws Exception {
		for (Method m : Minecraft.class.getMethods()) {
			if (m.getParameterCount() == 0 && m.getReturnType().getSimpleName().equals("User")) return m.invoke(mc);
		}
		for (Field f : Minecraft.class.getDeclaredFields()) {
			if (f.getType().getSimpleName().equals("User")) {
				f.setAccessible(true);
				return f.get(mc);
			}
		}
		throw new IllegalStateException("Compte Minecraft introuvable");
	}

	private static Object call(Object o, String... names) throws Exception {
		for (String n : names) {
			try {
				Method m = o.getClass().getMethod(n);
				return m.invoke(o);
			} catch (NoSuchMethodException ignored) {
				// essaie le nom suivant
			}
		}
		throw new NoSuchMethodException(o.getClass().getSimpleName() + " " + String.join("/", names));
	}

	private static UUID toUuid(Object o) {
		if (o instanceof java.util.Optional<?> opt) o = opt.orElse(null);
		return o instanceof UUID u ? u : null;
	}

	/** Mon UUID, ou null (compte non premium ou pas encore connecte). */
	public static UUID selfUuid() {
		try {
			return toUuid(call(user(Minecraft.getInstance()), "getProfileId", "getUuid", "profileId", "getUuidOrNull"));
		} catch (Exception e) {
			return null;
		}
	}

	public static synchronized void invalidate() {
		token = null;
	}

	public static synchronized String token() throws Exception {
		if (token != null && System.currentTimeMillis() < expiresAt) return token;

		Minecraft mc = Minecraft.getInstance();
		Object session = user(mc);
		String name = String.valueOf(call(session, "getName", "name", "getUsername"));
		UUID uuid = selfUuid();
		if (uuid == null) throw new IllegalStateException("Compte non premium : impossible de t'authentifier aupres du relais");

		JsonObject startBody = new JsonObject();
		startBody.addProperty("name", name);
		String serverId = Api.postJson("/auth/start", startBody).get("serverId").getAsString();

		// Meme appel que lors d'une connexion a un serveur : enregistre (serverId, ton compte) chez Mojang.
		mc.services().sessionService().joinServer(uuid, String.valueOf(call(session, "getAccessToken", "accessToken")), serverId);

		JsonObject finishBody = new JsonObject();
		finishBody.addProperty("name", name);
		finishBody.addProperty("serverId", serverId);
		JsonObject res = Api.postJson("/auth/finish", finishBody);
		token = res.get("token").getAsString();
		expiresAt = System.currentTimeMillis() + res.get("expiresIn").getAsLong() * 1000L - 60_000L;
		return token;
	}
}
