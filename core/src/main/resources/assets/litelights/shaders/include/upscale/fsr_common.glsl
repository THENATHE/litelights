#ifndef LITELIGHTS_FSR_COMMON_GLSL
#define LITELIGHTS_FSR_COMMON_GLSL

// Helpers shared by the FSR 1 and FSR 3 passes (docs/FSR-DESIGN.md).
//
// Ported from AMD's FidelityFX SDK 1.1.4 (ffx_core_gpu_common.h, fsr3upscaler/ffx_fsr3upscaler_common.h,
// fsr3upscaler/ffx_fsr3upscaler_sample.h). Copyright (C) 2024 Advanced Micro Devices, Inc. MIT licence;
// the full text ships in the jar as META-INF/AMD-FidelityFX-LICENSE.txt.
//
// Every texel read goes through texelFetch or textureLod: the game's OpenGL backend hands the driver
// GLSL 3.30, where textureGather would need an extension the game never asks for.

const float FSR_FP16_MIN = 6.10e-05;
const float FSR_FP16_MAX = 65504.0;
const float FSR_EPSILON = FSR_FP16_MIN;
const float FSR_FP32_MAX = 3.402823466e+38;
const float FSR_FP32_MIN = 1.175494351e-38;

// AMD's bit-trick approximations, kept so the filters weigh exactly as AMD's do.
float fsr_approximate_reciprocal(float value) {
    return uintBitsToFloat(0x7ef07ebbu - floatBitsToUint(value));
}

float fsr_approximate_reciprocal_medium(float value) {
    float estimate = uintBitsToFloat(0x7ef19fffu - floatBitsToUint(value));
    return estimate * (-estimate * value + 2.0);
}

float fsr_approximate_reciprocal_square_root(float value) {
    return uintBitsToFloat(0x5f347d74u - (floatBitsToUint(value) >> 1u));
}

float fsr_min3(float a, float b, float c) {
    return min(a, min(b, c));
}

float fsr_max3(float a, float b, float c) {
    return max(a, max(b, c));
}

vec3 fsr_min3(vec3 a, vec3 b, vec3 c) {
    return min(a, min(b, c));
}

vec3 fsr_max3(vec3 a, vec3 b, vec3 c) {
    return max(a, max(b, c));
}

vec3 fsr_rgb_to_ycocg(vec3 rgb) {
    return vec3(0.25 * rgb.r + 0.5 * rgb.g + 0.25 * rgb.b,
                0.5 * rgb.r - 0.5 * rgb.b,
                -0.25 * rgb.r + 0.5 * rgb.g - 0.25 * rgb.b);
}

vec3 fsr_ycocg_to_rgb(vec3 ycocg) {
    return vec3(ycocg.x + ycocg.y - ycocg.z, ycocg.x + ycocg.z, ycocg.x - ycocg.y - ycocg.z);
}

float fsr_rgb_to_luma(vec3 rgb) {
    return dot(rgb, vec3(0.2126, 0.7152, 0.0722));
}

float fsr_min_divided_by_max(float a, float b, float onZero) {
    float largest = max(a, b);
    return largest != 0.0 ? min(a, b) / largest : onZero;
}

float fsr_min_divided_by_max(float a, float b) {
    return fsr_min_divided_by_max(a, b, 0.0);
}

bool fsr_is_uv_inside(vec2 uv) {
    return uv.x >= 0.0 && uv.x <= 1.0 && uv.y >= 0.0 && uv.y <= 1.0;
}

bool fsr_is_on_screen(ivec2 pixel, ivec2 size) {
    return all(lessThan(uvec2(pixel), uvec2(size)));
}

ivec2 fsr_clamp_load(ivec2 pixel, ivec2 offset, ivec2 size) {
    return clamp(pixel + offset, ivec2(0), size - 1);
}

// A coordinate for a filtered read that never blends in texels past the image's edge. LiteLights'
// textures are always exactly the image's size, so AMD's separate resource size is the same here.
vec2 fsr_clamp_uv(vec2 uv, ivec2 imageSize) {
    vec2 location = uv * vec2(imageSize);
    return clamp(location, vec2(0.5), vec2(imageSize) - 0.5) / vec2(imageSize);
}

// The four texels a bilinear read at uv touches, and their weights.
struct FsrBilinear {
    ivec2 basePixel;
    vec4 weights;   // (0, 0), (1, 0), (0, 1), (1, 1) from basePixel
};

FsrBilinear fsr_bilinear(vec2 uv, ivec2 size) {
    vec2 position = uv * vec2(size) - 0.5;
    FsrBilinear data;
    data.basePixel = ivec2(floor(position));
    vec2 fraction = fract(position);
    data.weights = vec4((1.0 - fraction.x) * (1.0 - fraction.y), fraction.x * (1.0 - fraction.y),
                        (1.0 - fraction.x) * fraction.y, fraction.x * fraction.y);
    return data;
}

ivec2 fsr_bilinear_offset(int index) {
    return ivec2(index & 1, index >> 1);
}

float fsr_lanczos2(float x) {
    const float PI = 3.141592653589793;
    x = min(abs(x), 2.0);
    return x < FSR_EPSILON ? 1.0 : (sin(PI * x) / (PI * x)) * (sin(0.5 * PI * x) / (0.5 * PI * x));
}

// Lanczos 2 from the squared distance, without sin(): AMD's approximation, clamped to the window.
float fsr_lanczos2_approx_sq(float distanceSquared) {
    distanceSquared = min(distanceSquared, 4.0);
    float a = (2.0 / 5.0) * distanceSquared - 1.0;
    float b = (1.0 / 4.0) * distanceSquared - 1.0;
    return ((25.0 / 16.0) * a * a - (25.0 / 16.0 - 1.0)) * (b * b);
}

#endif
