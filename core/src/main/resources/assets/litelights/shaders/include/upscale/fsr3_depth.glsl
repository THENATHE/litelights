#ifndef LITELIGHTS_FSR3_DEPTH_GLSL
#define LITELIGHTS_FSR3_DEPTH_GLSL

#include <litelights:post_common.glsl>
#include <litelights:upscale/fsr3.glsl>

// LiteLights' side of FSR 3's depth and motion (docs/FSR-DESIGN.md): what AMD's SDK takes as
// inputs from the game, made here from the depth and the frame's matrices.
//
// Depth is reversed, as the main target holds it: 0 is the sky, nearer is larger (AMD's "inverted
// depth" option). View depths are in blocks, which FSR reads as metres. The sky has no depth; it
// reads as FSR_FP16_MAX, the value AMD clamps every depth in metres to.

// View depth in blocks of a device depth, through this frame's projection. Its depth row is the same
// for every pixel (bobbing, nausea and the view's rotation don't touch it), so the inverse matrix's
// w row is enough, as in post/taa.fsh.
float fsr_view_depth_through(float deviceDepth, float depthTerm, float constantTerm) {
    if (deviceDepth <= 0.0) {
        return FSR_FP16_MAX;
    }
#ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
    float ndcZ = deviceDepth;
#else
    float ndcZ = deviceDepth * 2.0 - 1.0;
#endif
    return min(1.0 / max(depthTerm * ndcZ + constantTerm, 1.0e-9), FSR_FP16_MAX);
}

float fsr_view_depth(float deviceDepth) {
    return fsr_view_depth_through(deviceDepth, LiteInverseViewProjection[2][3], LiteInverseViewProjection[3][3]);
}

// The same through last frame's projection, whose two terms Java keeps for one frame (Tuning2.yz).
float fsr_previous_view_depth(float deviceDepth) {
    return fsr_view_depth_through(deviceDepth, Tuning2.y, Tuning2.z);
}

// Where the surface seen at uv (unjittered) with this device depth was on last frame's screen, in uv,
// and its view depth then: camera movement only. The sky is a direction, so it moves with the
// view's turn and never with the camera's position.
vec3 fsr_previous_position_of(vec2 uv, float deviceDepth) {
    vec4 clip = deviceDepth <= 0.0
        ? LiteViewProjectionPrev * vec4(lite_view_direction(uv), 0.0)
        : LiteViewProjectionPrev * vec4(lite_position_from_depth(uv, deviceDepth), 1.0);
    if (clip.w <= 1.0e-6) {
        return vec3(uv, FSR_FP16_MAX);
    }
    float previousViewDepth = deviceDepth <= 0.0 ? FSR_FP16_MAX : min(clip.w, FSR_FP16_MAX);
    return vec3(clip.xy / clip.w * 0.5 + 0.5, previousViewDepth);
}

// AMD's motion vector for a render pixel: from where its sample sits in the unjittered image now to
// where that surface was last frame. The sample of pixel p is drawn at the unjittered point
// p + 0.5 - jitter, so that is the point reprojected.
vec2 fsr_camera_motion(ivec2 renderPixel, float deviceDepth) {
    vec2 uv = (vec2(renderPixel) + 0.5 - fsr_jitter()) / Sizes.xy;
    return fsr_previous_position_of(uv, deviceDepth).xy - uv;
}

#endif
