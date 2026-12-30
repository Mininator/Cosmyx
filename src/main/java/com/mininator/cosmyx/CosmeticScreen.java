package com.mininator.cosmyx;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.player.PlayerModelPart;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.util.Identifier;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Util;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Menu des cosmetiques en trois colonnes : les emplacements (tete, torse, bras, jambes), la liste des modeles
 * de l'emplacement choisi (molette pour defiler), et le joueur avec ses cosmetiques.
 */
public class CosmeticScreen extends Screen {
	private static final int SLOT_H = 26;
	private static final int ITEM_H = 36;
	private static final int HEAD_H = 16;

	/** Une ligne de la liste : un titre de section (header) ou un cosmetique (name). */
	private record Entry(String header, String name) {
	}

	private record View(Entry entry, int y) {
	}

	private record Icon(Identifier id, int w, int h) {
	}

	private CosmeticSlot selected;
	private int scroll;
	private int total, maxScroll;
	private final List<Entry> entries = new ArrayList<>();
	private final List<View> views = new ArrayList<>();
	private final Map<String, LocalCosmetics.Info> infos = new HashMap<>();
	private final Map<String, Icon> icons = new HashMap<>();
	private int iconCounter;
	private String error = "";
	/** 0 = de face, 180 = de dos. */
	private float yaw = 25f;

	// positions calculees dans init()
	private int slotsX, slotsW, listX, listW, listTop, listBottom;
	private int previewX1, previewY1, previewX2, previewY2;

	/** Ecran precedent (null = retour au jeu). */
	private final Screen parent;
	private Supplier<SkinTextures> skin;

	public CosmeticScreen(Screen parent) {
		super(Text.translatable("cosmyx.screen.title"));
		this.parent = parent;
		this.selected = CosmeticSlot.HEAD;
	}

	@Override
	public void close() {
		client.setScreen(parent);
	}

	@Override
	protected void init() {
		int margin = 8;
		slotsX = margin;
		slotsW = Math.max(110, Math.min(150, (int) (width * 0.22f)));
		listX = slotsX + slotsW + margin;
		previewX1 = (int) (width * 0.62f);
		previewX2 = width - margin;
		previewY1 = 24;
		previewY2 = height - margin;
		listW = Math.max(60, previewX1 - listX - margin - 4);
		listTop = 38;
		listBottom = height - 58;

		// 1) Les emplacements, l'un sous l'autre.
		for (CosmeticSlot slot : CosmeticSlot.values()) {
			addDrawableChild(ButtonWidget.builder(Text.empty(), b -> select(slot))
				.dimensions(slotsX, slotY(slot), slotsW, SLOT_H).build());
		}

		// 2) Les modeles de l'emplacement choisi (molette de la souris pour defiler).
		List<String> names = LocalCosmetics.list(selected);
		List<String> equipped = Config.get().getEquipped(selected);
		List<String> chosen = new ArrayList<>();
		for (String n : equipped) if (names.contains(n)) chosen.add(n);
		List<String> available = new ArrayList<>();
		for (String n : names) if (!chosen.contains(n)) available.add(n);
		entries.clear();
		if (!chosen.isEmpty()) {
			entries.add(new Entry(I18n.translate("cosmyx.screen.selected"), null));
			for (String n : chosen) entries.add(new Entry(null, n));
		}
		if (!available.isEmpty()) {
			entries.add(new Entry(I18n.translate("cosmyx.screen.available"), null));
			for (String n : available) entries.add(new Entry(null, n));
		}
		total = entries.size();

		// Defilement : on ne peut pas aller plus loin que le premier element qui laisse tout le reste visible.
		int space = listBottom - listTop, used = 0;
		maxScroll = total;
		while (maxScroll > 0 && used + heightOf(entries.get(maxScroll - 1)) <= space) {
			maxScroll--;
			used += heightOf(entries.get(maxScroll));
		}
		scroll = Math.max(0, Math.min(scroll, maxScroll));

		views.clear();
		int y = listTop;
		for (int i = scroll; i < total; i++) {
			Entry e = entries.get(i);
			if (y + heightOf(e) > listBottom) break;
			views.add(new View(e, y));
			if (e.name() != null) {
				CosmeticSlot slot = selected;
				String name = e.name();
				addDrawableChild(ButtonWidget.builder(Text.empty(), b -> choose(slot, name))
					.dimensions(listX, y, listW, ITEM_H - 2).build());
			}
			y += heightOf(e);
		}
		addDrawableChild(ButtonWidget.builder(Text.translatable("cosmyx.screen.remove_all"), b -> choose(selected, ""))
			.dimensions(listX, height - 52, listW, 20).build());

		// 3) Barre du bas.
		int barW = listX + listW - slotsX;
		int third = (barW - 8) / 3;
		int bottom = height - 26;
		addDrawableChild(ButtonWidget.builder(Text.translatable("cosmyx.screen.folder"), b ->
			Util.getOperatingSystem().open(LocalCosmetics.dir(selected))).dimensions(slotsX, bottom, third, 20).build());
		addDrawableChild(ButtonWidget.builder(Text.translatable("cosmyx.screen.refresh"), b -> {
			error = "";
			infos.clear();
			releaseIcons();
			Cosmetics.reload();
			clearAndInit();
		}).dimensions(slotsX + third + 4, bottom, third, 20).build());
		addDrawableChild(ButtonWidget.builder(Text.translatable("cosmyx.screen.close"), b -> close())
			.dimensions(slotsX + 2 * (third + 4), bottom, third, 20).build());

		// 4) Tourner le joueur.
		addDrawableChild(ButtonWidget.builder(Text.literal("<"), b -> yaw -= 45f)
			.dimensions(previewX1 + 6, previewY2 - 24, 20, 18).build());
		addDrawableChild(ButtonWidget.builder(Text.literal(">"), b -> yaw += 45f)
			.dimensions(previewX2 - 26, previewY2 - 24, 20, 18).build());
	}

