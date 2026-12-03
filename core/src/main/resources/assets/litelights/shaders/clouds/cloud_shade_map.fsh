#version 330
#extension GL_ARB_separate_shader_objects : require

// The Dynamic clouds' shade for surfaces drawn after them (render.feature.clouds.CloudShadeMap):
// a map round the camera, LITE_CLOUD_SHADE_HALF blocks each way, of how much sunlight the clouds
// let through to the plane at the camera's height, followed up toward the sun through each band as
// the land's shadows are (cloud_shadow.fsh). A surface anywhere under the clouds finds its own
// shade by following the sun from its height to that plane (clouds/cloud_shade.glsl): the sun's line
// crosses the bands in the same places either way. r is the shade as the land takes it (1 in full
// sun), g how much of the sun itself shows (for water's glint).

#include <litelights:post_common.glsl>
#include <litelights:skyfog/atmosphere.glsl>
#include <litelights:clouds/volume.glsl>
#define LITE_CLOUD_SHADE_MAP_PASS
#include <litelights:clouds/cloud_shade.glsl>

uniform sampler2D NearMap;
uniform sampler2D FarMap;

layout(push_constant) uniform CloudShadowValues {
    vec4 NearPlace;     // as cloud_shadow.fsh's
    vec4 FarPlace;
    vec4 NearCentre;
    vec4 ShadowShape;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const float BAND_MIDDLE[4] = float[](160.0, 460.0, 860.0, 1300.0);
const float BAND_THICKNESS[4] = float[](1.0, 0.85, 0.7, 0.3);
const float SOLID_SHARE = 0.45;

vec4 band(vec2 xz, int index) {
    if (length(xz - NearCentre.xy) <= NearPlace.w) {
        return lite_cloud_band(NearMap, NearPlace.xyz, xz, index);
    }
    return lite_cloud_band(FarMap, FarPlace.xyz, xz, index);
}

void main() {
    vec3 sun = LiteSunDirection.xyz;
    if (sun.y < 0.03) {
        fragColor = vec4(1.0);
        return;
    }
    vec2 place = (texCoord * 2.0 - 1.0) * LITE_CLOUD_SHADE_HALF;
    float depthThrough = 0.0;
    vec2 lastUnder = place;
    for (int i = 0; i < 4; i++) {
        float toBand = ShadowShape.x + BAND_MIDDLE[i];
        vec2 under = place + sun.xz * (toBand / sun.y);
        lastUnder = under;
        vec4 span = band(under, i);
        float thickness = (span.g - span.r) * LITE_CLOUD_HEIGHT_RANGE;
        depthThrough += span.b * BAND_THICKNESS[i] * thickness * SOLID_SHARE / sun.y;
    }
    float through = exp(-depthThrough * ShadowShape.z);
    float lit = smoothstep(0.03, 0.25, sun.y) * LiteSunColor.a * (1.0 - smoothstep(NearCentre.w * 0.75, NearCentre.w, length(lastUnder)));
    float shade = 1.0 - ShadowShape.y * lit * (1.0 - through);
    float sunShows = 1.0 - lit * (1.0 - through);
    fragColor = vec4(shade, sunShows, 1.0, 1.0);
}
