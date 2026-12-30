package com.mininator.cosmyx.mixin;

import java.util.List;

import com.mininator.cosmyx.CosmeticScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.option.GameOptionsScreen;
import net.minecraft.client.gui.screen.option.SkinOptionsScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.option.GameOptions;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ajoute le bouton "Cosmetic" sous "Hat" dans Options > Personnalisation du skin. */
@Mixin(SkinOptionsScreen.class)
public abstract class SkinOptionsScreenMixin extends GameOptionsScreen {
	private SkinOptionsScreenMixin(Screen parent, GameOptions gameOptions, Text title) {
		super(parent, gameOptions, title);
	}

	@Inject(method = "addOptions", at = @At("TAIL"))
	private void cosmyx$addButton(CallbackInfo ci) {
		if (this.body == null) return;
		// Une nouvelle ligne de la liste : le bouton arrive dans la colonne de gauche, sous "Hat".
		this.body.addAll(List.of(ButtonWidget.builder(Text.translatable("cosmyx.button.cosmetic"),
			b -> this.client.setScreen(new CosmeticScreen(this))).build()));
	}
}
