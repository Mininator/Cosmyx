package com.mininator.cosmyx;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import net.minecraft.client.MinecraftClient;

/**
 * Garde en memoire les cosmetiques des joueurs vus (le tien en priorite, depuis ton dossier local).
 * get() est appele a chaque frame par le renderer : il ne fait jamais de reseau lui-meme,
 * il declenche juste une requete en arriere-plan de temps en temps.
 */
public final class CosmeticStore {
	private static final long RECHECK_MS = 120_000L;
	private static final Map<Key, Entry> ENTRIES = new ConcurrentHashMap<>();
	private static final ExecutorService POOL = Executors.newFixedThreadPool(2, r -> {
		Thread t = new Thread(r, "cosmyx-net");
		t.setDaemon(true);
		return t;
	});

	/** Mes cosmetiques (thread de rendu uniquement). */
	private static final Map<CosmeticSlot, List<CosmeticModel>> LOCAL = new EnumMap<>(CosmeticSlot.class);
	private static int counter;

	private record Key(UUID id, CosmeticSlot slot) {
	}

	private CosmeticStore() {
	}

	private static final class Entry {
		volatile List<CosmeticModel> models = List.of();
		volatile String rev;
		volatile long nextCheck;
		volatile boolean busy;
	}

	public static UUID selfUuid() {
		try {
			return MinecraftClient.getInstance().getSession().getUuidOrNull();
		} catch (Exception e) {
			return null;
		}
	}

	/** Thread de rendu. */
	public static List<CosmeticModel> get(UUID id, CosmeticSlot slot) {
		// Pour moi, la config locale fait foi.
		if (id.equals(selfUuid())) return LOCAL.getOrDefault(slot, List.of());
		if (!Api.enabled()) return List.of();

		Entry e = ENTRIES.computeIfAbsent(new Key(id, slot), k -> new Entry());
		long now = System.currentTimeMillis();
		if (!e.busy && now >= e.nextCheck) {
			e.busy = true;
			e.nextCheck = now + RECHECK_MS;
			POOL.execute(() -> refresh(id, slot, e));
		}
		return e.models;
	}

	private static void refresh(UUID id, CosmeticSlot slot, Entry e) {
		try {
			Api.FetchResult r = Api.fetch(id, slot, e.rev);
			MinecraftClient mc = MinecraftClient.getInstance();
			switch (r.status()) {
				case OK -> mc.execute(() -> {
					String key = id.toString().replace("-", "") + "_" + slot.id + "_" + counter++;
					List<CosmeticModel> old = e.models;
					e.models = build(key, r.items());
					e.rev = r.rev();
					close(old);
				});
				case NOT_FOUND -> mc.execute(() -> {
					List<CosmeticModel> old = e.models;
					e.models = List.of();
					e.rev = null;
					close(old);
				});
				default -> {
				}
			}
		} finally {
			e.busy = false;
		}
	}

	/** Thread de rendu. Remplace mes cosmetiques sur un emplacement (liste vide = aucun). */
	public static void setLocal(CosmeticSlot slot, List<CosmeticData> data) {
		// Le compteur evite de reutiliser un nom de texture qui serait detruite juste apres.
		List<CosmeticModel> next = build("self_" + slot.id + "_" + counter++, data);
		List<CosmeticModel> old = LOCAL.put(slot, next);
		if (old != null) close(old);
	}

	/** Thread de rendu. A l'appel quand on quitte un monde / serveur. */
	public static void clearRemote() {
		for (Entry e : ENTRIES.values()) {
			List<CosmeticModel> old = e.models;
			e.models = List.of();
			close(old);
		}
		ENTRIES.clear();
	}

	private static List<CosmeticModel> build(String key, List<CosmeticData> data) {
		List<CosmeticModel> out = new ArrayList<>();
		for (CosmeticData d : data) {
			try {
				out.add(CosmeticModel.build(key + "_" + out.size() + "_" + d.rev.substring(0, 12), d));
			} catch (Exception e) {
				CosmyxClient.LOGGER.warn("Cosmetique ignore: {}", e.toString());
			}
		}
		return out;
	}

	private static void close(List<CosmeticModel> models) {
		for (CosmeticModel m : models) m.close();
	}

	public static void async(Runnable r) {
		POOL.execute(r);
	}
}
