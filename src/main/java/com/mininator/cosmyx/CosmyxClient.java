package com.mininator.cosmyx;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CosmyxClient implements ClientModInitializer {
	public static final String MOD_ID = "cosmyx";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static boolean openRequested;

	@Override
	public void onInitializeClient() {
		Config.load();
		for (CosmeticSlot slot : CosmeticSlot.values()) LocalCosmetics.dir(slot); // cree les dossiers

		// 1) Le renderer qui dessine les cosmetiques sur tous les joueurs.
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, ctx) -> {
			if (renderer instanceof AvatarRenderer<?> avatarRenderer) {
				@SuppressWarnings("unchecked")
				RenderLayerParent<AvatarRenderState, PlayerModel> parent = (RenderLayerParent<AvatarRenderState, PlayerModel>) (Object) avatarRenderer;
				helper.register(new CosmeticFeatureRenderer(parent));
			}
		});

		// 2) Recharge les cosmetiques equipes au demarrage (il faut que OpenGL soit pret).
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> Cosmetics.reload());

		// 3) Quand on rejoint un monde/serveur : on (re)publie ; quand on part : on vide le cache des autres.
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> Cosmetics.publishAll());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(CosmeticStore::clearRemote));

		// 4) Touche K (modifiable dans Options > Controles) pour ouvrir le menu.
		KeyMapping openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.cosmyx.menu",
			InputConstants.KEY_K, KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"))));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			boolean pressed = false;
			while (openKey.consumeClick()) pressed = true;
			if ((pressed || openRequested) && client.player != null) {
				openRequested = false;
				client.gui.setScreen(new CosmeticScreen(null));
			}
		});

		// 5) Commandes /cosmetic ...
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
			LiteralArgumentBuilder<FabricClientCommandSource> root = ClientCommands.literal("cosmetic")
				// /cosmetic tout seul ouvre le menu (au tick suivant, apres la fermeture du chat).
				.executes(ctx -> {
					openRequested = true;
					return 1;
				})
				.then(ClientCommands.literal("refresh").executes(ctx -> {
					Minecraft.getInstance().execute(() -> {
						CosmeticStore.clearRemote();
						Cosmetics.reload();
					});
					ctx.getSource().sendFeedback(Component.translatable("cosmyx.chat.reloaded"));
					return 1;
				}));

			for (CosmeticSlot slot : CosmeticSlot.values()) {
				root.then(ClientCommands.literal("equip").then(ClientCommands.literal(slot.id)
					.then(ClientCommands.argument("name", StringArgumentType.greedyString())
						.suggests((ctx, builder) -> SharedSuggestionProvider.suggest(LocalCosmetics.list(slot), builder))
						.executes(ctx -> {
							String name = StringArgumentType.getString(ctx, "name").trim();
							Minecraft.getInstance().execute(() -> {
								try {
									Cosmetics.equip(slot, name);
									Cosmetics.chat(I18n.get("cosmyx.chat.equipped", name));
								} catch (Exception e) {
									Cosmetics.chat(I18n.get("cosmyx.chat.error", e.getMessage()));
								}
							});
							return 1;
						}))));
				root.then(ClientCommands.literal("remove").then(ClientCommands.literal(slot.id)
					.executes(ctx -> {
						Minecraft.getInstance().execute(() -> Cosmetics.removeAll(slot));
						return 1;
					})));
			}
			dispatcher.register(root);
		});
	}
}
