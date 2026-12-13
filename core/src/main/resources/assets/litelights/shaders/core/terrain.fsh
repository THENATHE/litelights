#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:texture_sampling.glsl>
#include <minecraft:oit.glsl>
#include <minecraft:terrainglobals.glsl>
#ifndef MULTIDRAW_TERRAIN
    #include <minecraft:chunksection.glsl>
#endif
#include <litelights:terrain_parts.glsl>
#ifdef LITE_TERRAIN_LITELIGHTS
#include <litelights:frame.glsl>
#include <litelights:material.glsl>
#include <litelights:shadow.glsl>
#include <litelights:lighting.glsl>
#endif
// The water hook reads the block atlas through this shader's own sampler rather than binding the
// atlas a second time.
uniform sampler2D Sampler0;

#ifdef IMPROVED_FOG
// Improved Fog (26.4): the sky is drawn first into a picture of its own, and land at the far edge
// of vanilla's fog fades into that picture rather than into one flat fog colour.
uniform sampler2D SkySampler;
#ifdef CLOUDS_IN_FOG
uniform sampler2D CloudsSampler;
uniform sampler2D CloudsDepthSampler;
#endif

// What lies behind the land at this pixel: the sky picture, with the clouds over it where they are
// further away than the land.
vec3 lite_background_color(ivec2 pixel) {
    vec3 sky = texelFetch(SkySampler, pixel, 0).rgb;
    #ifdef CLOUDS_IN_FOG
    vec4 clouds = texelFetch(CloudsSampler, pixel, 0);
    float cloudsBehind = step(texelFetch(CloudsDepthSampler, pixel, 0).r, gl_FragCoord.z);
    return mix(sky, clouds.rgb / (clouds.a > 0.0 ? clouds.a : 1.0), clouds.a * cloudsBehind);
    #else
    return sky;
    #endif
}
// Tells the hooks the sky picture can be read here (only this shader has it so far).
#define LITE_HOST_BACKGROUND
#endif

#ifdef LITE_TERRAIN_LITELIGHTS
#define LITE_HOST_BLOCK_ATLAS Sampler0
#include <litelights:hooks.glsl>
#endif

#ifndef OIT_ALPHA_ONLY
uniform sampler2D Sampler2;
#endif

#ifdef CHECK_WATER_MASK
uniform sampler2D WaterMaskSampler;
#endif

layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec2 texCoord0;
layout(location = 4) in float chunkVisibility;
layout(location = 5) in vec3 cameraRelativePosition;
layout(location = 6) in vec2 lightCoord;
#ifdef LITE_TERRAIN_FOG
layout(location = 7) in float mistWisps;
#endif

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

// Vanilla's terrain fog (26.4), with the fade-in of a newly loaded chunk. With Improved Fog the land
// fades into what lies behind it as it reaches the far edge of either fog, and a new chunk fades in
// from it. premultiply is the fragment's alpha in the OIT accumulate stage (the colour is already
// premultiplied there), else 1.
vec4 lite_vanilla_fog(vec4 color, float visibility, float premultiply) {
    float environmental = linear_fog_value(sphericalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd);
    float renderDistance = linear_fog_value(cylindricalVertexDistance, FogRenderDistanceStart, FogRenderDistanceEnd);
    float fog = max(environmental, renderDistance);
    vec3 fogColor = FogColor.rgb;
    vec3 behind = FogColor.rgb;
    #ifdef IMPROVED_FOG
    float towardBackground = max(smoothstep(0.9, 1.0, environmental), renderDistance);
    if (towardBackground > 0.0 || visibility < 1.0) {
        behind = lite_background_color(ivec2(gl_FragCoord.xy));
        fogColor = mix(FogColor.rgb, behind, towardBackground);
    }
    #endif
    color.rgb = mix(color.rgb, fogColor * premultiply, fog);
    color.rgb = mix(behind * premultiply, color.rgb, visibility);
    return color;
}

// Vanilla's water mask (26.4): the inside of a boat is drawn into it, and water behind it is left out.
void lite_check_water_mask() {
    #ifdef CHECK_WATER_MASK
    if (gl_FragCoord.z <= texelFetch(WaterMaskSampler, ivec2(gl_FragCoord.xy), 0).r) {
        discard;
    }
    #endif
}

#ifdef LITE_TERRAIN_LITELIGHTS

