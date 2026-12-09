#ifndef LITELIGHTS_HOOK_SKY_FOG_GLSL
#define LITELIGHTS_HOOK_SKY_FOG_GLSL

// Owned by the sky-fog stream. Return true after writing the fogged colour to color to replace
// vanilla's fog for this fragment; return false to keep vanilla's fog.
//
// Atmospheric fog is three media seen along the view ray, each with its own colour: the height
// haze, ground mist and storm fog. Their optical depths add up; the colour of what they hide the
// surface behind is the depth-weighted mix of their colours. On top, the render-distance edge
// fades land into what lies behind it: the sky picture with Improved Fog, else the horizon colour
// the sky pass draws, so terrain meets the sky without a seam.
// In water, lava, powder snow and under blindness the Java side leaves LITE_FEATURE_LITE_FOG off
// and vanilla's fog applies.

#include <litelights:skyfog/atmosphere.glsl>

#ifdef LITE_SKY_PICTURE
// With Improved Fog vanilla draws the sky into a picture of its own and lays it in behind the land
// once the solid terrain is drawn, so the sky behind a pixel can be read before it shows. Only the
// fragment shaders that draw in the level's main passes ask for it, by defining LITE_SKY_PICTURE
// before the hooks (the Sodium terrain and far terrain); the sky's own pass draws into it.
// Vanilla's terrain shader reads its own copy instead (LITE_HOST_BACKGROUND, lite_background_color).
uniform sampler2D LiteSkyPicture;

// Whether this frame has a sky picture (LiteFeatureValuesA.z, SkyFogFeature).
bool lite_sky_picture_drawn() {
    return LiteFeatureValuesA.z > 0.5;
}

// The sky behind this pixel, as vanilla's sky pass and LiteLights' drew it.
vec3 lite_sky_picture() {
    return texelFetch(LiteSkyPicture, ivec2(gl_FragCoord.xy), 0).rgb;
}

// Vanilla's linear fog amount (linear_fog_value in its fog.glsl).
float lite_vanilla_fog_amount(float distance, float start, float end) {
    if (distance <= start) {
        return 0.0;
    }
    if (distance >= end) {
        return 1.0;
    }
    return (distance - start) / (end - start);
}

// Vanilla's terrain fog (26.4) for a host whose own fog knows only the fog colour (Sodium's): the
// land fades over the larger of the environmental and render-distance fogs, as the game set them
// this frame (LiteVanillaFog). With a sky picture the fog colour gives way to the sky behind past
// 90 % of the environmental fog or across the render-distance band, and a section still fading in
// (visibility under 1) fades in from that sky, as vanilla's core/terrain does with Improved Fog.
// premultiply is the fragment's alpha in the OIT accumulate stage, else 1.
vec4 lite_vanilla_fog(vec4 color, vec3 position, vec3 fogColor, float premultiply, float visibility) {
    float environmental = lite_vanilla_fog_amount(length(position), LiteVanillaFog.x, LiteVanillaFog.y);
    float renderDistance = lite_vanilla_fog_amount(max(length(position.xz), abs(position.y)), LiteVanillaFog.z, LiteVanillaFog.w);
    vec3 behind = fogColor;
    vec3 toward = fogColor;
    if (lite_sky_picture_drawn()) {
        behind = lite_sky_picture();
        toward = mix(fogColor, behind, max(smoothstep(0.9, 1.0, environmental), renderDistance));
    }
    color.rgb = mix(color.rgb, toward * premultiply, max(environmental, renderDistance));
    color.rgb = mix(behind * premultiply, color.rgb, visibility);
    return color;
}
#endif

// True when LiteLights' fog stands in for vanilla's on this fragment (lite_fog will return true).
bool lite_fog_replaces_vanilla() {
    return lite_world_pass() && lite_feature(LITE_FEATURE_LITE_FOG);
}

// What the land fades into at the edge of the render distance, seen in a direction: the sky picture
// behind the pixel where there is one (vanilla's own terrain fades into it, and it holds the sun,
// the stars and the occluder below the horizon); otherwise the sky's horizon colour, closed by the
// occluder's fog colour where the occluder covers the sky, or without a sky the frame's clear colour
// (vanilla's fog colour), which is what lies behind the land there.
// premultiply is the fragment's alpha in the OIT accumulate stage, else 1.
vec3 lite_fog_edge_color(vec3 direction, vec4 vanillaFogColor, float premultiply) {
    #ifdef LITE_HOST_BACKGROUND
    // Vanilla's own terrain shader has the sky picture (with the clouds behind the land) itself.
    return lite_background_color(ivec2(gl_FragCoord.xy)) * premultiply;
    #endif
    #ifdef LITE_SKY_PICTURE
    if (lite_sky_picture_drawn()) {
        return lite_sky_picture() * premultiply;
    }
    #endif
    if (lite_feature(LITE_FEATURE_SKYLESS)) {
        return vanillaFogColor.rgb;
    }
    vec3 behind = lite_horizon_color(direction);
    if (lite_feature(LITE_FEATURE_SKY_OCCLUDER)) {
        behind = mix(behind, vanillaFogColor.rgb, lite_sky_occluded(direction));
    }
    return behind * premultiply;
}

// The colour a newly loaded chunk fades in from: the same edge colour, so a chunk appears out of
// the air around it rather than out of vanilla's fog colour. color is the fragment after lite_fog;
// in the OIT accumulate stage it is premultiplied, and so is the result.
vec3 lite_fade_in_color(vec4 color, LiteSurface surface, vec4 vanillaFogColor) {
    #ifdef OIT_ACCUMULATE
    float premultiply = color.a;
    #else
    float premultiply = 1.0;
    #endif
    return lite_fog_edge_color(normalize(surface.position), vanillaFogColor, premultiply);
}

bool lite_fog(inout vec4 color, LiteSurface surface, vec4 vanillaFogColor) {
    if (lite_feature(LITE_FEATURE_END_TINT)) {
        color.rgb *= LiteEndTint.rgb;
    }
    // A lightning flash lights the land open to the sky for a moment, whatever the fog style.
    color.rgb *= 1.0 + lite_flash_land(surface.normal, clamp(surface.lightCoord.y / 240.0, 0.0, 1.0));
    if (!lite_feature(LITE_FEATURE_LITE_FOG)) {
        return false;
    }

    #ifdef OIT_ACCUMULATE
    // The accumulate stage works in premultiplied colour, so the fog colour is premultiplied too.
    float premultiply = color.a;
    #else
    float premultiply = 1.0;
    #endif

    vec3 position = surface.position;
    float distance = max(length(position), 1.0e-3);
    vec3 direction = position / distance;

    if (lite_feature(LITE_FEATURE_HAZE)) {
        vec4 air = lite_air(position, clamp(surface.lightCoord.y / 240.0, 0.0, 1.0));
        color.rgb = mix(color.rgb, air.rgb * premultiply, air.a);
    }

    // Without a sky, what lies past the render distance is the frame's clear colour, which is
    // vanilla's fog colour, so the edge fades to that. Most of the land lies short of the fade, where
    // the edge colour (a second glow toward the sun) would be mixed in at nothing. Far land drawn
    // with Fade into the fog off ends crisp against the sky instead; while far land is drawn the
    // near land lies well short of the fade anyway.
    float edgeFog = lite_feature(LITE_FEATURE_FAR_LAND_CRISP) ? 0.0 : lite_edge_fog(position);
    if (edgeFog > 0.0) {
        vec3 edge = lite_fog_edge_color(direction, vanillaFogColor, premultiply);
        color.rgb = mix(color.rgb, edge, edgeFog);
    }
    return true;
}

#endif
