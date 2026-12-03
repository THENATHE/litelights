#version 330
#extension GL_ARB_separate_shader_objects : require

#include <litelights:upscale/fsr_common.glsl>

// FSR 1 EASU: edge-adaptive spatial upsampling from the render size to the window size
// (docs/FSR-DESIGN.md). Each output pixel reads the 12 input texels around it, finds the local
// edge's direction and strength from their luma, and weighs the texels with a Lanczos-like kernel
// stretched along the edge, clamped to the range of the four nearest (no ringing).
//
// Ported from AMD's FidelityFX SDK 1.1.4 (fsr1/ffx_fsr1.h, ffxFsrEasuFloat and its helpers).
// Copyright (C) 2024 Advanced Micro Devices, Inc. MIT licence; the full text ships in the jar as
// META-INF/AMD-FidelityFX-LICENSE.txt.
//
// AMD reads the 12 texels with four textureGather calls; here they are 12 texelFetch calls on the
// same texels, clamped to the image as a clamp-to-edge gather would be, so the result is the same.
// The input is anti-aliased, tonemapped, sRGB-encoded colour, as AMD asks for.

uniform sampler2D InputSampler;

// AMD's con1..con3 only place the four gathers; the texelFetch path needs con0 and the input's size.
layout(push_constant) uniform Easu {
    vec4 Con0;   // xy input pixels per output pixel, zw offset to the input pixel centre (AMD's con0)
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

vec3 easu_texel(ivec2 pixel, ivec2 size) {
    return texelFetch(InputSampler, clamp(pixel, ivec2(0), size - 1), 0).rgb;
}

// Simplest luma there is, times two (AMD's).
float easu_luma(vec3 color) {
    return color.b * 0.5 + (color.r * 0.5 + color.g);
}

// Adds one bilinear corner's share of the edge direction and length (AMD's fsrEasuSetFloat). The
// cross of texels is a above, b c d across and e below.
void easu_set(inout vec2 direction, inout float edgeLength, float weight,
              float lA, float lB, float lC, float lD, float lE) {
    float dc = lD - lC;
    float cb = lC - lB;
    float lengthX = fsr_approximate_reciprocal(max(abs(dc), abs(cb)));
    float directionX = lD - lB;
    direction.x += directionX * weight;
    lengthX = clamp(abs(directionX) * lengthX, 0.0, 1.0);
    lengthX *= lengthX;
    edgeLength += lengthX * weight;

    float ec = lE - lC;
    float ca = lC - lA;
    float lengthY = fsr_approximate_reciprocal(max(abs(ec), abs(ca)));
    float directionY = lE - lA;
    direction.y += directionY * weight;
    lengthY = clamp(abs(directionY) * lengthY, 0.0, 1.0);
    lengthY *= lengthY;
    edgeLength += lengthY * weight;
}

// One tap of the kernel (AMD's fsrEasuTapFloat): the offset rotated into the edge's frame and
// stretched, then AMD's sin-free Lanczos 2 approximation with an adjustable negative lobe.
void easu_tap(inout vec3 sum, inout float weightSum, vec2 offset, vec2 direction, vec2 stretch,
              float lobe, float clipping, vec3 color) {
    vec2 rotated = vec2(offset.x * direction.x + offset.y * direction.y,
                        offset.x * -direction.y + offset.y * direction.x);
    rotated *= stretch;
    float distanceSquared = min(dot(rotated, rotated), clipping);
    float base = (2.0 / 5.0) * distanceSquared - 1.0;
    float window = lobe * distanceSquared - 1.0;
    base *= base;
    window *= window;
    base = (25.0 / 16.0) * base - (25.0 / 16.0 - 1.0);
    float weight = base * window;
    sum += color * weight;
    weightSum += weight;
}

void main() {
    ivec2 size = textureSize(InputSampler, 0);
    vec2 position = floor(gl_FragCoord.xy) * Con0.xy + Con0.zw;
    vec2 cell = floor(position);
    vec2 fraction = position - cell;
    ivec2 f = ivec2(cell);

    //    b c
    //  e f g h
    //  i j k l
    //    n o
    vec3 b = easu_texel(f + ivec2(0, -1), size);
    vec3 c = easu_texel(f + ivec2(1, -1), size);
    vec3 e = easu_texel(f + ivec2(-1, 0), size);
    vec3 fc = easu_texel(f, size);
    vec3 g = easu_texel(f + ivec2(1, 0), size);
    vec3 h = easu_texel(f + ivec2(2, 0), size);
    vec3 i = easu_texel(f + ivec2(-1, 1), size);
    vec3 j = easu_texel(f + ivec2(0, 1), size);
    vec3 k = easu_texel(f + ivec2(1, 1), size);
    vec3 l = easu_texel(f + ivec2(2, 1), size);
    vec3 n = easu_texel(f + ivec2(0, 2), size);
    vec3 o = easu_texel(f + ivec2(1, 2), size);

    float bL = easu_luma(b);
    float cL = easu_luma(c);
    float eL = easu_luma(e);
    float fL = easu_luma(fc);
    float gL = easu_luma(g);
    float hL = easu_luma(h);
    float iL = easu_luma(i);
    float jL = easu_luma(j);
    float kL = easu_luma(k);
    float lL = easu_luma(l);
    float nL = easu_luma(n);
    float oL = easu_luma(o);

    // Direction and length, bilinearly from the four crosses round f, g, j and k.
    vec2 direction = vec2(0.0);
    float edgeLength = 0.0;
    easu_set(direction, edgeLength, (1.0 - fraction.x) * (1.0 - fraction.y), bL, eL, fL, gL, jL);
    easu_set(direction, edgeLength, fraction.x * (1.0 - fraction.y), cL, fL, gL, hL, kL);
    easu_set(direction, edgeLength, (1.0 - fraction.x) * fraction.y, fL, iL, jL, kL, nL);
    easu_set(direction, edgeLength, fraction.x * fraction.y, gL, jL, kL, lL, oL);

    // Normalise the direction, with a fallback where there is no gradient at all.
    vec2 directionSquared = direction * direction;
    float directionLength = directionSquared.x + directionSquared.y;
    bool noGradient = directionLength < 1.0 / 32768.0;
    directionLength = fsr_approximate_reciprocal_square_root(directionLength);
    directionLength = noGradient ? 1.0 : directionLength;
    direction.x = noGradient ? 1.0 : direction.x;
    direction *= directionLength;

    // From 0..2 to 0..1, shaped by squaring.
    edgeLength = edgeLength * 0.5;
    edgeLength *= edgeLength;

    // The kernel stretches from 1 to sqrt(2) along a diagonal edge, and shrinks across it.
    float diagonalStretch = (direction.x * direction.x + direction.y * direction.y)
        * fsr_approximate_reciprocal(max(abs(direction.x), abs(direction.y)));
    vec2 stretch = vec2(1.0 + (diagonalStretch - 1.0) * edgeLength, 1.0 - 0.5 * edgeLength);
    float lobe = 0.5 + ((1.0 / 4.0 - 0.04) - 0.5) * edgeLength;
    float clipping = fsr_approximate_reciprocal(lobe);

    vec3 nearestMin = min(fsr_min3(fc, g, j), k);
    vec3 nearestMax = max(fsr_max3(fc, g, j), k);

    vec3 sum = vec3(0.0);
    float weightSum = 0.0;
    easu_tap(sum, weightSum, vec2(0.0, -1.0) - fraction, direction, stretch, lobe, clipping, b);
    easu_tap(sum, weightSum, vec2(1.0, -1.0) - fraction, direction, stretch, lobe, clipping, c);
    easu_tap(sum, weightSum, vec2(-1.0, 1.0) - fraction, direction, stretch, lobe, clipping, i);
    easu_tap(sum, weightSum, vec2(0.0, 1.0) - fraction, direction, stretch, lobe, clipping, j);
    easu_tap(sum, weightSum, vec2(0.0, 0.0) - fraction, direction, stretch, lobe, clipping, fc);
    easu_tap(sum, weightSum, vec2(-1.0, 0.0) - fraction, direction, stretch, lobe, clipping, e);
    easu_tap(sum, weightSum, vec2(1.0, 1.0) - fraction, direction, stretch, lobe, clipping, k);
    easu_tap(sum, weightSum, vec2(2.0, 1.0) - fraction, direction, stretch, lobe, clipping, l);
    easu_tap(sum, weightSum, vec2(2.0, 0.0) - fraction, direction, stretch, lobe, clipping, h);
    easu_tap(sum, weightSum, vec2(1.0, 0.0) - fraction, direction, stretch, lobe, clipping, g);
    easu_tap(sum, weightSum, vec2(1.0, 2.0) - fraction, direction, stretch, lobe, clipping, o);
    easu_tap(sum, weightSum, vec2(0.0, 2.0) - fraction, direction, stretch, lobe, clipping, n);

    vec3 color = min(nearestMax, max(nearestMin, sum / weightSum));
    fragColor = vec4(color, 1.0);
}
