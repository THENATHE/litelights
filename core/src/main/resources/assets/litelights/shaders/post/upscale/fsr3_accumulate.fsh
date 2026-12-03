#version 330
#extension GL_ARB_separate_shader_objects : require

#include <litelights:upscale/fsr3.glsl>

// FSR 3, at the window size: the upscale itself (docs/FSR-DESIGN.md). Each window pixel reprojects
// last frame's upscaled picture, upsamples this frame's jittered render pixels round it with a
// Lanczos kernel, clips the history to their colour box (unless a lock or the luma instability
// says the history knows better), and blends the two by how much each has accumulated. Writes the
// next history (colour and lock) and, without sharpening, the finished picture.
//
// Ported from AMD's FidelityFX SDK 1.1.4, FSR 3.1.4 upscaler (fsr3upscaler/ffx_fsr3upscaler_accumulate.h,
// ffx_fsr3upscaler_upsample.h, ffx_fsr3upscaler_reproject.h, ffx_fsr3upscaler_sample.h), the 32-bit
// path with the reference Lanczos for the history and the approximate one for the upsample, as AMD
// builds it for GPUs without its LUT permutation. Copyright (C) 2024 Advanced Micro Devices, Inc.
// MIT licence; the full text ships in the jar as META-INF/AMD-FidelityFX-LICENSE.txt.
//
// What differs from AMD's compute pass: AMD reads each pixel's new lock from a window-size texture
// that its reactivity pass scattered into, and clears it after; here the lock is gathered from the
// render pixel whose sample lands in this window pixel (fsr_render_pixel_landing_in), which is the
// same value with nothing to clear. LDR input and exposure 1: AMD's HDR tonemap round trip and its
// exposure multiplies are left out.

uniform sampler2D ColorSampler;
uniform sampler2D DilatedMotionSampler;
uniform sampler2D DilatedMasksSampler;
uniform sampler2D HistorySampler;
uniform sampler2D FarthestDepthSampler;
uniform sampler2D LumaInstabilitySampler;
uniform sampler2D LockStrengthSampler;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 historyOut;   // RGBA16F: colour, lock
#ifndef FSR3_SHARPEN
layout(location = 1) out vec4 fragColor;    // the window's picture, when RCAS doesn't follow
#endif

struct RectificationBox {
    vec3 center;
    vec3 spread;
    vec3 aabbMin;
    vec3 aabbMax;
    float weight;
};

void box_add(bool first, inout RectificationBox box, vec3 color, float weight) {
    vec3 weighted = color * weight;
    if (first) {
        box.aabbMin = color;
        box.aabbMax = color;
        box.center = weighted;
        box.spread = color * weighted;
        box.weight = weight;
    } else {
        box.aabbMin = min(box.aabbMin, color);
        box.aabbMax = max(box.aabbMax, color);
        box.center += weighted;
        box.spread += color * weighted;
        box.weight += weight;
    }
}

// The weighted mean and standard deviation of the box's samples.
void box_finish(inout RectificationBox box) {
    box.weight = abs(box.weight) > FSR_FP32_MIN ? box.weight : 1.0;
    box.center /= box.weight;
    box.spread /= box.weight;
    box.spread = sqrt(abs(box.spread - box.center * box.center));
}

// Last frame's picture at uv: AMD's 4x4 reference Lanczos 2, normalised per row, held within the
// four nearest texels (its HistorySample, with Lanczos2 and the clamp to one texel inside the edge).
vec4 lanczos_row(vec4 c0, vec4 c1, vec4 c2, vec4 c3, float t) {
    float w0 = fsr_lanczos2(-1.0 - t);
    float w1 = fsr_lanczos2(-0.0 - t);
    float w2 = fsr_lanczos2(1.0 - t);
    float w3 = fsr_lanczos2(2.0 - t);
    return (w0 * c0 + w1 * c1 + w2 * c2 + w3 * c3) / (w0 + w1 + w2 + w3);
}

vec4 history_texel(ivec2 base, ivec2 offset, ivec2 size) {
    return texelFetch(HistorySampler, clamp(base + offset, ivec2(1), size - 2), 0);
}