vec4 calculateFinalColor(vec4 color, LiteSurface surface, float visibility) {
    #ifdef OIT_ACCUMULATE
    color = sampleColorForAccumulation(color);
    float premultiply = color.a;
    #else
    float premultiply = 1.0;
    #endif
    vec4 fogColor = vec4(FogColor.rgb * premultiply, FogColor.a);
    #ifdef LITE_TERRAIN_FOG
    if (lite_feature(LITE_FEATURE_VERTEX_WISPS)) {
        lite_given_wisps = mistWisps;
    }
    // The hybrid fog's far-edge fade into vanilla's sky picture belongs inside lite_fog (hooks/
    // sky_fog.glsl), which can read it here through lite_background_color under LITE_HOST_BACKGROUND.
    if (lite_world_pass() && lite_fog(color, surface, fogColor)) {
        // A newly loaded chunk fades in from the colour LiteLights' fog fades the land into, only
        // while it is fading in.
        if (visibility < 1.0) {
            color.rgb = mix(lite_fade_in_color(color, surface, fogColor), color.rgb, visibility);
        }
        return color;
    }
    #endif
    return lite_vanilla_fog(color, visibility, premultiply);
}

// Vanilla's nearest-texel read with the render scale's LOD bias on its gradients (frame.glsl's
// lite_mip_gradient_scale: 1, the plain read, unless FSR 3 draws the world smaller than the window).
// Vanilla's RGSS read has no gradient overload and stays unbiased.
vec4 lite_sample_nearest(sampler2D atlas, vec2 uv, vec2 texelSize) {
    vec2 du = dFdx(uv);
    vec2 dv = dFdy(uv);
    vec2 texelScreenSize = sqrt(du * du + dv * dv);
    float scale = lite_mip_gradient_scale();
    return sampleNearest(atlas, uv, texelSize, du * scale, dv * scale, texelScreenSize);
}

// Vanilla's sampleRGSS (texture_sampling.glsl), step for step, except that its eight extra reads are
// taken only where their blend weight is above zero. Adapted from Vectors 1.6.0 (MIT; CREDITS.md),
// which edits vanilla's include to the same effect; here it is LiteLights' own copy instead. Near
// surfaces, where a pixel covers a texel or less, get the nearest-texel read alone, which is exactly
// what the blend by zero gave. The reads use explicit levels, so the branch needs no derivatives.
vec4 lite_sample_rgss(sampler2D source, vec2 uv, vec2 pixelSize) {
    vec2 du = dFdx(uv);
    vec2 dv = dFdy(uv);

    vec2 texelScreenSize = sqrt(du * du + dv * dv);
    float maxTexelSize = max(texelScreenSize.x, texelScreenSize.y);

    float minPixelSize = min(pixelSize.x, pixelSize.y);

    float transitionStart = minPixelSize * 1.0;
    float transitionEnd = minPixelSize * 2.0;
    float blendFactor = smoothstep(transitionStart, transitionEnd, maxTexelSize);

    vec4 nearestColor = sampleNearest(source, uv, pixelSize, du, dv, texelScreenSize);
    if (blendFactor <= 0.0) {
        return nearestColor;
    }

    float duLength = length(du);
    float dvLength = length(dv);
    float minDerivative = min(duLength, dvLength);
    float maxDerivative = max(duLength, dvLength);

    float effectiveDerivative = sqrt(minDerivative * maxDerivative);

    float mipLevelExact = max(0.0, log2(effectiveDerivative / minPixelSize));

    float mipLevelLow = floor(mipLevelExact);
    float mipLevelHigh = mipLevelLow + 1.0;
    float mipBlend = fract(mipLevelExact);

    const vec2 offsets[4] = vec2[](
    vec2(0.125, 0.375),
    vec2(-0.125, -0.375),
    vec2(0.375, -0.125),
    vec2(-0.375, 0.125)
    );

    vec4 rgssColorLow = vec4(0.0);
    vec4 rgssColorHigh = vec4(0.0);
    for (int i = 0; i < 4; ++i) {
        vec2 sampleUV = uv + offsets[i] * pixelSize;
        rgssColorLow += textureLod(source, sampleUV, mipLevelLow);
        rgssColorHigh += textureLod(source, sampleUV, mipLevelHigh);
    }
    rgssColorLow *= 0.25;
    rgssColorHigh *= 0.25;

    vec4 rgssColor = mix(rgssColorLow, rgssColorHigh, mipBlend);

    return mix(nearestColor, rgssColor, blendFactor);
}

