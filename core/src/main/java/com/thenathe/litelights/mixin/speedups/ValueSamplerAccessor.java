package com.thenathe.litelights.mixin.speedups;

import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The layers an attribute's value is made of now (without any the debug screen has switched off). */
@Mixin(targets = "net.minecraft.world.attribute.EnvironmentAttributeSystem$ValueSampler")
public interface ValueSamplerAccessor {
    @Accessor("layers")
    List<?> litelights$layers();
}
