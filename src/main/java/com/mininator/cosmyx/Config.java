package com.mininator.cosmyx;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

/** Config dans .minecraft/config/cosmyx.json */
public final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Config instance = new Config();

	/** URL du serveur relais (backend/server.js). Laisse vide pour desactiver le partage en ligne. */
	public String backend = "http://127.0.0.1:8787";
	/** Nombre maximum de cosmetiques sur un meme emplacement. */
	public static final int MAX_PER_SLOT = 5;

	/** Cosmetiques equipes, par emplacement (head, torso, left_arm, right_arm, left_leg, right_leg). */
	public Map<String, List<String>> slots = new HashMap<>();

	/** Anciens champs (avant les bras et les jambes) : lus une fois pour migrer, jamais reecrits. */
	public List<String> head;
	public List<String> torso;

	private Config() {
	}

	public static Config get() {
		return instance;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("cosmyx.json");
	}

	public static void load() {
		Path f = file();
		try {
			if (Files.exists(f)) {
				Config c = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), Config.class);
				if (c != null) {
					if (c.backend == null) c.backend = "";
					if (c.slots == null) c.slots = new HashMap<>();
					if (c.head != null && !c.head.isEmpty()) c.slots.putIfAbsent("head", c.head);
					if (c.torso != null && !c.torso.isEmpty()) c.slots.putIfAbsent("torso", c.torso);
					c.head = null;
					c.torso = null;
					instance = c;
				}
			} else {
				save();
			}
		} catch (Exception e) {
			CosmyxClient.LOGGER.warn("Config illisible, valeurs par defaut utilisees", e);
		}
	}

	public static void save() {
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(instance), StandardCharsets.UTF_8);
		} catch (IOException e) {
			CosmyxClient.LOGGER.warn("Impossible d'ecrire la config", e);
		}
	}

	/** Copie de la liste : on la modifie puis on appelle setEquipped. */
	public List<String> getEquipped(CosmeticSlot slot) {
		return new ArrayList<>(slots.getOrDefault(slot.id, List.of()));
	}

	public void setEquipped(CosmeticSlot slot, List<String> names) {
		slots.put(slot.id, new ArrayList<>(names));
	}

	public String backendUrl() {
		String b = backend == null ? "" : backend.trim();
		while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
		return b;
	}
}
