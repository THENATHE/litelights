#ifndef LITELIGHTS_LIGHT_POST_RAYS_COMPOSITE_GLSL
#define LITELIGHTS_LIGHT_POST_RAYS_COMPOSITE_GLSL

#include <litelights:post_common.glsl>

// Reads the light rays texture (a quarter, half or the full screen's size) with a depth-aware tent
// filter and returns the sRGB colour to screen-blend.
//
// Each rays texel was worked out along the view line of the screen pixel at its centre, with that
// pixel's depth. The filter weighs the 4 x 4 texels around a pixel by a tent 1.5 texels wide, which
// also smooths the slices' dither, and by how close each texel's own depth is to the pixel's, so a
// leaf in front of bright sky takes the beams of the leaf, not of the sky: no stair-steps or halos
// along silhouettes at the lower resolutions. Where no texel matches (a thin twig) the plain tent
// takes over.
//
// The rays texture holds the scattered light (red), the shaded length (green) and the total length
// (blue) of each view line, and in alpha the distance of the surface its texel was worked out for
// (light_rays.fsh), so the filter reads one texel per tap instead of the depth beside it. With
// shadeGate on (in air), rays only show where a good part of the view line is shaded; air lit all
// the way would otherwise only add a flat haze.

// The sky's distance, and the farthest any surface counts: within what the rays texture's half
// floats hold (65504), far past any land.
const float LITE_RAYS_SKY_DISTANCE = 60000.0;

float lite_rays_distance(vec2 uv, float depth) {
    return depth <= 0.0 ? LITE_RAYS_SKY_DISTANCE : min(length(lite_position_from_depth(uv, depth)), LITE_RAYS_SKY_DISTANCE);
}

// Quick sunbeam edges (an option, off by default; sunbeams-high-121): the plain bilinear blend of
// the four texels around the pixel, without the depth test. No depth read and four taps instead of
// nine, but where a texel's view line ended on something else (a leaf against the sky) its beams
// spread a texel onto the pixel beside it: a thin glow along edges at a quarter and half resolution.
vec3 lite_rays_to_add_quick(sampler2D rays, vec2 uv, vec2 texel, vec3 lightColor, bool shadeGate) {
    ivec2 last = ivec2(1.0 / texel + 0.5) - 1;
    vec2 position = uv * (1.0 / texel) - 0.5;
    ivec2 base = ivec2(floor(position));
    vec2 blend = position - vec2(base);
    vec3 a = texelFetch(rays, clamp(base, ivec2(0), last), 0).rgb;
    vec3 b = texelFetch(rays, clamp(base + ivec2(1, 0), ivec2(0), last), 0).rgb;
    vec3 c = texelFetch(rays, clamp(base + ivec2(0, 1), ivec2(0), last), 0).rgb;
    vec3 d = texelFetch(rays, clamp(base + ivec2(1, 1), ivec2(0), last), 0).rgb;
    vec3 sum = mix(mix(a, b, blend.x), mix(c, d, blend.x), blend.y);
    float shadedShare = sum.g / max(sum.b, 1.0e-3);
    float gate = shadeGate ? smoothstep(0.15, 0.55, shadedShare) : 1.0;
    return lite_linear_to_srgb(min(lightColor * (sum.r * gate), vec3(1.0)));
}

vec3 lite_rays_to_add(sampler2D rays, sampler2D depth, vec2 uv, vec2 texel, vec3 lightColor, bool shadeGate) {
    vec2 size = 1.0 / texel;
    ivec2 last = ivec2(size + 0.5) - 1;
    float here = lite_rays_distance(uv, texture(depth, uv).r);
    float tolerance = 0.05 * min(here, 4096.0) + 0.3;
    vec2 position = uv * size - 0.5;
    ivec2 base = ivec2(floor(position));
    vec2 inside = position - vec2(base);
    // The tent reaches three texels along each axis: from the one before when the pixel lies in
    // the first half of its texel, from its own when in the second. The fourth is always 1.5 or
    // more away and weighs nothing.
    ivec2 first = base - ivec2(inside.x < 0.5 ? 1 : 0, inside.y < 0.5 ? 1 : 0);
    vec3 sum = vec3(0.0);
    float weights = 0.0;
    vec3 plain = vec3(0.0);
    float plainWeights = 0.0;
    for (int y = 0; y < 3; y++) {
        for (int x = 0; x < 3; x++) {
            ivec2 tap = first + ivec2(x, y);
            vec2 away = abs(vec2(tap) - position);
            float tent = max(0.0, 1.5 - away.x) * max(0.0, 1.5 - away.y);
            vec4 value = texelFetch(rays, clamp(tap, ivec2(0), last), 0);
            float match = exp(-abs(value.a - here) / tolerance);
            sum += value.rgb * (tent * match);
            weights += tent * match;
            plain += value.rgb * tent;
            plainWeights += tent;
        }
    }
    sum = weights > 0.02 * plainWeights ? sum / weights : plain / max(plainWeights, 1.0e-4);
    float shadedShare = sum.g / max(sum.b, 1.0e-3);
    float gate = shadeGate ? smoothstep(0.15, 0.55, shadedShare) : 1.0;
    return lite_linear_to_srgb(min(lightColor * (sum.r * gate), vec3(1.0)));
}

#endif
