package com.mininator.cosmyx;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.command.CommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;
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
		LivingEntityFeatureRendererRegistrationCallback.EVENT.register((entityType, renderer, helper, ctx) -> {
			if (renderer instanceof PlayerEntityRenderer playerRenderer) {
				helper.register(new CosmeticFeatureRenderer(playerRenderer));
			}
		});

		// 2) Recharge les cosmetiques equipes au demarrage (il faut que OpenGL soit pret).
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> Cosmetics.reload());

		// 3) Quand on rejoint un monde/serveur : on (re)publie ; quand on part : on vide le cache des autres.
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> Cosmetics.publishAll());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(CosmeticStore::clearRemote));

		// 4) Touche K (modifiable dans Options > Controles) pour ouvrir le menu.
		KeyBinding openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.cosmyx.menu",
			GLFW.GLFW_KEY_K, KeyBinding.Category.create(Identifier.of(MOD_ID, "main"))));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			boolean pressed = false;
			while (openKey.wasPressed()) pressed = true;
			if ((pressed || openRequested) && client.player != null) {
				openRequested = false;
				client.setScreen(new CosmeticScreen(null));
			}
		});

		// 5) Commandes /cosmetic ...
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
			LiteralArgumentBuilder<FabricClientCommandSource> root = ClientCommandManager.literal("cosmetic")
				// /cosmetic tout seul ouvre le menu (au tick suivant, apres la fermeture du chat).
				.executes(ctx -> {
					openRequested = true;
					return 1;
				})
				.then(ClientCommandManager.literal("refresh").executes(ctx -> {
					MinecraftClient.getInstance().execute(() -> {
						CosmeticStore.clearRemote();
						Cosmetics.reload();
					});
					ctx.getSource().sendFeedback(Text.translatable("cosmyx.chat.reloaded"));
					return 1;
				}));

			for (CosmeticSlot slot : CosmeticSlot.values()) {
				root.then(ClientCommandManager.literal("equip").then(ClientCommandManager.literal(slot.id)
					.then(ClientCommandManager.argument("name", StringArgumentType.greedyString())
						.suggests((ctx, builder) -> CommandSource.suggestMatching(LocalCosmetics.list(slot), builder))
						.executes(ctx -> {
							String name = StringArgumentType.getString(ctx, "name").trim();
							MinecraftClient.getInstance().execute(() -> {
								try {
									Cosmetics.equip(slot, name);
									Cosmetics.chat(I18n.translate("cosmyx.chat.equipped", name));
								} catch (Exception e) {
									Cosmetics.chat(I18n.translate("cosmyx.chat.error", e.getMessage()));
								}
							});
							return 1;
						}))));
				root.then(ClientCommandManager.literal("remove").then(ClientCommandManager.literal(slot.id)
					.executes(ctx -> {
						MinecraftClient.getInstance().execute(() -> Cosmetics.removeAll(slot));
						return 1;
					})));
			}
			dispatcher.register(root);
		});
	}
}
