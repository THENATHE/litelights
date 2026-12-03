#version 330
#extension GL_ARB_separate_shader_objects : require

#include <litelights:frame.glsl>
#include <litelights:loop_caps.glsl>
#include <litelights:shadow.glsl>
#include <litelights:post_common.glsl>
#include <litelights:light_post/ray_pattern.glsl>
#include <litelights:light_post/rays_composite.glsl>

// Sunbeams, drawn at a quarter, half or the full resolution. Each pixel walks its line of sight
// through a run of slices at growing distances and adds, for each slice, the sunlight scattered
// toward the camera by the air between it and the previous slice, where the sun shadow map says
// sunlight reaches; leaves, walls and cave mouths cut that light into beams. The walk stops at the
// level's surface. A small per-pixel dither of each slice's sample point hides the steps between
// slices.
//
// The slices were once camera-facing billboards, one instance each, blended into this texture one
// after another (perf-sunbeams-120). Walking them in one pass keeps every sample where it was and
// the sums in registers, so the texture is written once instead of read and written per slice.
//
// The target holds three sums along the pixel's view line and its distance: red the scattered light
// (the composite gives it the sun's colour), green the length of shaded air, blue the length of air
// looked at, alpha how far the level's surface is from the camera (the composite's depth test reads
// it instead of the depth). Air that is lit all the way (open ground, over a forest, the sky) only
// makes a flat haze, not beams, so in air the composite shows rays only where a good part of the
// view line is shaded: under trees, through windows, at cave mouths.

uniform sampler2D DepthSampler;

