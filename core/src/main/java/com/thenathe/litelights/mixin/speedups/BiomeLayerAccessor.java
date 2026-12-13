package com.thenathe.litelights.mixin.speedups;

import net.minecraft.world.level.biome.BiomeResolver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Vanilla's biome layer, and where it reads the biome at a block from. */
@Mixin(targets = "net.minecraft.world.attribute.EnvironmentAttributeSystem$BiomeLayer")
public interface BiomeLayerAccessor {
    @Accessor("biomeResolver")
    BiomeResolver litelights$biomeResolver();
}