vec4 history_sample(vec2 uv, ivec2 size) {
    vec2 position = uv * vec2(size) - 0.5;
    vec2 fraction = fract(position);
    position = clamp(position, vec2(0.0), vec2(size - 1));
    ivec2 base = ivec2(floor(position));

    vec4 rows[4];
    for (int row = 0; row < 4; row++) {
        int y = row - 1;
        rows[row] = lanczos_row(history_texel(base, ivec2(-1, y), size), history_texel(base, ivec2(0, y), size),
                                history_texel(base, ivec2(1, y), size), history_texel(base, ivec2(2, y), size), fraction.x);
    }
    vec4 color = lanczos_row(rows[0], rows[1], rows[2], rows[3], fraction.y);

    vec4 c11 = history_texel(base, ivec2(0, 0), size);
    vec4 c21 = history_texel(base, ivec2(1, 0), size);
    vec4 c12 = history_texel(base, ivec2(0, 1), size);
    vec4 c22 = history_texel(base, ivec2(1, 1), size);
    return clamp(color, min(min(c11, c21), min(c12, c22)), max(max(c11, c21), max(c12, c22)));
}

// The window pixel's new lock: from the render pixel whose sample lands in it, if one does.
float new_lock(ivec2 windowPixel) {
    ivec2 renderPixel = fsr_render_pixel_landing_in(windowPixel);
    return renderPixel.x < 0 ? 0.0 : texelFetch(LockStrengthSampler, renderPixel, 0).r;
}

