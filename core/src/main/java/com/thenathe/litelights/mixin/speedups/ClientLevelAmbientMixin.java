package com.thenathe.litelights.mixin.speedups;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.config.LiteLightsOptions;
import com.thenathe.litelights.speedups.AmbientParticleCache;
import com.thenathe.litelights.speedups.SpeedUpCounters;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.biome.BiomeResolver;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Remembers the ambient particles of each biome for the length of one random display tick
 * (speedups.AmbientParticleCache, which says when that gives exactly vanilla's answer). The cache
 * is filled and read only between the start and end of {@code animateTick}, so a call to
 * {@code doAnimateTick} from anywhere else is answered as vanilla would.
 */
@Mixin(ClientLevel.class)
abstract class ClientLevelAmbientMixin {
    @Unique
    private final AmbientParticleCache litelights$ambientCache = new AmbientParticleCache();
    @Unique
    private @Nullable EnvironmentAttributeSystem litelights$checkedAttributes;
    @Unique
    private @Nullable BiomeResolver litelights$ambientResolver;

    @Inject(method = "animateTick", at = @At("HEAD"))
    private void litelights$startAmbientCache(int centerX, int centerY, int centerZ, CallbackInfo callback) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        litelights$ambientResolver = null;
        litelights$checkedAttributes = null;
        List<?> layers = null;
        if (LiteLightsOptions.AMBIENT_PARTICLE_CACHE.on()) {
            EnvironmentAttributeSystem attributes = ((ClientLevel) (Object) this).environmentAttributes();
            Object sampler = ((EnvironmentAttributeSystemAccessor) attributes).litelights$samplers().get(EnvironmentAttributes.AMBIENT_PARTICLES);
            if (sampler instanceof ValueSamplerAccessor valueSampler) {
                layers = valueSampler.litelights$layers();
                litelights$checkedAttributes = attributes;
            }
        }
        litelights$ambientCache.begin(layers, this::litelights$isSharedBiomeLayer);
    }

    /** A vanilla biome layer reading from the same resolver as any other biome layer of the attribute. */
    @Unique
    private boolean litelights$isSharedBiomeLayer(Object layer) {
        if (!(layer instanceof BiomeLayerAccessor biomeLayer)) {
            return false;
        }
        BiomeResolver resolver = biomeLayer.litelights$biomeResolver();
        if (litelights$ambientResolver == null) {
            litelights$ambientResolver = resolver;
        }
        return resolver == litelights$ambientResolver;
    }

    @Inject(method = "animateTick", at = @At("RETURN"))
    private void litelights$endAmbientCache(int centerX, int centerY, int centerZ, CallbackInfo callback) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        litelights$ambientCache.end();
    }

    @WrapOperation(method = "doAnimateTick",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/attribute/EnvironmentAttributeSystem;getValue(Lnet/minecraft/world/attribute/EnvironmentAttribute;Lnet/minecraft/core/BlockPos;)Ljava/lang/Object;"))
    private Object litelights$cachedAmbientParticles(EnvironmentAttributeSystem attributes, EnvironmentAttribute<?> attribute, BlockPos pos,
                                                     Operation<Object> original) {
        BiomeResolver resolver = litelights$ambientResolver;
        if (VulkanOnly.switchedOff() || attribute != EnvironmentAttributes.AMBIENT_PARTICLES || !litelights$ambientCache.usable()
            || resolver == null || attributes != litelights$checkedAttributes) {
            return original.call(attributes, attribute, pos);
        }
        if (SpeedUpCounters.counting()) {
            SpeedUpCounters.ambientLookup();
        }
        // The biome layer reads the biome at the floor of the block's centre, which is the block itself.
        Object biome = resolver.getBiome(pos.getX(), pos.getY(), pos.getZ());
        Object cached = litelights$ambientCache.get(biome);
        if (cached != null) {
            if (SpeedUpCounters.counting()) {
                SpeedUpCounters.ambientFromCache();
            }
            return cached;
        }
        Object value = original.call(attributes, attribute, pos);
        litelights$ambientCache.put(biome, value);
        return value;
    }
}
