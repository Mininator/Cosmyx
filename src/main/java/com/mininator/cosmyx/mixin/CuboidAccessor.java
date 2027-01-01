package com.mininator.cosmyx.mixin;

import net.minecraft.client.model.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ModelPart.Cuboid.class)
public interface CuboidAccessor {
	@Accessor("sides")
	ModelPart.Quad[] cosmyx$getSides();

	@Accessor("sides")
	@Mutable
	void cosmyx$setSides(ModelPart.Quad[] sides);
}
