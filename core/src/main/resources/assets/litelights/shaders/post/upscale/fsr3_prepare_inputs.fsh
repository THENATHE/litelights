#version 330
#extension GL_ARB_separate_shader_objects : require

#include <litelights:upscale/fsr3_depth.glsl>

// FSR 3's first pass, at the render size: the dilated depth and motion, and the frame's luma
// (docs/FSR-DESIGN.md). Each pixel takes the nearest depth of its 3x3 and that pixel's motion, so a
// thin near edge carries its own motion over the background around it.
//
// Ported from AMD's FidelityFX SDK 1.1.4, FSR 3.1.4 upscaler (fsr3upscaler/ffx_fsr3upscaler_prepare_inputs.h).
// Copyright (C) 2024 Advanced Micro Devices, Inc. MIT licence; the full text ships in the jar as
// META-INF/AMD-FidelityFX-LICENSE.txt.
//
// What differs from AMD's compute pass:
// - The motion vectors are made here from the depth and last frame's view-projection (camera
//   motion only), at the nearest pixel, instead of read from a motion texture the game doesn't have.
// - AMD also scatters each pixel's nearest depth into the previous frame's footprint with an atomic
//   max (the "reconstructed previous depth"). Fragment passes can't scatter, so nothing is written
//   for it: last frame's dilated depth is kept instead (the two dilated depth textures take turns),
//   and the disocclusion test reads it by gathering (fsr3_prepare_reactivity.fsh).
// - AMD writes the centre pixel's depth in metres for its luminance pyramid ("farthest depth"; its
//   nearest search never changes that value from the centre's). Only the pyramid's first level is
//   ever read, so it is made straight from the depth at half size (fsr3_depth_and_change.fsh).

uniform sampler2D DepthSampler;
uniform sampler2D ColorSampler;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 dilatedDepthOut;    // R32F: the 3x3's nearest device depth
layout(location = 1) out vec4 dilatedMotionOut;   // RG16F: that pixel's motion, in uv
layout(location = 2) out vec4 currentLumaOut;     // R16F: luma of this pixel's colour

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    ivec2 renderSize = fsr_render_size();

    // AMD's FindDepthExtents, reversed depth: the largest value is the nearest. Its sample order is
    // kept, so ties go to the same pixel.
    const ivec2 offsets[9] = ivec2[9](ivec2(0, 0), ivec2(1, 0), ivec2(0, 1), ivec2(0, -1), ivec2(-1, 0),
                                      ivec2(-1, 1), ivec2(1, 1), ivec2(-1, -1), ivec2(1, -1));
    float nearest = texelFetch(DepthSampler, pixel, 0).r;
    ivec2 nearestPixel = pixel;
    for (int index = 1; index < 9; index++) {
        ivec2 neighbour = pixel + offsets[index];
        if (fsr_is_on_screen(neighbour, renderSize)) {
            float depth = texelFetch(DepthSampler, neighbour, 0).r;
            if (depth > nearest) {
                nearest = depth;
                nearestPixel = neighbour;
            }
        }
    }

    vec2 motion = fsr_camera_motion(nearestPixel, nearest);
    vec3 color = max(vec3(0.0), texelFetch(ColorSampler, pixel, 0).rgb);

    dilatedDepthOut = vec4(nearest, 0.0, 0.0, 0.0);
    dilatedMotionOut = vec4(motion, 0.0, 0.0);
    currentLumaOut = vec4(fsr_rgb_to_luma(color), 0.0, 0.0, 0.0);
}
