#version 330
#extension GL_ARB_separate_shader_objects : require

#include <litelights:upscale/fsr3_depth.glsl>

// FSR 3, at half the render size: the first level of both of AMD's pyramids, which are built with
// SPD (its single-pass downsampler) in compute (docs/FSR-DESIGN.md).
//
// - Farthest depth, level 1: the mean over each 2x2 of the pixels' depth in metres. AMD's luminance
//   pyramid also carries log luma down to 1x1 for auto exposure; LiteLights' colour is already
//   exposed (sRGB [0, 1]) and FSR's own auto exposure is off, so only this level is ever read.
// - Shading change, level 0: for each pixel, the smallest signed relative difference between this
//   frame's five lumas around it and last frame's five where it was, both sorted, and its sign;
//   the mean of those over each 2x2.
//
// SPD reduces every level as the mean of 2x2 of the level above, so each level here is exactly
// what SPD's level is, without its group-shared memory and atomic counter.
//
// Ported from AMD's FidelityFX SDK 1.1.4, FSR 3.1.4 upscaler (fsr3upscaler/ffx_fsr3upscaler_luma_pyramid.h,
// ffx_fsr3upscaler_shading_change_pyramid.h). Copyright (C) 2024 Advanced Micro Devices, Inc. MIT
// licence; the full text ships in the jar as META-INF/AMD-FidelityFX-LICENSE.txt.

uniform sampler2D DepthSampler;
uniform sampler2D DilatedMotionSampler;
uniform sampler2D CurrentLumaSampler;
uniform sampler2D PreviousLumaSampler;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 farthestDepthOut;   // R16F
layout(location = 1) out vec4 shadingChangeOut;   // RG16F: mean signed difference, mean sign

const int SET_SIZE = 5;
const ivec2 SET_OFFSETS[SET_SIZE] = ivec2[SET_SIZE](ivec2(0, 0), ivec2(-1, 0), ivec2(1, 0), ivec2(0, -1), ivec2(0, 1));

void compare_swap(inout float samples[SET_SIZE], int i, int j) {
    float low = min(samples[i], samples[j]);
    samples[j] = max(samples[i], samples[j]);
    samples[i] = low;
}

// AMD's sorting network for five.
void sort_set(inout float samples[SET_SIZE]) {
    compare_swap(samples, 0, 3);
    compare_swap(samples, 1, 4);
    compare_swap(samples, 0, 2);
    compare_swap(samples, 1, 3);
    compare_swap(samples, 0, 1);
    compare_swap(samples, 2, 4);
    compare_swap(samples, 1, 2);
    compare_swap(samples, 3, 4);
    compare_swap(samples, 2, 3);
}

// AMD's ComputeMinimumDifference: walks both sorted sets together for the pair closest in ratio.
// AMD's walk can step one past the end of a set on its last steps; that read is clamped here (it
// only happens once the answer is already found).
float minimum_difference(float current[SET_SIZE], float previous[SET_SIZE]) {
    float minimumDifference = FSR_FP16_MAX - 1.0;
    int a = 0;
    int b = 0;
    sort_set(current);
    sort_set(previous);
    float largest = min(current[SET_SIZE - 1], previous[SET_SIZE - 1]);
    if (largest > FSR_FP32_MIN) {
        for (int step = 0; step < SET_SIZE && minimumDifference < FSR_FP16_MAX; step++) {
            float difference = current[min(a, SET_SIZE - 1)] - previous[min(b, SET_SIZE - 1)];
            if (abs(difference) > FSR_FP16_MIN) {
                float currentValue = current[min(a, SET_SIZE - 1)];
                float previousValue = previous[min(b, SET_SIZE - 1)];
                difference = sign(difference) * (1.0 - fsr_min_divided_by_max(currentValue, previousValue));
                minimumDifference = abs(difference) < abs(minimumDifference) ? difference : minimumDifference;
                a += int(currentValue < previousValue);
                b += int(current[min(a, SET_SIZE - 1)] >= previousValue);
            } else {
                minimumDifference = FSR_FP16_MAX;
            }
        }
    }
    return minimumDifference * float(minimumDifference < FSR_FP16_MAX - 1.0);
}

// AMD's ComputeDiff for one render pixel.
float luma_difference(ivec2 pixel) {
    ivec2 renderSize = fsr_render_size();
    vec2 motion = texelFetch(DilatedMotionSampler, pixel, 0).xy;
    vec2 uv = (vec2(pixel) + 0.5) / Sizes.xy;

    float current[SET_SIZE];
    ivec2 currentBase = ivec2(floor((uv + fsr_jitter() / Sizes.xy) * Sizes.xy));
    for (int index = 0; index < SET_SIZE; index++) {
        float luma = texelFetch(CurrentLumaSampler, fsr_clamp_load(currentBase, SET_OFFSETS[index], renderSize), 0).r;
        current[index] = max(luma, FSR_EPSILON);
    }

    vec2 reprojected = uv + fsr_previous_jitter() / Sizes.xy + motion;
    if (!fsr_is_uv_inside(reprojected)) {
        return 0.0;
    }
    float previous[SET_SIZE];
    ivec2 previousBase = ivec2(floor(reprojected * Sizes.xy));
    for (int index = 0; index < SET_SIZE; index++) {
        float luma = texelFetch(PreviousLumaSampler, fsr_clamp_load(previousBase, SET_OFFSETS[index], renderSize), 0).r;
        previous[index] = max(luma, FSR_EPSILON);
    }
    return minimum_difference(current, previous);
}

void main() {
    ivec2 renderSize = fsr_render_size();
    ivec2 corner = ivec2(gl_FragCoord.xy) * 2;
    float depthSum = 0.0;
    vec2 changeSum = vec2(0.0);
    for (int index = 0; index < 4; index++) {
        ivec2 pixel = fsr_clamp_load(corner, fsr_bilinear_offset(index), renderSize);
        depthSum += fsr_view_depth(texelFetch(DepthSampler, pixel, 0).r);
        float difference = luma_difference(pixel);
        changeSum += vec2(difference, difference != 0.0 ? sign(difference) : 0.0);
    }
    farthestDepthOut = vec4(depthSum * 0.25, 0.0, 0.0, 0.0);
    shadingChangeOut = vec4(changeSum * 0.25, 0.0, 0.0);
}
