#version 330
#extension GL_ARB_separate_shader_objects : require

#include <litelights:upscale/fsr_common.glsl>

// FSR 3: the next level of the shading change pyramid, each texel the mean of 2x2 of the level
// above, as AMD's SPD reduces it (docs/FSR-DESIGN.md). Drawn twice, for a quarter and an eighth
// of the render size.
//
// Ported from AMD's FidelityFX SDK 1.1.4, FSR 3.1.4 upscaler (SpdReduce4 in
// fsr3upscaler/ffx_fsr3upscaler_shading_change_pyramid.h). Copyright (C) 2024 Advanced Micro
// Devices, Inc. MIT licence; the full text ships in the jar as META-INF/AMD-FidelityFX-LICENSE.txt.

uniform sampler2D LevelAboveSampler;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 levelOut;   // RG16F

void main() {
    ivec2 size = textureSize(LevelAboveSampler, 0);
    ivec2 corner = ivec2(gl_FragCoord.xy) * 2;
    vec2 sum = vec2(0.0);
    for (int index = 0; index < 4; index++) {
        sum += texelFetch(LevelAboveSampler, fsr_clamp_load(corner, fsr_bilinear_offset(index), size), 0).rg;
    }
    levelOut = vec4(sum * 0.25, 0.0, 0.0);
}