	private int slotY(CosmeticSlot slot) {
		return 24 + slot.ordinal() * (SLOT_H + 3);
	}

	private static Identifier icon(CosmeticSlot slot) {
		return Identifier.of(CosmyxClient.MOD_ID, "textures/gui/slot/" + slot.id + ".png");
	}

	private void select(CosmeticSlot slot) {
		selected = slot;
		scroll = 0;
		error = "";
		// On tourne le joueur pour voir l'emplacement choisi.
		yaw = slot == CosmeticSlot.TORSO ? 155f : 25f;
		clearAndInit();
	}

	private void choose(CosmeticSlot slot, String name) {
		error = "";
		try {
			if (name.isEmpty()) Cosmetics.removeAll(slot);
			else Cosmetics.toggle(slot, name);
		} catch (Exception e) {
			error = String.valueOf(e.getMessage());
			CosmyxClient.LOGGER.warn("equip", e);
		}
		clearAndInit();
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
		if (mouseX >= listX && mouseX <= listX + listW + 6 && mouseY >= listTop && mouseY <= listBottom && maxScroll > 0) {
			int next = Math.max(0, Math.min(maxScroll, scroll - (int) Math.signum(vertical)));
			if (next != scroll) {
				scroll = next;
				clearAndInit();
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
	}

	private static int heightOf(Entry e) {
		return e.name() == null ? HEAD_H : ITEM_H;
	}

	private String key(String name) {
		return selected.id + "/" + name;
	}

	private LocalCosmetics.Info info(String name) {
		return infos.computeIfAbsent(key(name), k -> LocalCosmetics.info(selected, name));
	}

	/** L'icone du cosmetique (icon.png ou pack.png), sinon l'icone du mod. */
	private Icon icon(String name) {
		return icons.computeIfAbsent(key(name), k -> {
			byte[] png = info(name).icon();
			if (png != null) {
				try {
					NativeImage image = NativeImage.read(new ByteArrayInputStream(png));
					Identifier id = Identifier.of(CosmyxClient.MOD_ID, "icon_" + (iconCounter++));
					client.getTextureManager().registerTexture(id, CosmeticModel.makeTexture(id.toString(), image));
					return new Icon(id, image.getWidth(), image.getHeight());
				} catch (Exception e) {
					CosmyxClient.LOGGER.warn("[Cosmyx] icone illisible pour {}: {}", name, e.toString());
				}
			}
			return new Icon(Identifier.of(CosmyxClient.MOD_ID, "textures/gui/default_icon.png"), 32, 32);
		});
	}

	private void releaseIcons() {
		for (Icon icon : icons.values()) {
			if (icon.id().getPath().startsWith("icon_")) client.getTextureManager().destroyTexture(icon.id());
		}
		icons.clear();
	}

	@Override
	public void removed() {
		releaseIcons();
		super.removed();
	}

	/** Coupe une description en deux lignes au plus. */
	private List<String> wrap(String text, int maxWidth) {
		List<String> lines = new ArrayList<>();
		String rest = text.strip();
		while (!rest.isEmpty() && lines.size() < 2) {
			if (textRenderer.getWidth(rest) <= maxWidth) {
				lines.add(rest);
				break;
			}
			int cut = rest.length();
			while (cut > 0 && textRenderer.getWidth(rest.substring(0, cut)) > maxWidth) cut--;
			int space = rest.lastIndexOf(' ', cut);
			if (space > 0 && lines.size() == 0) cut = space;
			String line = rest.substring(0, Math.max(1, cut));
			rest = rest.substring(line.length()).strip();
			lines.add(lines.size() == 1 && !rest.isEmpty() ? trim(line + rest, maxWidth) : line);
		}
		return lines;
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 8, 0xFFFFFFFF);

		// Cadre de l'apercu (dessine avant les boutons).
		context.fill(previewX1 - 2, previewY1 - 2, previewX2 + 2, previewY2 + 2, 0xFFFFFFFF);
		context.fill(previewX1, previewY1, previewX2, previewY2, 0xFF202020);
		super.render(context, mouseX, mouseY, delta);

		// Emplacements : icone, nom et ce qui est equipe ; l'emplacement choisi est entoure en jaune.
		for (CosmeticSlot slot : CosmeticSlot.values()) {
			int x = slotsX, y = slotY(slot);
			if (slot == selected) {
				int c = 0xFFFFDD55;
				context.fill(x - 2, y - 2, x + slotsW + 2, y - 1, c);
				context.fill(x - 2, y + SLOT_H + 1, x + slotsW + 2, y + SLOT_H + 2, c);
				context.fill(x - 2, y - 2, x - 1, y + SLOT_H + 2, c);
				context.fill(x + slotsW + 1, y - 2, x + slotsW + 2, y + SLOT_H + 2, c);
			}
			context.drawTexture(RenderPipelines.GUI_TEXTURED, icon(slot), x + 5, y + (SLOT_H - 16) / 2, 0f, 0f, 16, 16, 16, 16);
			List<String> equipped = Config.get().getEquipped(slot);
			int textWidth = slotsW - 30;
			context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(slot.label(), textWidth), x + 26, y + 4,
				slot == selected ? 0xFFFFFF55 : 0xFFFFFFFF);
			context.drawTextWithShadow(textRenderer, equipped.isEmpty() ? I18n.translate("cosmyx.screen.empty")
					: textRenderer.trimToWidth(String.join(", ", equipped), textWidth),
				x + 26, y + 15, 0xFFA0A0A0);
		}

		// Titre de la liste, ou erreur.
		String header = !error.isEmpty() ? error : I18n.translate("cosmyx.screen.models", selected.label(),
			Config.get().getEquipped(selected).size(), Config.MAX_PER_SLOT);
		context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(header, previewX1 - listX - 8), listX, listTop - 14,
			error.isEmpty() ? 0xFFFFFFFF : 0xFFFF5555);

