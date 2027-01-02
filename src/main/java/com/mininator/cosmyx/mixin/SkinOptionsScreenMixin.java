package com.mininator.cosmyx.mixin;

import com.mininator.cosmyx.CosmeticScreen;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.gui.screens.options.SkinCustomizationScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ajoute le bouton "Cosmetiques" sous "Hat" dans Options > Personnalisation du skin. */
@Mixin(SkinCustomizationScreen.class)
public abstract class SkinOptionsScreenMixin extends OptionsSubScreen {
	private SkinOptionsScreenMixin(Screen parent, Options options, Component title) {
		super(parent, options, title);
	}

	@Inject(method = "addOptions", at = @At("TAIL"))
	private void cosmyx$addButton(CallbackInfo ci) {
		if (this.list == null) return;
		// Une nouvelle ligne de la liste : le bouton arrive dans la colonne de gauche, sous "Hat".
		this.list.addSmall(Button.builder(Component.translatable("cosmyx.button.cosmetic"),
			b -> this.minecraft.gui.setScreen(new CosmeticScreen(this))).build(), null);
	}
}
