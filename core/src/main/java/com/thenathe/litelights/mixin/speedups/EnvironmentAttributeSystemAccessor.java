package com.thenathe.litelights.mixin.speedups;

import java.util.Map;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Each attribute's value sampler, so the ambient particle cache can check what its value depends on. */
@Mixin(EnvironmentAttributeSystem.class)
public interface EnvironmentAttributeSystemAccessor {
    @Accessor("attributeSamplers")
    Map<EnvironmentAttribute<?>, Object> litelights$samplers();
}
