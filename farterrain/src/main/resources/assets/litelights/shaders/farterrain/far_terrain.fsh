#version 330
#extension GL_ARB_separate_shader_objects : require

// The far-terrain pass (render.feature.farterrain.FarTerrainPass). Reads a copy of the target and
// its depth, and puts far shadows on LiteLights' own terrain past the shadow map, and ambient
// occlusion on the far land, under the fog it already has. Every other pixel is discarded. The
// main target's alpha (the emissive mask) is written back as it was.

#include <litelights:farterrain/far_light.glsl>

uniform sampler2D SceneColor;
uniform sampler2D SceneDepth;
uniform sampler2D LightmapSampler;
// Far shadows at half resolution: r visibility, g distance from the camera in blocks (for the
// depth-aware upsample), b how open to the sky round it (ambient occlusion).
uniform sampler2D FarShadowSampler;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

// The far shadow (x) and ambient occlusion (y) at a pixel, from the four half-resolution texels
// around it. Each weighs in by its bilinear share and by how close its distance is to the pixel's,
// so a shadow never bleeds across a silhouette onto land far behind it.
vec2 lite_far_shadow_at(vec2 uv, float distance) {
    vec2 texel = uv / FarDepthInfo.zw - 0.5;
    ivec2 base = ivec2(floor(texel));
    vec2 blend = texel - vec2(base);
    ivec2 last = textureSize(FarShadowSampler, 0) - 1;
    vec2 total = vec2(0.0);
    float weights = 0.0;
    for (int i = 0; i < 4; i++) {
        ivec2 offset = ivec2(i & 1, i >> 1);
        vec3 stored = texelFetch(FarShadowSampler, clamp(base + offset, ivec2(0), last), 0).rgb;
        vec2 share = mix(1.0 - blend, blend, vec2(offset));
        float closeness = 1.0 / (abs(stored.g - distance) + 0.02 * distance + 0.5);
        float weight = share.x * share.y * closeness;
        total += stored.rb * weight;
        weights += weight;
    }
    return weights > 0.0 ? total / weights : vec2(1.0);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float depth = texelFetch(SceneDepth, pixel, 0).r;
    if (!lite_far_has_depth(depth)) {
        discard;
    }
    vec3 position = lite_far_position(texCoord, depth);
    float shadowWeight = smoothstep(FarShadowRange.x, FarShadowRange.y, length(position.xz));
    float occlusionWeight = FarShadowRange.w > 0.0
        ? smoothstep(FarShadowRange.w - LITE_FAR_AO_FADE, FarShadowRange.w, length(position.xz)) : 0.0;
    if (shadowWeight <= 0.0 && occlusionWeight <= 0.0) {
        discard;
    }
    vec4 scene = texelFetch(SceneColor, pixel, 0);
    vec2 far = lite_far_shadow_at(texCoord, length(position));
    vec3 color = scene.rgb;
    if (shadowWeight > 0.0) {
        vec3 normal = lite_far_normal(SceneDepth, pixel, position);
        float facing = lite_light_facing(normal);
        color = lite_far_shadow_own(color, LightmapSampler, position, far.x, shadowWeight, facing);
    }
    if (occlusionWeight > 0.0) {
        color = lite_far_occlusion_own(color, position, mix(1.0, far.y, occlusionWeight));
    }
    fragColor = vec4(color, scene.a);
}