		if (total == 0) {
			label(context, trim(I18n.translate("cosmyx.screen.none"), listW), listX + 2, listTop + 4, 0xFFA0A0A0);
			label(context, trim(I18n.translate("cosmyx.screen.none_hint"), listW), listX + 2, listTop + 16, 0xFF808080);
		}

		// Les lignes : titres de section, puis icone + nom + description comme dans la liste des packs de ressources.
		List<String> equipped = Config.get().getEquipped(selected);
		for (View v : views) {
			Entry e = v.entry();
			if (e.name() == null) {
				Text head = Text.literal(e.header()).formatted(Formatting.UNDERLINE);
				context.drawCenteredTextWithShadow(textRenderer, head, listX + listW / 2, v.y() + 3, 0xFFFFFFFF);
				continue;
			}
			Icon icon = icon(e.name());
			context.drawTexture(RenderPipelines.GUI_TEXTURED, icon.id(), listX + 2, v.y() + 1, 0f, 0f, 32, 32, icon.w(), icon.h(), icon.w(), icon.h());
			int tx = listX + 38, tw = listW - 42;
			boolean on = equipped.contains(e.name());
			Text name = on ? Text.literal("\u2714 " + trim(e.name(), tw - 10)).formatted(Formatting.GREEN)
				: Text.literal(trim(e.name(), tw));
			context.drawTextWithShadow(textRenderer, name, tx, v.y() + 2, 0xFFFFFFFF);
			String desc = info(e.name()).description();
			if (desc.isEmpty()) desc = I18n.translate("cosmyx.screen.default_desc") + " - " + selected.label();
			int ly = v.y() + 13;
			for (String line : wrap(desc, tw)) {
				label(context, line, tx, ly, 0xFFA0A0A0);
				ly += 10;
			}
		}