layout(push_constant) uniform LightRays {
    vec4 Slices;   // x slice count, y first slice distance, z distance ratio between slices, w farthest distance
    vec4 Light;    // x strength of the scattered light, y 1 for quick shadows (one shadow-map texel a sample), w phase asymmetry g
    vec4 Medium;   // x density per block, y absorption per block (under water), z underwater (0 or 1), w isotropic share
    vec4 Target;   // xy one texel of this texture in texture units, z 1 to interleave the slices (Ultra under TAA), w the frame's parity
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

// More than any quality sends (Ultra: 26 in air, 20 under water); the count itself comes from Slices.x.
const int LITE_RAYS_MAX_SLICES = 40;
const int LITE_RAYS_MAX_PAIRS = LITE_RAYS_MAX_SLICES / 2;

float phase(float cosine, float g) {
    float g2 = g * g;
    float denominator = 1.0 + g2 - 2.0 * g * cosine;
    return (1.0 - g2) / (12.566 * denominator * sqrt(denominator));
}

float bayer4(ivec2 pixel) {
    int index = (pixel.x & 3) + (pixel.y & 3) * 4;
    const float pattern[16] = float[16](0.0, 8.0, 2.0, 10.0, 12.0, 4.0, 14.0, 6.0, 3.0, 11.0, 1.0, 9.0, 15.0, 7.0, 13.0, 5.0);
    return (pattern[index] + 0.5) / 16.0;
}

// Quick sunbeam shadows (an option, off by default; sunbeams-high-121): the one texel under the
// point instead of four compared and blended, so beam edges step from texel to texel and are a
// little grainier.
float lite_rays_lit_quick(vec3 ndc) {
    vec2 uv = ndc.xy * 0.5 + 0.5;
    vec2 edgeDistance = min(uv, 1.0 - uv);
    float coverage = smoothstep(0.0, 0.02, min(edgeDistance.x, edgeDistance.y));
    if (coverage <= 0.0) {
        return 1.0;
    }
    float depth = min(lite_shadow_depth_from_ndc(ndc.z), 1.0);
    float mapSize = LiteShadowMapInfo.x;
    ivec2 texel = clamp(ivec2(floor(uv * mapSize)), ivec2(0), ivec2(mapSize) - 1);
    return mix(1.0, step(depth, texelFetch(LiteSunShadow, texel, 0).r), coverage);
}

// The sun map's lookup (shadow.glsl's lite_shadow_lookup, four depth comparisons blended
// bilinearly, everything outside the map lit) from a point already in the map's space. The map's
// matrix is linear, so along a line of sight that point moves in a straight line and the march
// steps it instead of multiplying every sample by the matrix.
float lite_rays_lit(vec3 ndc) {
    vec2 uv = ndc.xy * 0.5 + 0.5;
    vec2 edgeDistance = min(uv, 1.0 - uv);
    float coverage = smoothstep(0.0, 0.02, min(edgeDistance.x, edgeDistance.y));
    if (coverage <= 0.0) {
        return 1.0;
    }
    float depth = min(lite_shadow_depth_from_ndc(ndc.z), 1.0);
    float mapSize = LiteShadowMapInfo.x;
    vec2 texel = uv * mapSize - 0.5;
    ivec2 base = ivec2(floor(texel));
    vec2 blend = texel - vec2(base);
    ivec2 lastTexel = ivec2(mapSize) - 1;
    float lit00 = step(depth, texelFetch(LiteSunShadow, clamp(base, ivec2(0), lastTexel), 0).r);
    float lit10 = step(depth, texelFetch(LiteSunShadow, clamp(base + ivec2(1, 0), ivec2(0), lastTexel), 0).r);
    float lit01 = step(depth, texelFetch(LiteSunShadow, clamp(base + ivec2(0, 1), ivec2(0), lastTexel), 0).r);
    float lit11 = step(depth, texelFetch(LiteSunShadow, clamp(base + ivec2(1, 1), ivec2(0), lastTexel), 0).r);
    float lit = mix(mix(lit00, lit10, blend.x), mix(lit01, lit11, blend.x), blend.y);
    return mix(1.0, lit, coverage);
}

// A texel's line of sight, worked out once: where the eye is and how far a block along the line
// moves a point, in the world, in the sun map's space and on the pattern's plane.
struct LiteRayLine {
    vec2 eyeXZ;
    vec2 directionXZ;
    vec3 shadowAtEye;
    vec3 shadowStep;
    vec2 planeAtEye;
    vec2 planeStep;
    float dither;
    float surface;
    bool underwater;
};

// What one slice from near to far (cut at the surface) adds to the three sums, weighted.
vec3 lite_rays_slice(LiteRayLine line, float near, float far, float weight) {
    float end = min(far, line.surface);
    float span = end - near;
    float share = span * weight;
    float sampleDistance = near + span * line.dither;
    vec2 positionXZ = line.eyeXZ + line.directionXZ * sampleDistance;

    vec3 shadowPoint = line.shadowAtEye + line.shadowStep * sampleDistance;
    float lit = Light.y > 0.5 ? lite_rays_lit_quick(shadowPoint) : lite_rays_lit(shadowPoint);
    // The beams fade out gently over the far 60 % of the slices' reach (fog098), so walking toward a
    // beam it grows nearer instead of a wall of light sliding along ahead. Past the shadow map's reach
    // every point would count as lit; the farthest slice stops short of it, and this makes sure.
    float reach = (1.0 - smoothstep(Slices.w * 0.4, Slices.w, sampleDistance))
        * (1.0 - smoothstep(LiteShadowParams.w * 0.9, LiteShadowParams.w, length(positionXZ)));
    vec3 added = vec3(0.0, (1.0 - lit) * reach * share, reach * share);
    // Shaded air scatters nothing, so only lit air needs the pattern and the absorption.
    if (lit * reach > 0.0) {
        float pattern = lite_lp_ray_pattern_on_plane(line.planeAtEye + line.planeStep * sampleDistance, line.underwater);
        float transmittance = exp(-Medium.y * sampleDistance);
        added.x = lit * reach * pattern * transmittance * share;
    }
    return added;
}

void main() {
    float depth = texture(DepthSampler, texCoord).r;
    // Distances are along the line of sight from the eye, which view bobbing moves off the camera.
    vec3 eye = lite_view_origin();
    vec3 direction = lite_view_direction(texCoord);

    LiteRayLine line;
    line.surface = depth <= 0.0 ? 1.0e9 : length(lite_position_from_depth(texCoord, depth) - eye);
    line.underwater = Medium.z > 0.5;
    vec3 travel = lite_lp_ray_direction(line.underwater);
    float scatter = mix(phase(dot(direction, -travel), Light.w), 0.08, Medium.w);
    line.dither = bayer4(ivec2(gl_FragCoord.xy));
    line.eyeXZ = eye.xz;
    line.directionXZ = direction.xz;
    // The sun map's space and the pattern's plane both follow the line of sight linearly.
    line.shadowAtEye = (LiteSunShadowMatrix * vec4(eye, 1.0)).xyz;
    line.shadowStep = (LiteSunShadowMatrix * vec4(direction, 0.0)).xyz;
    mat2x3 axes = lite_lp_pattern_axes(line.underwater);
    vec3 patternEye = lite_lp_pattern_position(eye);
    line.planeAtEye = vec2(dot(patternEye, axes[0]), dot(patternEye, axes[1]));
    line.planeStep = vec2(dot(direction, axes[0]), dot(direction, axes[1]));

    int count = lite_loop_count(Slices.x, LITE_RAYS_MAX_SLICES);
    float near = Slices.y;
    vec3 sums = vec3(0.0);
    if (Target.z > 0.5) {
        // Interleaved (off unless the A/B switch sunbeams.interleave turns it on; LightRaysPass.interleaved): of
        // each pair of slices this pixel takes the even or the odd one at twice its weight, the
        // pixels beside it and the next frame the other, so two frames' sums together are the full
        // walk's (what TAA settles on from them was measured to differ visibly; see
        // LightRaysPass.interleaved). Every pixel walks the pairs in step, so neighbours taking
        // different halves still run the same instructions.
        int taken = (int(gl_FragCoord.x) + int(gl_FragCoord.y) + int(Target.w)) & 1;
        int pairs = count / 2;
        bool stopped = false;
        for (int pair = 0; pair < LITE_RAYS_MAX_PAIRS; pair++) {
            if (pair >= pairs) {
                break;
            }
            float odd = near * Slices.z;
            float after = odd * Slices.z;
            float sliceNear = taken == 1 ? odd : near;
            float sliceFar = min(taken == 1 ? after : odd, Slices.w);
            if (sliceNear >= line.surface || sliceNear >= sliceFar) {
                stopped = true;
                break;
            }
            sums += lite_rays_slice(line, sliceNear, sliceFar, 2.0);
            near = after;
        }
        // An odd count (High's 13) leaves the farthest slice without a partner: every pixel takes
        // it at its own weight, as the full walk does.
        if ((count & 1) == 1 && !stopped && near < line.surface) {
            float far = min(near * Slices.z, Slices.w);
            if (near < far) {
                sums += lite_rays_slice(line, near, far, 1.0);
            }
        }
    } else {
        for (int slice = 0; slice < LITE_RAYS_MAX_SLICES; slice++) {
            float next = near * Slices.z;
            float far = min(next, Slices.w);
            // Slices grow farther out, so once one starts behind the surface every later one does.
            if (slice >= count || near >= line.surface || near >= far) {
                break;
            }
            sums += lite_rays_slice(line, near, far, 1.0);
            near = next;
        }
    }
    // The upsample's depth test compares with the distance at this texel's centre worked out as the
    // upsample itself works it out, so at a quarter and half resolution it picks the same one of the
    // screen pixels under the texel as it did when it read the depth itself.
    vec2 centre = (vec2(ivec2(gl_FragCoord.xy)) + 0.5) * Target.xy;
    fragColor = vec4(Light.x * scatter * Medium.x * sums.x, sums.y, sums.z, lite_rays_distance(centre, texture(DepthSampler, centre).r));
}
