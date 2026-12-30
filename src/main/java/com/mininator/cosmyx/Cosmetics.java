package com.mininator.cosmyx;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.text.Text;

/** Actions communes a l'interface et aux commandes : equiper, retirer, publier. */
public final class Cosmetics {
	/** Un seul thread : les envois partent dans l'ordre des clics. */
	private static final ExecutorService PUBLISH = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "cosmyx-publish");
		t.setDaemon(true);
		return t;
	});

	private Cosmetics() {
	}

	/**
	 * Thread de rendu. Ajoute un cosmetique sur un emplacement, sans retirer les autres.
	 * Lance une exception avec un message lisible si le modele est invalide ou s'il y en a trop.
	 */
	public static void equip(CosmeticSlot slot, String name) throws Exception {
		List<String> names = Config.get().getEquipped(slot);
		if (!names.contains(name)) {
			if (names.size() >= Config.MAX_PER_SLOT) {
				throw new IllegalStateException(I18n.translate("cosmyx.error.too_many", Config.MAX_PER_SLOT));
			}
			// On construit une fois le modele pour signaler tout de suite un fichier invalide.
			CosmeticModel.build("test_" + slot.id, LocalCosmetics.load(slot, name)).close();
			names.add(name);
		}
		apply(slot, names);
	}

	/** Thread de rendu. Ajoute le cosmetique, ou le retire s'il est deja porte. */
	public static void toggle(CosmeticSlot slot, String name) throws Exception {
		List<String> names = Config.get().getEquipped(slot);
		if (names.remove(name)) apply(slot, names);
		else equip(slot, name);
	}

	/** Thread de rendu. Retire tout ce qui est sur l'emplacement. */
	public static void removeAll(CosmeticSlot slot) {
		apply(slot, List.of());
	}

	/** Recharge depuis le disque ce qui est equipe (au demarrage, ou apres avoir modifie un fichier). */
	public static void reload() {
		for (CosmeticSlot slot : CosmeticSlot.values()) {
			CosmeticStore.setLocal(slot, load(slot, Config.get().getEquipped(slot)));
		}
	}

	public static void publishAll() {
		for (CosmeticSlot slot : CosmeticSlot.values()) {
			List<String> names = Config.get().getEquipped(slot);
			if (!names.isEmpty()) publish(slot, load(slot, names));
		}
	}

	private static void apply(CosmeticSlot slot, List<String> names) {
		List<CosmeticData> data = load(slot, names);
		CosmeticStore.setLocal(slot, data);
		Config.get().setEquipped(slot, names);
		Config.save();
		publish(slot, data);
	}

	/** Lit les fichiers ; un cosmetique illisible est ignore sans bloquer les autres. */
	private static List<CosmeticData> load(CosmeticSlot slot, List<String> names) {
		List<CosmeticData> out = new ArrayList<>();
		for (String name : names) {
			if (out.size() >= Config.MAX_PER_SLOT) break;
			try {
				out.add(LocalCosmetics.load(slot, name));
			} catch (Exception e) {
				CosmyxClient.LOGGER.warn("Impossible de charger '{}': {}", name, e.toString());
			}
		}
		return out;
	}

	/** Liste vide : retire du relais. */
	private static void publish(CosmeticSlot slot, List<CosmeticData> data) {
		if (!Api.enabled()) return;
		PUBLISH.execute(() -> {
			try {
				if (data.isEmpty()) Api.remove(slot);
				else Api.upload(slot, data);
			} catch (Exception e) {
				CosmyxClient.LOGGER.warn("Relais ({}): {}", slot.id, e.toString());
			}
		});
	}

	/** Affiche un message dans le chat local, depuis n'importe quel thread. */
	public static void chat(String msg) {
		MinecraftClient mc = MinecraftClient.getInstance();
		mc.execute(() -> {
			if (mc.inGameHud != null) mc.inGameHud.getChatHud().addMessage(Text.literal("[Cosmyx] " + msg));
		});
	}
}
