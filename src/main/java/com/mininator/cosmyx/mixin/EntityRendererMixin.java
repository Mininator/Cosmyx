package com.mininator.cosmyx.mixin;

import com.mininator.cosmyx.CosmeticStateAccess;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public class EntityRendererMixin {
	/**
	 * Copie l'UUID des joueurs dans le render state, pour que le calque sache quel cosmetique afficher.
	 * On cible la classe de base EntityRenderer.
	 */
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void cosmyx$copyUuid(Entity entity, EntityRenderState state, float partialTick, CallbackInfo ci) {
		if (entity instanceof Player player) {
			((CosmeticStateAccess) state).cosmyx$setUuid(player.getUUID());
		}
	}
}
