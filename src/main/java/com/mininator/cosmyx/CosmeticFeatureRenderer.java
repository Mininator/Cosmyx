package com.mininator.cosmyx;

import java.util.UUID;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/** Dessine les cosmetiques du joueur, accroches a la tete, au torse, aux bras ou aux jambes. */
public class CosmeticFeatureRenderer extends RenderLayer<AvatarRenderState, PlayerModel> {
	public CosmeticFeatureRenderer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
		super(parent);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light,
					   AvatarRenderState state, float limbAngle, float limbDistance) {
		if (state.isInvisible) return;
		UUID id = ((CosmeticStateAccess) state).cosmyx$getUuid();
		if (id == null) return;
		for (CosmeticSlot slot : CosmeticSlot.values()) {
			// Chaque cosmetique suit sa partie du corps (regard, balancement des bras et des jambes...).
			ModelPart anchor = slot.part(this.getParentModel());
			for (CosmeticModel cosmetic : CosmeticStore.get(id, slot)) {
				poseStack.pushPose();
				anchor.translateAndRotate(poseStack);
				// On repart de l'origine du joueur : les coordonnees Blockbench sont celles du joueur entier.
				poseStack.translate(-slot.pivotX / 16f, -slot.pivotY / 16f, -slot.pivotZ / 16f);
				cosmetic.applyAnimation();
				collector.submitModelPart(cosmetic.root, poseStack, RenderTypes.entityCutout(cosmetic.textureId),
					light, OverlayTexture.NO_OVERLAY, (TextureAtlasSprite) null);
				poseStack.popPose();
			}
		}
	}
}
