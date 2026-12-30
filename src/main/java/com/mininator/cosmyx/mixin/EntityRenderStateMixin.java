package com.mininator.cosmyx.mixin;

import java.util.UUID;

import com.mininator.cosmyx.CosmeticStateAccess;

import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(EntityRenderState.class)
public class EntityRenderStateMixin implements CosmeticStateAccess {
	@Unique
	private UUID cosmyx$uuid;

	@Override
	public UUID cosmyx$getUuid() {
		return cosmyx$uuid;
	}

	@Override
	public void cosmyx$setUuid(UUID uuid) {
		this.cosmyx$uuid = uuid;
	}
}
