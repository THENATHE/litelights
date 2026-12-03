#ifndef LITELIGHTS_FSR3_GLSL
#define LITELIGHTS_FSR3_GLSL

#include <litelights:upscale/fsr_common.glsl>

// What every FSR 3 upscaler pass shares: the per-frame constants and AMD's common functions
// (docs/FSR-DESIGN.md has the passes and what replaces each compute-only part).
//
// Ported from AMD's FidelityFX SDK 1.1.4, FSR 3.1.4 upscaler (fsr3upscaler/ffx_fsr3upscaler_common.h
// and the constants of ffx_fsr3upscaler_callbacks_glsl.h). Copyright (C) 2024 Advanced Micro
// Devices, Inc. MIT licence; the full text ships in the jar as META-INF/AMD-FidelityFX-LICENSE.txt.
//
// Conventions, as AMD's: a motion vector is in uv units and points from where a surface is now to
// where it was last frame (previous uv = uv + motion). The jitter is in render pixels and is where
// the frame's samples sit relative to the unjittered image: the unjittered point u is drawn at
// u + jitter. Both are in LiteLights' texture space (the axes texCoord and texelFetch use), so no
// sign is flipped between backends. The input colour is LiteLights' sRGB-encoded [0, 1] colour,
// so AMD's LDR path is the one ported (no HDR tonemap round trip) and the exposure is 1.
//
// Every FSR 3 texture is made at exactly the size it covers and remade when that size changes
// (and the history is dropped then), so AMD's "max render size" and "previous frame render size"
// are always the render size, and its resource-size corrections fall away.

layout(push_constant) uniform Fsr3 {
    vec4 Sizes;      // xy render size, zw upscale (window) size, in pixels
    vec4 Jitters;    // xy this frame's jitter, zw last frame's, in render pixels
    vec4 Frame;      // x jitter sequence length, y frames since the history began (0 on a reset), z 1 when last frame's dilated depth can be read, w unused
    vec4 Tuning;     // x velocity factor, y reactiveness scale, z shading change scale, w accumulation added per frame
    vec4 Tuning2;    // x lowest accumulation after a disocclusion, yz last frame's view-depth terms (its inverse view-projection's [2][3] and [3][3]), w unused
};

// AMD's channels of the dilated reactive masks.
const int FSR_REACTIVE = 0;
const int FSR_DISOCCLUSION = 1;
const int FSR_SHADING_CHANGE = 2;
const int FSR_ACCUMULATION = 3;

// AMD's constants (ffx_fsr3upscaler_common.h).
const float FSR_RECONSTRUCTED_DEPTH_BILINEAR_WEIGHT_THRESHOLD = FSR_EPSILON * 10.0;
const float FSR_UPSAMPLE_LANCZOS_WEIGHT_SCALE = 1.0 / 16.0;
const float FSR_AVERAGE_LANCZOS_WEIGHT_PER_FRAME = 0.74 * FSR_UPSAMPLE_LANCZOS_WEIGHT_SCALE;
const float FSR_LOCK_THRESHOLD = 1.0;
const float FSR_LOCK_MAX = 2.0;

ivec2 fsr_render_size() {
    return ivec2(Sizes.xy);
}

ivec2 fsr_upscale_size() {
    return ivec2(Sizes.zw);
}

vec2 fsr_downscale_factor() {
    return Sizes.xy / Sizes.zw;
}

vec2 fsr_jitter() {
    return Jitters.xy;
}

vec2 fsr_previous_jitter() {
    return Jitters.zw;
}

float fsr_jitter_sequence_length() {
    return Frame.x;
}

float fsr_frame_index() {
    return Frame.y;
}

bool fsr_previous_depth_valid() {
    return Frame.z > 0.5;
}

float fsr_velocity_factor() {
    return Tuning.x;
}

float fsr_reactiveness_scale() {
    return Tuning.y;
}

float fsr_shading_change_scale() {
    return Tuning.z;
}

float fsr_accumulation_added_per_frame() {
    return Tuning.w;
}

float fsr_min_disocclusion_accumulation() {
    return Tuning2.x;
}

// The shading change pyramid's base is half the render size (AMD's ShadingChangeRenderSize).
ivec2 fsr_shading_change_size() {
    return ivec2(Sizes.xy * 0.5);
}

// One block is one metre, so view depths in blocks are AMD's depths in metres.
float fsr_reconstructed_depth_motion_threshold(float nearestDepthInMeters) {
    return mix(0.25, 0.75, clamp(nearestDepthInMeters / 100.0, 0.0, 1.0));
}

// Motion as pixels a frame at 3840 x 2160, the scale every FSR threshold is set in.
float fsr_4k_velocity(vec2 motion) {
    return length(motion * vec2(3840.0, 2160.0));
}

// The window pixel a render pixel's sample lands in (AMD's ComputeHrPosFromLrPos).
ivec2 fsr_upscale_pixel_of(ivec2 renderPixel) {
    vec2 unjittered = vec2(renderPixel) + 0.5 - fsr_jitter();
    return ivec2(floor(unjittered / Sizes.xy * Sizes.zw));
}

// The render pixel whose sample lands in this window pixel, or (-1, -1) when none does: the
// inverse of fsr_upscale_pixel_of. The render size is never larger than the window size, so at
// most one does. AMD scatters each render pixel's new lock into the window pixel it lands in; a
// fragment pass can't scatter, so the window pixel gathers it instead, from the one render pixel
// that would have written it (FsrLockGatherTest checks the inverse against the forward map).
ivec2 fsr_render_pixel_landing_in(ivec2 upscalePixel) {
    vec2 scale = Sizes.zw / Sizes.xy;
    vec2 first = ceil(vec2(upscalePixel) / scale - 0.5 + fsr_jitter());
    ivec2 found = ivec2(-1);
    // Floating-point rounding can put the exact answer one either side of the estimate; the forward
    // map, computed exactly as AMD computes it, decides.
    for (int step = -1; step <= 1; step++) {
        ivec2 candidate = ivec2(first) + ivec2(step);
        ivec2 landing = fsr_upscale_pixel_of(candidate);
        if (landing.x == upscalePixel.x && found.x < 0) {
            found.x = candidate.x;
        }
        if (landing.y == upscalePixel.y && found.y < 0) {
            found.y = candidate.y;
        }
    }
    return any(lessThan(found, ivec2(0))) || !fsr_is_on_screen(found, fsr_render_size()) ? ivec2(-1) : found;
}

#endif
