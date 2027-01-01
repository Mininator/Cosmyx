package com.mininator.cosmyx;

import java.util.UUID;

import com.mininator.cosmyx.CosmeticStateAccess;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;

/** Dessine les cosmetiques du joueur, accroches a la tete, au torse, aux bras ou aux jambes. */
public class CosmeticFeatureRenderer extends FeatureRenderer<PlayerEntityRenderState, PlayerEntityModel> {
	public CosmeticFeatureRenderer(FeatureRendererContext<PlayerEntityRenderState, PlayerEntityModel> context) {
		super(context);
	}

	@Override
	public void render(MatrixStack matrices, OrderedRenderCommandQueue queue, int light,
					   PlayerEntityRenderState state, float limbAngle, float limbDistance) {
		if (state.invisible) return;
		UUID id = ((CosmeticStateAccess) state).cosmyx$getUuid();
		if (id == null) return;
		for (CosmeticSlot slot : CosmeticSlot.values()) {
			// Chaque cosmetique suit sa partie du corps (regard, balancement des bras et des jambes...).
			ModelPart anchor = slot.part(this.getContextModel());
			for (CosmeticModel cosmetic : CosmeticStore.get(id, slot)) {
				matrices.push();
				anchor.applyTransform(matrices);
				// On repart de l'origine du joueur : les coordonnees Blockbench sont celles du joueur entier.
				matrices.translate(-slot.pivotX / 16f, -slot.pivotY / 16f, -slot.pivotZ / 16f);
				cosmetic.applyAnimation();
				queue.submitModelPart(cosmetic.root, matrices, RenderLayers.entityCutoutNoCull(cosmetic.textureId),
					light, OverlayTexture.DEFAULT_UV, null);
				matrices.pop();
			}
		}
	}
}
