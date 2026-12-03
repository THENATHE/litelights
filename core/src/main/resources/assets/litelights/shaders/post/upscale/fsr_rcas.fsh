#version 330
#extension GL_ARB_separate_shader_objects : require

#include <litelights:upscale/fsr_common.glsl>

// RCAS: robust contrast-adaptive sharpening at the window size (docs/FSR-DESIGN.md). Shared by
// FSR 1 (after EASU) and FSR 3 (on the accumulated picture, as AMD's FSR 3 does when sharpening is
// on). A five-texel cross; the negative lobe is solved for the most sharpening that can't clip the
// colour out of the neighbours' range, scaled by Sharpness, and lowered where the cross looks like
// noise rather than an edge.
//
// Ported from AMD's FidelityFX SDK 1.1.4 (fsr1/ffx_fsr1.h, FsrRcasF with FSR_RCAS_DENOISE, as both
// fsr1/ffx_fsr1_rcas.h and fsr3upscaler/ffx_fsr3upscaler_rcas.h build it). Copyright (C) 2024
// Advanced Micro Devices, Inc. MIT licence; the full text ships in the jar as
// META-INF/AMD-FidelityFX-LICENSE.txt.
//
// FSR 3's version multiplies by the exposure before and divides after; LiteLights' input has no
// exposure (1), so the two are the same filter.

uniform sampler2D InputSampler;

layout(push_constant) uniform Rcas {
    vec4 Config;   // x sharpness as a linear weight (AMD's con.x: 2^-stops), yzw unused
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

// AMD's limit on the negative lobe, at the edge of looking unnatural.
const float RCAS_LIMIT = 0.25 - (1.0 / 16.0);

float rcas_luma(vec3 color) {
    return color.b * 0.5 + (color.r * 0.5 + color.g);
}

void main() {
    ivec2 size = textureSize(InputSampler, 0);
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    //    b
    //  d e f
    //    h
    vec3 b = texelFetch(InputSampler, fsr_clamp_load(pixel, ivec2(0, -1), size), 0).rgb;
    vec3 d = texelFetch(InputSampler, fsr_clamp_load(pixel, ivec2(-1, 0), size), 0).rgb;
    vec3 e = texelFetch(InputSampler, pixel, 0).rgb;
    vec3 f = texelFetch(InputSampler, fsr_clamp_load(pixel, ivec2(1, 0), size), 0).rgb;
    vec3 h = texelFetch(InputSampler, fsr_clamp_load(pixel, ivec2(0, 1), size), 0).rgb;

    float bL = rcas_luma(b);
    float dL = rcas_luma(d);
    float eL = rcas_luma(e);
    float fL = rcas_luma(f);
    float hL = rcas_luma(h);

    // Noise detection: a high-pass normalised by the local contrast.
    float noise = 0.25 * bL + 0.25 * dL + 0.25 * fL + 0.25 * hL - eL;
    noise = clamp(abs(noise) * fsr_approximate_reciprocal_medium(
        fsr_max3(fsr_max3(bL, dL, eL), fL, hL) - fsr_min3(fsr_min3(bL, dL, eL), fL, hL)), 0.0, 1.0);
    noise = -0.5 * noise + 1.0;

    vec3 ringMin = min(fsr_min3(b, d, f), h);
    vec3 ringMax = max(fsr_max3(b, d, f), h);

    // Where the lobe would clip the result below 0 or above 1; these need full-precision divides.
    vec2 peak = vec2(1.0, -4.0);
    vec3 hitMin = ringMin / (4.0 * ringMax);
    vec3 hitMax = (peak.x - ringMax) / (4.0 * ringMin + peak.y);
    vec3 lobes = max(-hitMin, hitMax);
    float lobe = max(-RCAS_LIMIT, min(fsr_max3(lobes.r, lobes.g, lobes.b), 0.0)) * Config.x;
    lobe *= noise;

    // The resolve needs AMD's medium-precision reciprocal to avoid visible tonal shifts.
    float reciprocal = fsr_approximate_reciprocal_medium(4.0 * lobe + 1.0);
    vec3 color = (lobe * b + lobe * d + lobe * h + lobe * f + e) * reciprocal;
    fragColor = vec4(color, 1.0);
}