void main() {
    vec2 atlasTexels = vec2(TextureSize);
    vec4 color = (UseRgss == 1 ? lite_sample_rgss(Sampler0, texCoord0, 1.0f / TextureSize) : lite_sample_nearest(Sampler0, texCoord0, 1.0f / TextureSize)) * vertexColor;
    vec3 normal = lite_face_normal(cameraRelativePosition);
    #ifdef LITE_TERRAIN_SHADOWS
    vec3 shadowPosition = lite_shadow_position(cameraRelativePosition, normal, texCoord0, atlasTexels);
    #endif
    int material = lite_material(texCoord0);
    #ifdef LITE_TERRAIN_GLASS
    lite_glass_surface(color, cameraRelativePosition, normal, texCoord0, lightCoord, material);
    #endif

    #ifdef ALPHA_CUTOUT
    if (color.a < ALPHA_CUTOUT) {
        discard;
    }
    #endif
    lite_check_water_mask();
    #if defined(LITE_TERRAIN_CAUSTICS) && !defined(OIT_ALPHA_ONLY)
    lite_ground_leaves(color, vertexColor, cameraRelativePosition, normal, lightCoord);
    lite_snow_cover(color, vertexColor, cameraRelativePosition, normal, lightCoord, material);
    #endif

    LiteSurface surface;
    surface.position = cameraRelativePosition;
    surface.normal = normal;
    surface.uv = texCoord0;
    surface.textureTexels = atlasTexels;
    surface.lightCoord = lightCoord;
    surface.material = material;
    surface.kind = LITE_SURFACE_TERRAIN;
    surface.facing = lite_material_is_foliage(surface.material) ? 1.0 : lite_light_facing(normal);
    #ifdef LITE_TERRAIN_SHADOWS
    // With no sky light a shadow takes nothing from the light, and glint, caustics and the sunbeams'
    // landing draw nothing there; only the mirrors of water and ice still read it.
    bool shadowShows = lightCoord.y > 0.0 || lite_water_reads_shadow(texCoord0, material) || lite_feature(LITE_FEATURE_DEBUG_SHADOWS);
    surface.shadow = lite_world_pass() && shadowShows ? lite_shadow_visibility(shadowPosition, normal) : 1.0;
    #else
    surface.shadow = 1.0;
    #endif

    #ifndef OIT_ALPHA_ONLY
    #ifdef LITE_TERRAIN_SHADOWS
    vec4 light = lite_world_light(Sampler2, lightCoord, surface.shadow, surface.facing);
    #else
    vec4 light = lite_sample_lightmap(Sampler2, lightCoord);
    #endif
    lite_given_light = light.rgb;
    color *= light;
    if (lite_world_pass()) {
        lite_water_surface(color, surface);
        #ifdef LITE_TERRAIN_CAUSTICS
        lite_puddles(color, surface);
        #endif
        #ifdef LITE_TERRAIN_LIGHT
        lite_light_surface(color, surface);
        #endif
    }
    #endif

    #ifdef OIT_ALPHA_ONLY
    #ifdef LITE_TERRAIN_WATER
    if (lite_world_pass()) {
        lite_water_oit_alpha(color, surface);
    }
    #endif
    executeAlphaOnlyPhase(gl_FragCoord.z, color.a);
    #else
    fragColor = calculateFinalColor(color, surface, chunkVisibility);
    #ifndef OIT_ACCUMULATE
    lite_hand_alpha(fragColor);
    #endif
    #endif
}

#else

// Use vanilla terrain shading (Mac troubleshooting): vanilla's terrain fragment stage, with none of
// LiteLights' includes. The lightmap is looked up here because LiteLights' vertex stage hands on
// the light coordinate instead of the lightmap's colour (vanilla looks it up per vertex since 26.4).
void main() {
    vec4 color = (UseRgss == 1 ? sampleRGSS(Sampler0, texCoord0, 1.0f / TextureSize) : sampleNearest(Sampler0, texCoord0, 1.0f / TextureSize)) * vertexColor;
    #ifndef OIT_ALPHA_ONLY
    color *= texture(Sampler2, clamp(lightCoord / 256.0 + 0.5 / 16.0, vec2(0.5 / 16.0), vec2(15.5 / 16.0)));
    #endif
    #ifdef ALPHA_CUTOUT
    if (color.a < ALPHA_CUTOUT) {
        discard;
    }
    #endif
    lite_check_water_mask();

    #ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(gl_FragCoord.z, color.a);
    #else
    #ifdef OIT_ACCUMULATE
    color = sampleColorForAccumulation(color);
    float premultiply = color.a;
    #else
    float premultiply = 1.0;
    #endif
    fragColor = lite_vanilla_fog(color, chunkVisibility, premultiply);
    #endif
}

#endif
