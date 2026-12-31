package com.mininator.cosmyx;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.authlib.GameProfile;
import net.minecraft.util.Util;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.ChatFormatting;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerSkin;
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
	private volatile PlayerSkin skin;

	public CosmeticScreen(Screen parent) {
		super(Component.translatable("cosmyx.screen.title"));
		this.parent = parent;
		this.selected = CosmeticSlot.HEAD;
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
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
			addRenderableWidget(Button.builder(Component.empty(), b -> select(slot))
				.pos(slotsX, slotY(slot)).size(slotsW, SLOT_H).build());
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
			entries.add(new Entry(I18n.get("cosmyx.screen.selected"), null));
			for (String n : chosen) entries.add(new Entry(null, n));
		}
		if (!available.isEmpty()) {
			entries.add(new Entry(I18n.get("cosmyx.screen.available"), null));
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
				addRenderableWidget(Button.builder(Component.empty(), b -> choose(slot, name))
					.pos(listX, y).size(listW, ITEM_H - 2).build());
			}
			y += heightOf(e);
		}
		addRenderableWidget(Button.builder(Component.translatable("cosmyx.screen.remove_all"), b -> choose(selected, ""))
			.pos(listX, height - 52).size(listW, 20).build());

		// 3) Barre du bas.
		int barW = listX + listW - slotsX;
		int third = (barW - 8) / 3;
		int bottom = height - 26;
		addRenderableWidget(Button.builder(Component.translatable("cosmyx.screen.folder"), b ->
			Util.getPlatform().openPath(LocalCosmetics.dir(selected))).pos(slotsX, bottom).size(third, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("cosmyx.screen.refresh"), b -> {
			error = "";
			infos.clear();
			releaseIcons();
			Cosmetics.reload();
			rebuildWidgets();
		}).pos(slotsX + third + 4, bottom).size(third, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("cosmyx.screen.close"), b -> onClose())
			.pos(slotsX + 2 * (third + 4), bottom).size(third, 20).build());

		// 4) Tourner le joueur.
		addRenderableWidget(Button.builder(Component.literal("<"), b -> yaw -= 45f)
			.pos(previewX1 + 6, previewY2 - 24).size(20, 18).build());
		addRenderableWidget(Button.builder(Component.literal(">"), b -> yaw += 45f)
			.pos(previewX2 - 26, previewY2 - 24).size(20, 18).build());
	}

	private int slotY(CosmeticSlot slot) {
		return 24 + slot.ordinal() * (SLOT_H + 3);
	}

	private static Identifier icon(CosmeticSlot slot) {
		return Identifier.fromNamespaceAndPath(CosmyxClient.MOD_ID, "textures/gui/slot/" + slot.id + ".png");
	}

	private void select(CosmeticSlot slot) {
		selected = slot;
		scroll = 0;
		error = "";
		// On tourne le joueur pour voir l'emplacement choisi.
		yaw = slot == CosmeticSlot.TORSO ? 155f : 25f;
		rebuildWidgets();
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
		rebuildWidgets();
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
		if (mouseX >= listX && mouseX <= listX + listW + 6 && mouseY >= listTop && mouseY <= listBottom && maxScroll > 0) {
			int next = Math.max(0, Math.min(maxScroll, scroll - (int) Math.signum(vertical)));
			if (next != scroll) {
				scroll = next;
				rebuildWidgets();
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
					Identifier id = Identifier.fromNamespaceAndPath(CosmyxClient.MOD_ID, "icon_" + (iconCounter++));
					minecraft.getTextureManager().register(id, new DynamicTexture(id::toString, image));
					return new Icon(id, image.getWidth(), image.getHeight());
				} catch (Exception e) {
					CosmyxClient.LOGGER.warn("[Cosmyx] icone illisible pour {}: {}", name, e.toString());
				}
			}
			return new Icon(Identifier.fromNamespaceAndPath(CosmyxClient.MOD_ID, "textures/gui/default_icon.png"), 32, 32);
		});
	}

	private void releaseIcons() {
		for (Icon icon : icons.values()) {
			if (icon.id().getPath().startsWith("icon_")) minecraft.getTextureManager().release(icon.id());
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
			if (font.width(rest) <= maxWidth) {
				lines.add(rest);
				break;
			}
			int cut = rest.length();
			while (cut > 0 && font.width(rest.substring(0, cut)) > maxWidth) cut--;
			int space = rest.lastIndexOf(' ', cut);
			if (space > 0 && lines.size() == 0) cut = space;
			String line = rest.substring(0, Math.max(1, cut));
			rest = rest.substring(line.length()).strip();
			lines.add(lines.size() == 1 && !rest.isEmpty() ? trim(line + rest, maxWidth) : line);
		}
		return lines;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
		context.centeredText(font, title, width / 2, 8, 0xFFFFFFFF);

		// Cadre de l'apercu (dessine avant les boutons).
		context.fill(RenderPipelines.GUI, previewX1 - 2, previewY1 - 2, previewX2 + 2, previewY2 + 2, 0xFFFFFFFF);
		context.fill(RenderPipelines.GUI, previewX1, previewY1, previewX2, previewY2, 0xFF202020);
		super.extractRenderState(context, mouseX, mouseY, delta);

		// Emplacements : icone, nom et ce qui est equipe ; l'emplacement choisi est entoure en jaune.
		for (CosmeticSlot slot : CosmeticSlot.values()) {
			int x = slotsX, y = slotY(slot);
			if (slot == selected) {
				int c = 0xFFFFDD55;
				context.fill(RenderPipelines.GUI, x - 2, y - 2, x + slotsW + 2, y - 1, c);
				context.fill(RenderPipelines.GUI, x - 2, y + SLOT_H + 1, x + slotsW + 2, y + SLOT_H + 2, c);
				context.fill(RenderPipelines.GUI, x - 2, y - 2, x - 1, y + SLOT_H + 2, c);
				context.fill(RenderPipelines.GUI, x + slotsW + 1, y - 2, x + slotsW + 2, y + SLOT_H + 2, c);
			}
			context.blit(RenderPipelines.GUI_TEXTURED, icon(slot), x + 5, y + (SLOT_H - 16) / 2, 0f, 0f, 16, 16, 16, 16);
			List<String> equipped = Config.get().getEquipped(slot);
			int textWidth = slotsW - 30;
			label(context, trim(slot.label(), textWidth), x + 26, y + 4,
				slot == selected ? 0xFFFFFF55 : 0xFFFFFFFF);
			label(context, equipped.isEmpty() ? I18n.get("cosmyx.screen.empty")
					: trim(String.join(", ", equipped), textWidth),
				x + 26, y + 15, 0xFFA0A0A0);
		}

		// Titre de la liste, ou erreur.
		String header = !error.isEmpty() ? error : I18n.get("cosmyx.screen.models", selected.label(),
			Config.get().getEquipped(selected).size(), Config.MAX_PER_SLOT);
		label(context, trim(header, previewX1 - listX - 8), listX, listTop - 14,
			error.isEmpty() ? 0xFFFFFFFF : 0xFFFF5555);

		if (total == 0) {
			label(context, trim(I18n.get("cosmyx.screen.none"), listW), listX + 2, listTop + 4, 0xFFA0A0A0);
			label(context, trim(I18n.get("cosmyx.screen.none_hint"), listW), listX + 2, listTop + 16, 0xFF808080);
		}

		// Les lignes : titres de section, puis icone + nom + description comme dans la liste des packs de ressources.
		List<String> equipped = Config.get().getEquipped(selected);
		for (View v : views) {
			Entry e = v.entry();
			if (e.name() == null) {
				Component head = Component.literal(e.header()).withStyle(ChatFormatting.UNDERLINE);
				context.centeredText(font, head, listX + listW / 2, v.y() + 3, 0xFFFFFFFF);
				continue;
			}
			Icon icon = icon(e.name());
			context.blit(RenderPipelines.GUI_TEXTURED, icon.id(), listX + 2, v.y() + 1, 0f, 0f, 32, 32, icon.w(), icon.h(), icon.w(), icon.h());
			int tx = listX + 38, tw = listW - 42;
			boolean on = equipped.contains(e.name());
			Component name = on ? Component.literal("\u2714 " + trim(e.name(), tw - 10)).withStyle(ChatFormatting.GREEN)
				: Component.literal(trim(e.name(), tw));
			context.text(font, name, tx, v.y() + 2, 0xFFFFFFFF);
			String desc = info(e.name()).description();
			if (desc.isEmpty()) desc = I18n.get("cosmyx.screen.default_desc") + " - " + selected.label();
			int ly = v.y() + 13;
			for (String line : wrap(desc, tw)) {
				label(context, line, tx, ly, 0xFFA0A0A0);
				ly += 10;
			}
		}

		// Barre de defilement.
		if (maxScroll > 0) {
			int trackX = listX + listW + 3, trackH = listBottom - listTop;
			context.fill(RenderPipelines.GUI, trackX, listTop, trackX + 3, listTop + trackH, 0x55FFFFFF);
			int thumbH = Math.max(10, trackH * views.size() / Math.max(1, total));
			int thumbY = listTop + (trackH - thumbH) * scroll / maxScroll;
			context.fill(RenderPipelines.GUI, trackX, thumbY, trackX + 3, thumbY + thumbH, 0xFFFFFFFF);
		}

		drawPlayer(context);
	}

	private void label(GuiGraphicsExtractor g, String text, int x, int y, int color) {
		g.text(font, Component.literal(text), x, y, color);
	}

	/** Coupe le texte pour qu'il tienne dans la largeur donnee. */
	private String trim(String text, int maxWidth) {
		if (font.width(text) <= maxWidth) return text;
		String dots = "...";
		int end = text.length();
		while (end > 0 && font.width(text.substring(0, end) + dots) > maxWidth) end--;
		return text.substring(0, end) + dots;
	}

	/**
	 * Dessine mon skin avec mes cosmetiques. On construit l'etat de rendu a la main : ca marche aussi
	 * depuis le menu principal, ou il n'y a pas encore de joueur.
	 */
	private void drawPlayer(GuiGraphicsExtractor context) {
		if (skin == null) {
			GameProfile profile = minecraft.getGameProfile();
			skin = DefaultPlayerSkin.get(profile);
			minecraft.getSkinManager().get(profile).thenAccept(opt -> opt.ifPresent(s -> skin = s));
		}

		AvatarRenderState state = new AvatarRenderState();
		state.skin = skin;
		state.bodyRot = 180f + yaw;
		state.leftArmPose = HumanoidModel.ArmPose.EMPTY;
		state.rightArmPose = HumanoidModel.ArmPose.EMPTY;
		state.showHat = minecraft.options.isModelPartEnabled(PlayerModelPart.HAT);
		state.showJacket = minecraft.options.isModelPartEnabled(PlayerModelPart.JACKET);
		state.showLeftSleeve = minecraft.options.isModelPartEnabled(PlayerModelPart.LEFT_SLEEVE);
		state.showRightSleeve = minecraft.options.isModelPartEnabled(PlayerModelPart.RIGHT_SLEEVE);
		state.showLeftPants = minecraft.options.isModelPartEnabled(PlayerModelPart.LEFT_PANTS_LEG);
		state.showRightPants = minecraft.options.isModelPartEnabled(PlayerModelPart.RIGHT_PANTS_LEG);
		((CosmeticStateAccess) state).cosmyx$setUuid(CosmeticStore.selfUuid());

		int bottom = previewY2 - 28;
		int size = Math.max(10, (int) Math.min((bottom - previewY1) / 2.5f, (previewX2 - previewX1) / 1.5f));
		Quaternionf flip = new Quaternionf().rotateZ((float) Math.PI);
		Vector3f offset = new Vector3f(0f, 1.8f / 2f + 0.0625f, 0f);
		context.entity(state, (float) size, offset, flip, null, previewX1, previewY1, previewX2, bottom);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
