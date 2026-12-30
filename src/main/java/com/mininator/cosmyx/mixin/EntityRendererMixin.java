package com.mininator.cosmyx.mixin;

import com.mininator.cosmyx.CosmeticStateAccess;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public class EntityRendererMixin {
	/**
	 * Copie l'UUID des joueurs dans le render state, pour que le FeatureRenderer sache quel cosmetique afficher.
	 * On cible la classe de base EntityRenderer (signature stable) plutot que PlayerEntityRenderer.
	 */
	@Inject(
		method = "updateRenderState(Lnet/minecraft/entity/Entity;Lnet/minecraft/client/render/entity/state/EntityRenderState;F)V",
		at = @At("TAIL")
	)
	private void cosmyx$copyUuid(Entity entity, EntityRenderState state, float tickProgress, CallbackInfo ci) {
		if (entity instanceof PlayerEntity player) {
			((CosmeticStateAccess) state).cosmyx$setUuid(player.getUuid());
		}
	}
}
