#version 330
#extension GL_ARB_separate_shader_objects : require

// The Layered clouds' shadows on the land (render.feature.clouds.LayeredClouds, the Cloud shadows
// row): one full-screen draw into the main target before translucent terrain, after the near and
// far land and before the clouds themselves, multiplying the land's colour by how much sunlight
// the clouds over it let through. Each pixel's point is followed up toward the sun to the low
// level's middle and the shadow map (Layered Clouds' LayeredBuild.ShadowMap, built with the clouds)
// read there. Alpha (bloom's mask) is left as it was.

#include <minecraft:fog.glsl>
#include <litelights:post_common.glsl>
#include <litelights:skyfog/atmosphere.glsl>

uniform sampler2D SceneDepth;
uniform sampler2D ShadowMap;

layout(push_constant) uniform LayeredShadowValues {
    vec4 MapPlace;      // xy the map's corner, camera-relative; z its width in blocks; w how far shadows reach (blocks)
    vec4 ShadowShape;   // x the height the shadows are cast from (camera-relative y), y the deepest shade; z, w unused
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

// How much of the pixel is vanilla's fog, where it stands in for LiteLights' (under water, Fog
// look Vanilla): the larger of its environmental and render-distance fogs, as the land took them.
// That share is the fog's colour, not the land's, so it takes no shadow. Up to 1.3.1 the shadows
// darkened it too, and under water, where the fog hides the land past the render distance, far
// land showed as a darker, mottled band against the sky (underwater-132).
float lite_vanilla_fog_share(vec3 position) {
    float environmental = linear_fog_value(fog_spherical_distance(position), FogEnvironmentalStart, FogEnvironmentalEnd);
    float renderDistance = linear_fog_value(fog_cylindrical_distance(position), FogRenderDistanceStart, FogRenderDistanceEnd);
    return max(environmental, renderDistance) * FogColor.a;
}

void main() {
    float depth = texelFetch(SceneDepth, ivec2(gl_FragCoord.xy), 0).r;
    vec3 sun = LiteSunDirection.xyz;
    // Reversed depth: the sky is 0. No shadow with the sun at or under the horizon.
    if (depth <= 0.0 || sun.y < 0.03) {
        discard;
    }
    vec3 position = lite_position_from_depth(texCoord, depth);
    float toClouds = ShadowShape.x - position.y;
    if (toClouds <= 0.0) {
        discard;
    }
    vec2 under = position.xz + sun.xz * (toClouds / sun.y);
    vec2 uv = (under - MapPlace.xy) / MapPlace.z;
    if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) {
        discard;
    }
    float through = texture(ShadowMap, uv).r;
    // Softer with a low sun, gone by night, fading at the reach's end, and lost in the haze as the land is.
    float strength = ShadowShape.y * smoothstep(0.03, 0.25, sun.y) * LiteSunColor.a;
    strength *= 1.0 - smoothstep(MapPlace.w * 0.75, MapPlace.w, length(under));
    float distance = length(position);
    if (lite_feature(LITE_FEATURE_LITE_FOG)) {
        strength *= 1.0 - lite_edge_fog(position);
    } else {
        strength *= 1.0 - lite_vanilla_fog_share(position);
    }
    if (lite_feature(LITE_FEATURE_HAZE)) {
        strength *= exp(-lite_haze_depth(position, distance));
    }
    if (lite_feature(LITE_FEATURE_STORM_FOG)) {
        strength *= exp(-lite_storm_depth(distance));
    }
    float shade = 1.0 - strength * (1.0 - through);
    if (shade >= 0.999) {
        discard;
    }
    fragColor = vec4(vec3(shade), 1.0);
}
