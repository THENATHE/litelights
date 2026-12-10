#ifndef LITELIGHTS_FARTERRAIN_FAR_VANILLA_FOG_GLSL
#define LITELIGHTS_FARTERRAIN_FAR_VANILLA_FOG_GLSL

// Vanilla's fog on far land where LiteLights' doesn't replace it (Fog look Vanilla, under water), as
// vanilla's own terrain has it since 26.4: with Improved Fog the render distance's fade, and the
// last tenth of the environmental fog, go to the sky picture behind the pixel instead of the flat
// fog colour. With Fade into the fog off there is no render distance's fade: the far land ends
// crisp. far_land.fsh lays it over the land; the far terrain pass (far_light.glsl) takes it back
// out of the pixel, so its far shadows and ambient occlusion darken only the land under it.

#include <minecraft:fog.glsl>
#include <litelights:frame.glsl>
#include <litelights:skyfog/sky_picture.glsl>

// How much of a far land pixel at position vanilla's fog takes (0 to 1), and the colour it fades
// to in behind.
float lite_far_vanilla_fog_share(vec3 position, out vec3 behind) {
    float environmental = linear_fog_value(fog_spherical_distance(position), FogEnvironmentalStart, FogEnvironmentalEnd);
    float renderDistance = lite_feature(LITE_FEATURE_FAR_LAND_CRISP) ? 0.0
        : linear_fog_value(fog_cylindrical_distance(position), FogRenderDistanceStart, FogRenderDistanceEnd);
    behind = FogColor.rgb;
    if (lite_sky_picture_drawn()) {
        behind = mix(FogColor.rgb, lite_sky_picture(), max(smoothstep(0.9, 1.0, environmental), renderDistance));
    }
    return max(environmental, renderDistance) * FogColor.a;
}

vec4 lite_far_vanilla_fog(vec4 color, vec3 position) {
    vec3 behind;
    float share = lite_far_vanilla_fog_share(position, behind);
    return vec4(mix(color.rgb, behind, share), color.a);
}

#endif
