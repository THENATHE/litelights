#version 330
#extension GL_ARB_separate_shader_objects : require

#include <litelights:upscale/fsr3.glsl>

// FSR 3, at half the render size: how much the shading changed here since last frame, from the
// first three levels of the shading change pyramid (docs/FSR-DESIGN.md). A level counts where its
// mean difference and its mean sign agree (a change in one direction over the area), so noise that
// flips sign from pixel to pixel cancels out.
//
// Ported from AMD's FidelityFX SDK 1.1.4, FSR 3.1.4 upscaler (fsr3upscaler/ffx_fsr3upscaler_shading_change.h).
// Copyright (C) 2024 Advanced Micro Devices, Inc. MIT licence; the full text ships in the jar as
// META-INF/AMD-FidelityFX-LICENSE.txt.
//
// AMD reads the three levels as mips of one texture with textureLod; here they are three textures
// of the same sizes (a half, a quarter and an eighth of the render size, each rounded down), read
// at the same uv with the same bilinear filter, which reads the same texels.

uniform sampler2D Level0Sampler;
uniform sampler2D Level1Sampler;
uniform sampler2D Level2Sampler;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 shadingChangeOut;   // R8

float level_change(sampler2D level, vec2 uv) {
    vec2 value = textureLod(level, uv, 0.0).rg;
    return abs(value.x * value.y);
}

void main() {
    ivec2 size = fsr_shading_change_size();
    vec2 uv = (floor(gl_FragCoord.xy) + 0.5) / vec2(size);
    vec2 jitteredUv = uv + fsr_jitter() / Sizes.xy;
    vec2 levelUv = fsr_clamp_uv(jitteredUv, size);

    // AMD's loop multiplies by a scale of 1 + start / count, which is 1 with its start at level 0.
    float samples[3] = float[3](level_change(Level0Sampler, levelUv), level_change(Level1Sampler, levelUv),
                                level_change(Level2Sampler, levelUv));
    float shadingChange = 0.0;
    for (int level = 0; level < 3; level++) {
        if (samples[level] > 0.0) {
            shadingChange = max(shadingChange, samples[level]);
        }
    }
    shadingChangeOut = vec4(clamp(shadingChange, 0.0, 1.0), 0.0, 0.0, 0.0);
}