		// Barre de defilement.
		if (maxScroll > 0) {
			int trackX = listX + listW + 3, trackH = listBottom - listTop;
			context.fill(trackX, listTop, trackX + 3, listTop + trackH, 0x55FFFFFF);
			int thumbH = Math.max(10, trackH * views.size() / Math.max(1, total));
			int thumbY = listTop + (trackH - thumbH) * scroll / maxScroll;
			context.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, 0xFFFFFFFF);
		}

		drawPlayer(context);
	}

	private void label(DrawContext g, String text, int x, int y, int color) {
		g.drawTextWithShadow(textRenderer, text, x, y, color);
	}

	/** Coupe le texte pour qu'il tienne dans la largeur donnee. */
	private String trim(String text, int maxWidth) {
		if (textRenderer.getWidth(text) <= maxWidth) return text;
		String dots = "...";
		int end = text.length();
		while (end > 0 && textRenderer.getWidth(text.substring(0, end) + dots) > maxWidth) end--;
		return text.substring(0, end) + dots;
	}

	/**
	 * Dessine mon skin avec mes cosmetiques. On construit l'etat de rendu a la main : ca marche aussi
	 * depuis le menu principal, ou il n'y a pas encore de joueur.
	 */
	private void drawPlayer(DrawContext context) {
		if (skin == null) skin = client.getSkinProvider().supplySkinTextures(client.getGameProfile(), false);

		PlayerEntityRenderState state = new PlayerEntityRenderState();
		state.entityType = EntityType.PLAYER;
		state.skinTextures = skin.get();
		state.width = 0.6f;
		state.height = 1.8f;
		state.standingEyeHeight = 1.62f;
		state.baseScale = 1f;
		state.light = 0xF000F0;
		state.bodyYaw = 180f + yaw;
		state.hatVisible = client.options.isPlayerModelPartEnabled(PlayerModelPart.HAT);
		state.jacketVisible = client.options.isPlayerModelPartEnabled(PlayerModelPart.JACKET);
		state.leftSleeveVisible = client.options.isPlayerModelPartEnabled(PlayerModelPart.LEFT_SLEEVE);
		state.rightSleeveVisible = client.options.isPlayerModelPartEnabled(PlayerModelPart.RIGHT_SLEEVE);
		state.leftPantsLegVisible = client.options.isPlayerModelPartEnabled(PlayerModelPart.LEFT_PANTS_LEG);
		state.rightPantsLegVisible = client.options.isPlayerModelPartEnabled(PlayerModelPart.RIGHT_PANTS_LEG);
		((CosmeticStateAccess) state).cosmyx$setUuid(CosmeticStore.selfUuid());

		int bottom = previewY2 - 28;
		int size = Math.max(10, (int) Math.min((bottom - previewY1) / 2.5f, (previewX2 - previewX1) / 1.5f));
		Quaternionf flip = new Quaternionf().rotateZ((float) Math.PI);
		Vector3f offset = new Vector3f(0f, state.height / 2f + 0.0625f, 0f);
		context.addEntity(state, size, offset, flip, new Quaternionf(), previewX1, previewY1, previewX2, bottom);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