void main() {
    ivec2 windowPixel = ivec2(gl_FragCoord.xy);
    ivec2 renderSize = fsr_render_size();
    ivec2 upscaleSize = fsr_upscale_size();

    // AMD's InitPassData.
    vec2 windowUv = (vec2(windowPixel) + 0.5) / Sizes.zw;
    vec2 jitteredRenderUv = windowUv + fsr_jitter() / Sizes.xy;
    vec2 renderSampleUv = fsr_clamp_uv(jitteredRenderUv, renderSize);
    vec2 motion = texelFetch(DilatedMotionSampler, ivec2(windowUv * Sizes.xy), 0).xy;
    float velocity = fsr_4k_velocity(motion);
    vec2 reprojectedUv = windowUv + motion;
    bool existingSample = fsr_is_uv_inside(reprojectedUv);
    float lumaInstability = textureLod(LumaInstabilitySampler, fsr_clamp_uv(windowUv, renderSize), 0.0).r;
    float farthestDepth = textureLod(FarthestDepthSampler, fsr_clamp_uv(jitteredRenderUv, renderSize / 2), 0.0).r;
    bool newSample = !existingSample || fsr_frame_index() == 0.0;
    vec4 masks = textureLod(DilatedMasksSampler, renderSampleUv, 0.0);
    float reactive = clamp(masks[FSR_REACTIVE], 0.0, 1.0);
    float disoccluded = clamp(masks[FSR_DISOCCLUSION], 0.0, 1.0);
    float shadingChange = clamp(masks[FSR_SHADING_CHANGE], 0.0, 1.0);
    float accumulation = clamp(masks[FSR_ACCUMULATION], 0.0, 1.0);
    accumulation *= float(round(accumulation * 100.0) > 1.0);

    vec3 historyColor = vec3(0.0);
    float lock = 0.0;
    if (existingSample && !newSample) {
        // AMD's ReprojectHistoryColor (history size = upscale size; it never changes without a reset).
        vec4 reprojected = history_sample(reprojectedUv, upscaleSize);
        historyColor = fsr_rgb_to_ycocg(reprojected.rgb);
        lock = reprojected.a;
    }

    // AMD's UpdateLockStatus.
    lock *= float(!newSample);
    float lifetimeDecreaseFactor = max(shadingChange, max(reactive, disoccluded));
    lock = max(0.0, lock - lifetimeDecreaseFactor * FSR_LOCK_MAX);
    float lockContribution = clamp(clamp(lock - FSR_LOCK_THRESHOLD, 0.0, 1.0) * (FSR_LOCK_MAX - FSR_LOCK_THRESHOLD), 0.0, 1.0);
    float newLockIntensity = new_lock(windowPixel) * (1.0 - max(shadingChange * 0.0, reactive));
    lock = max(0.0, min(lock + newLockIntensity, FSR_LOCK_MAX));
    lock = max(0.0, lock - (0.1 / fsr_jitter_sequence_length()) * (1.0 - lifetimeDecreaseFactor));
    lock *= float(fsr_is_uv_inside(windowUv - motion));

    // AMD's ComputeBaseAccumulationWeight.
    float historyWeight = min(accumulation,
        mix(accumulation, 0.15, clamp(max(0.0, velocity * fsr_velocity_factor()) / 0.5, 0.0, 1.0)));

    // AMD's ComputeUpsampledColorAndWeight: the 3x3 render pixels round this window pixel.
    vec2 outputPosition = (vec2(windowPixel) + 0.5) * fsr_downscale_factor();
    ivec2 inputPixel = ivec2(floor(outputPosition));
    vec2 unjitteredInput = (vec2(inputPixel) + 0.5) - fsr_jitter();
    vec2 baseOffset = unjitteredInput - outputPosition;
    bool initialSample = accumulation == 0.0;

    float kernelBiasMax = min(1.99, 1.0 + (1.0 / fsr_downscale_factor().x - 1.0));
    float kernelBiasMin = max(1.0, (1.0 + kernelBiasMax) * 0.3);
    float kernelBiasWeight = min(1.0 - disoccluded * 0.5, min(1.0 - shadingChange, clamp(historyWeight * 5.0, 0.0, 1.0)));
    float kernelBias = mix(kernelBiasMin, kernelBiasMax, kernelBiasWeight);

    vec3 upsampledColor = vec3(0.0);
    float upsampledWeight = 0.0;
    RectificationBox box;
    box.center = vec3(0.0);
    box.spread = vec3(0.0);
    box.aabbMin = vec3(0.0);
    box.aabbMax = vec3(0.0);
    box.weight = 0.0;
    for (int row = -1; row <= 1; row++) {
        for (int column = -1; column <= 1; column++) {
            ivec2 offset = ivec2(column, row);
            ivec2 samplePixel = inputPixel + offset;
            vec2 sampleOffset = baseOffset + vec2(offset);
            vec3 sampleColor = fsr_rgb_to_ycocg(max(vec3(0.0),
                texelFetch(ColorSampler, clamp(samplePixel, ivec2(0), renderSize - 1), 0).rgb));
            float onScreen = float(fsr_is_on_screen(samplePixel, renderSize));
            if (!initialSample) {
                vec2 biased = sampleOffset * kernelBias;
                float weight = onScreen * fsr_lanczos2_approx_sq(dot(biased, biased));
                upsampledColor += sampleColor * weight;
                upsampledWeight += weight;
            }
            float boxWeight = exp(-2.3 * dot(sampleOffset, sampleOffset)) * onScreen;
            box_add(row == -1 && column == -1, box, sampleColor, boxWeight);
        }
    }
    box_finish(box);
    upsampledWeight *= float(upsampledWeight > FSR_EPSILON);
    if (upsampledWeight > FSR_EPSILON) {
        upsampledColor /= upsampledWeight;
        upsampledWeight *= FSR_AVERAGE_LANCZOS_WEIGHT_PER_FRAME;
        upsampledColor = clamp(upsampledColor, box.aabbMin, box.aabbMax);
    }
    if (initialSample) {
        upsampledColor = box.center;
        upsampledWeight = 1.0;
        historyWeight = 0.0;
    }

    // AMD's RectifyHistory.
    float boxScaleT = max(clamp(velocity / 20.0, 0.0, 1.0),
                      max(clamp(0.75 - farthestDepth / 20.0, 0.0, 1.0),
                      max(1.0 - accumulation,
                      max(sqrt(reactive), shadingChange))));
    vec3 scaledSpread = box.spread * vec3(1.7, 1.0, 1.0) * mix(3.0, 1.0, boxScaleT);
    vec3 clampedSpread = max(scaledSpread, vec3(1.193e-7));
    vec3 transformedHistory = (historyColor - box.center) / clampedSpread;
    if (length(transformedHistory) > 1.0) {
        vec3 clippedHistory = normalize(transformedHistory) * scaledSpread + box.center;
        float historyContribution = max(lumaInstability, lockContribution) * accumulation * (1.0 - disoccluded);
        historyColor = mix(clippedHistory, historyColor, clamp(historyContribution, 0.0, 1.0));
    }

    // AMD's Accumulate.
    historyWeight *= float(historyWeight > FSR_FP16_MIN);
    historyWeight = max(FSR_EPSILON, historyWeight + upsampledWeight);
    float alpha = clamp(upsampledWeight / historyWeight, 0.0, 1.0);
    historyColor = fsr_ycocg_to_rgb(mix(historyColor, upsampledColor, alpha));
    historyColor = max(historyColor, vec3(0.0));

    historyOut = vec4(historyColor, lock);
#ifndef FSR3_SHARPEN
    fragColor = vec4(historyColor, 1.0);
#endif
}
