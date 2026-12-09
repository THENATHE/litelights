#version 330
#extension GL_ARB_separate_shader_objects : require

#include <litelights:post_common.glsl>

// The water the camera is in, when it is a small body (CameraWaterBody, CameraWaterFog): the frame
// was drawn as from the air, so each pixel takes vanilla's linear water fog over only the part of
// its line of sight inside the body's box, ending at the surface seen if that comes first. Looking
// out through the glass of a fish tank the world keeps its own fog and weather, seen through a few
// blocks of water.

uniform sampler2D CameraWaterScene;
uniform sampler2D CameraWaterDepth;

layout(push_constant) uniform CameraWaterFog {
    vec4 CameraWaterLow;     // xyz the body's box, lowest corner, camera-relative; w vanilla's water fog start
    vec4 CameraWaterHigh;    // xyz its highest corner; w the water fog's end
    vec4 CameraWaterColour;  // rgb the water fog's colour; w unused
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

// How far a line from a point inside the box runs before it leaves the box.
float lite_box_exit(vec3 origin, vec3 direction, vec3 low, vec3 high) {
    vec3 safe = mix(direction, vec3(1.0e-6), lessThan(abs(direction), vec3(1.0e-6)));
    vec3 exits = max((low - origin) / safe, (high - origin) / safe);
    return max(0.0, min(min(exits.x, exits.y), exits.z));
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 scene = texelFetch(CameraWaterScene, pixel, 0);
    float depth = texelFetch(CameraWaterDepth, pixel, 0).r;
    vec3 origin = lite_view_origin();
    vec3 direction = lite_view_direction(texCoord);
    // Reversed depth: the sky is at 0.
    float seen = depth <= 0.0 ? 1.0e6 : length(lite_position_from_depth(texCoord, depth) - origin);
    float inWater = min(seen, lite_box_exit(origin, direction, CameraWaterLow.xyz, CameraWaterHigh.xyz));
    float start = CameraWaterLow.w;
    float end = CameraWaterHigh.w;
    float fog = clamp((inWater - start) / max(end - start, 1.0e-3), 0.0, 1.0);
    fragColor = vec4(mix(scene.rgb, CameraWaterColour.rgb, fog), scene.a);
}
