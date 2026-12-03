#version 330
#extension GL_ARB_separate_shader_objects : require

#include <litelights:upscale/fsr_common.glsl>

// FSR 3's reactive mask from what translucent surfaces changed (docs/FSR-DESIGN.md, reactive mask
// source 1): water's copy of the opaque scene, taken before translucent terrain, against the finished
// picture. Where water, glass, ice, particles or weather drawn after the copy changed a pixel, its
// motion isn't the camera motion FSR reprojects with, so FSR should lean on this frame there.
//
// After AMD's GenerateReactive pass (FidelityFX SDK 1.1.4, ffx_fsr3upscaler_autogen_reactive_pass,
// MIT; the full licence text ships as META-INF/AMD-FidelityFX-LICENSE.txt): the largest channel's
// change, scaled, then thresholded to a fixed value. LiteLights' picture is already [0, 1], so AMD's
// optional tonemap is left out.

uniform sampler2D OpaqueSampler;
uniform sampler2D FinalSampler;

layout(push_constant) uniform Reactive {
    vec4 Settings;   // x scale, y threshold, z value written at or above the threshold, w unused
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 reactiveOut;   // R8

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec3 before = texelFetch(OpaqueSampler, pixel, 0).rgb;
    vec3 after = texelFetch(FinalSampler, pixel, 0).rgb;
    vec3 change = abs(after - before);
    float reactive = fsr_max3(change.r, change.g, change.b) * Settings.x;
    reactiveOut = vec4(reactive < Settings.y ? 0.0 : Settings.z, 0.0, 0.0, 0.0);
}
