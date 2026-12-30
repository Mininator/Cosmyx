package com.mininator.cosmyx;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;

import com.google.gson.JsonObject;
import com.mojang.authlib.minecraft.MinecraftSessionService;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.ApiServices;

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

	/**
	 * Le service de session est expose differemment selon les versions de Minecraft
	 * (getSessionService() ou getApiServices().sessionService()). On le cherche par type.
	 */
	private static MinecraftSessionService sessionService(MinecraftClient mc) throws Exception {
		for (Method m : MinecraftClient.class.getMethods()) {
			if (m.getParameterCount() != 0) continue;
			if (MinecraftSessionService.class.isAssignableFrom(m.getReturnType())) {
				return (MinecraftSessionService) m.invoke(mc);
			}
			if (m.getReturnType() == ApiServices.class) {
				return ((ApiServices) m.invoke(mc)).sessionService();
			}
		}
		for (Field f : MinecraftClient.class.getDeclaredFields()) {
			if (f.getType() == ApiServices.class) {
				f.setAccessible(true);
				return ((ApiServices) f.get(mc)).sessionService();
			}
			if (MinecraftSessionService.class.isAssignableFrom(f.getType())) {
				f.setAccessible(true);
				return (MinecraftSessionService) f.get(mc);
			}
		}
		throw new IllegalStateException("Service de session Minecraft introuvable");
	}

	public static synchronized void invalidate() {
		token = null;
	}

	public static synchronized String token() throws Exception {
		if (token != null && System.currentTimeMillis() < expiresAt) return token;

		MinecraftClient mc = MinecraftClient.getInstance();
		var session = mc.getSession();
		String name = session.getUsername();
		UUID uuid = session.getUuidOrNull();
		if (uuid == null) throw new IllegalStateException("Compte non premium : impossible de t'authentifier aupres du relais");

		JsonObject startBody = new JsonObject();
		startBody.addProperty("name", name);
		String serverId = Api.postJson("/auth/start", startBody).get("serverId").getAsString();

		// Meme appel que lors d'une connexion a un serveur : enregistre (serverId, ton compte) chez Mojang.
		sessionService(mc).joinServer(uuid, session.getAccessToken(), serverId);

		JsonObject finishBody = new JsonObject();
		finishBody.addProperty("name", name);
		finishBody.addProperty("serverId", serverId);
		JsonObject res = Api.postJson("/auth/finish", finishBody);
		token = res.get("token").getAsString();
		expiresAt = System.currentTimeMillis() + res.get("expiresIn").getAsLong() * 1000L - 60_000L;
		return token;
	}
}
