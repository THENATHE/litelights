#ifndef LITELIGHTS_CLOUDS_CLOUD_SHADE_GLSL
#define LITELIGHTS_CLOUDS_CLOUD_SHADE_GLSL

// The Dynamic clouds' shade on a surface drawn after them (render.feature.clouds.CloudShadeMap,
// bound as LiteCloudShadow on every pass; white, no shade, with the clouds or their shadows off):
// the map holds the shade on the plane at the camera's height, and a surface below the clouds finds
// its own where the sun's line from it crosses that plane. CloudShadeMap.HALF.
const float LITE_CLOUD_SHADE_HALF = 4096.0;

#if defined(LITE_NO_CLOUD_SHADE) && !defined(LITE_CLOUD_SHADE_MAP_PASS)
// A host with no texture unit to spare (Sodium's translucent terrain under Improved Transparency on
// OpenGL, docs/ARCHITECTURE.md "Texture units"): no shade.
vec2 lite_cloud_shade(vec3 position) {
    return vec2(1.0);
}
#elif !defined(LITE_CLOUD_SHADE_MAP_PASS)
uniform sampler2D LiteCloudShadow;

// r the shade as the land takes it (1 in full sun), g how much of the sun itself shows; at a
// camera-relative position under the clouds.
vec2 lite_cloud_shade(vec3 position) {
    vec3 sun = LiteSunDirection.xyz;
    if (sun.y < 0.03) {
        return vec2(1.0);
    }
    vec2 place = position.xz - sun.xz * (position.y / sun.y);
    vec2 uv = place / (2.0 * LITE_CLOUD_SHADE_HALF) + 0.5;
    if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) {
        return vec2(1.0);
    }
    return textureLod(LiteCloudShadow, uv, 0.0).rg;
}
#endif

#endif
