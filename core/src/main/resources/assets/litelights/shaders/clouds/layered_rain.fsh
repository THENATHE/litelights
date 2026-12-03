#version 330
#extension GL_ARB_separate_shader_objects : require

// The rain under Almanac's distant storms with the Layered clouds (render.feature.clouds.LayeredDraw):
// the Dynamic clouds draw these curtains in their march; the Layered clouds have no march, so one
// full-screen pass after their boxes works out each line of sight's chord through every storm's
// rain (an ellipse from its deck's base to the ground, clouds.RainCurtains) up to the scene, and
// lays a grey veil over the picture by how much rain it crossed. Alpha (bloom's mask) is kept.

#include <litelights:post_common.glsl>
#include <litelights:noise.glsl>
#include <litelights:skyfog/atmosphere.glsl>

uniform sampler2D SceneDepth;

layout(std140) uniform LayeredRain {
    vec4 Rain;          // x how many storms' rain follows, y extinction per block at full strength, z where the curtains begin, w the reach (blocks)
    vec4 RainAreas[32]; // two per storm (RainCurtains): xy its centre, camera-relative, zw its long axis's cos and sin;
                        // x, y its long and short semi-axes, z its base (camera-relative y), w its rain's strength
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

// The most optical depth a line takes through the curtains, and how bright their grey is against the horizon's.
const float RAIN_DEEPEST = 0.65;
const float RAIN_SHADE = 0.5;
// The sheets the rain hangs in, in blocks.
const float SHEETS = 70.0;

void main() {
    int count = int(Rain.x);
    float depth = texelFetch(SceneDepth, ivec2(gl_FragCoord.xy), 0).r;
    vec3 ray = lite_view_direction(texCoord);
    // Reversed depth: the sky is 0, and the curtains go on to the reach.
    float end = depth <= 0.0 ? Rain.w : min(length(lite_position_from_depth(texCoord, depth)), Rain.w);
    float optical = 0.0;
    float weighted = 0.0;
    for (int i = 0; i < 16; i++) {
        if (i >= count) {
            break;
        }
        vec4 place = RainAreas[i * 2];
        vec4 shape = RainAreas[i * 2 + 1];
        // The line in the ellipse's frame, scaled so the ellipse is the unit circle; it starts at the camera.
        vec2 from = -place.xy;
        vec2 origin = vec2(dot(from, place.zw), from.y * place.z - from.x * place.w) / shape.xy;
        vec2 heading = vec2(dot(ray.xz, place.zw), ray.z * place.z - ray.x * place.w) / shape.xy;
        float a = dot(heading, heading);
        if (a < 1.0e-12) {
            continue;
        }
        float b = dot(origin, heading);
        float c = dot(origin, origin) - 1.0;
        float disc = b * b - a * c;
        if (disc <= 0.0) {
            continue;
        }
        float root = sqrt(disc);
        float near = max((-b - root) / a, Rain.z);
        float far = min((-b + root) / a, end);
        // Only under the storm's base.
        if (ray.y > 1.0e-4) {
            far = min(far, shape.z / ray.y);
        } else if (ray.y < -1.0e-4) {
            near = max(near, shape.z / ray.y);
        } else if (shape.z < 0.0) {
            continue;
        }
        if (far <= near) {
            continue;
        }
        float middle = 0.5 * (near + far);
        float closest = length(origin + heading * middle);
        // Soft all the way in from the rim, so a curtain has no hard sides.
        float soft = 1.0 - smoothstep(0.15, 1.0, closest);
        vec3 at = ray * middle;
        vec2 world = vec2(LiteCameraBlock.xz & 2047) + lite_block_local(at).xz;
        float sheets = lite_value_noise(world / SHEETS) * 0.65 + lite_value_noise(world / (SHEETS * 0.3)) * 0.35;
        float piece = shape.w * soft * mix(0.3, 1.4, sheets) * (far - near) * Rain.y;
        optical += piece;
        weighted += piece * middle;
    }
    if (optical <= 0.0) {
        discard;
    }
    float through = exp(-min(optical, RAIN_DEEPEST));
    float distance = weighted / optical;
    vec3 grey = lite_horizon_color(ray) * RAIN_SHADE;
    // Far curtains sink into the haze as the land does.
    if (lite_feature(LITE_FEATURE_LITE_FOG) && lite_feature(LITE_FEATURE_HAZE)) {
        float haze = clamp(1.0 - exp(-lite_haze_depth(ray * distance, distance)), 0.0, 0.9);
        through = mix(through, 1.0, haze * 0.35);
    }
    fragColor = vec4(grey * (1.0 - through), 1.0 - through);
}
