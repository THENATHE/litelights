#version 330
#extension GL_ARB_separate_shader_objects : require

#include <litelights:upscale/fsr3.glsl>

// FSR 3, at the render size: keeps each pixel's last four lumas and flags a pixel that flickers
// back to an earlier value (a sub-pixel detail stepping through the jitter sequence), so the
// accumulation can keep its history there instead of clipping it (docs/FSR-DESIGN.md).
//
// Ported from AMD's FidelityFX SDK 1.1.4, FSR 3.1.4 upscaler (fsr3upscaler/ffx_fsr3upscaler_luma_instability.h).
// Copyright (C) 2024 Advanced Micro Devices, Inc. MIT licence; the full text ships in the jar as
// META-INF/AMD-FidelityFX-LICENSE.txt.
//
// AMD's version also reads the farthest depth and hands it to a function that never uses it; that
// read is left out. Exposure is 1, so its multiplies and divides are left out too.

uniform sampler2D DilatedMotionSampler;
uniform sampler2D DilatedMasksSampler;
uniform sampler2D CurrentLumaSampler;
uniform sampler2D PreviousLumaHistorySampler;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 lumaHistoryOut;       // RGBA16F: lumas of the last four frames, newest first
layout(location = 1) out vec4 lumaInstabilityOut;   // R16F

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    ivec2 renderSize = fsr_render_size();
    vec4 lumaHistory = vec4(0.0);
    float instability = 0.0;

    vec2 motion = texelFetch(DilatedMotionSampler, pixel, 0).xy;
    vec2 uv = (vec2(pixel) + 0.5) / Sizes.xy;
    vec2 currentJitteredUv = uv + fsr_jitter() / Sizes.xy;
    vec2 previousJitteredUv = uv + fsr_previous_jitter() / Sizes.xy;
    vec2 reprojected = previousJitteredUv + motion;

    if (fsr_is_uv_inside(reprojected)) {
        vec2 currentUv = fsr_clamp_uv(currentJitteredUv, renderSize);
        vec4 masks = textureLod(DilatedMasksSampler, currentUv, 0.0);
        float reactive = clamp(masks[FSR_REACTIVE], 0.0, 1.0);
        float disoccluded = clamp(masks[FSR_DISOCCLUSION], 0.0, 1.0);
        float shadingChange = clamp(masks[FSR_SHADING_CHANGE], 0.0, 1.0);
        float accumulation = clamp(masks[FSR_ACCUMULATION], 0.0, 1.0);

        if (accumulation > 0.9) {
            float luma = textureLod(CurrentLumaSampler, currentUv, 0.0).r;
            lumaHistory = textureLod(PreviousLumaHistorySampler, fsr_clamp_uv(reprojected, renderSize), 0.0);

            // AMD's ComputeLumaInstabilityFactor: does this frame's luma move back toward one of the
            // three before last, in the same direction it moved away from last frame's?
            float differenceToLast = luma - lumaHistory[0];
            float similarityToLast = fsr_min_divided_by_max(luma, lumaHistory[0], 1.0);
            float bestSimilarity = similarityToLast;
            float flicker = 0.0;
            if (similarityToLast < 1.0) {
                for (int older = 1; older <= 3; older++) {
                    float difference = luma - lumaHistory[older];
                    float similarity = fsr_min_divided_by_max(luma, lumaHistory[older]);
                    if (sign(differenceToLast) == sign(difference)) {
                        bestSimilarity = max(bestSimilarity, similarity);
                    }
                }
                flicker = float(bestSimilarity > similarityToLast);
            }
            lumaHistory = vec4(luma, lumaHistory.xyz);
            instability = flicker * float(lumaHistory[3] != 0.0);

            float velocityWeight = 1.0 - clamp(fsr_4k_velocity(motion) / 20.0, 0.0, 1.0);
            instability *= velocityWeight * (1.0 - disoccluded) * (1.0 - reactive) * (1.0 - shadingChange);
        }
    }

    lumaHistoryOut = lumaHistory;
    lumaInstabilityOut = vec4(instability, 0.0, 0.0, 0.0);
}
