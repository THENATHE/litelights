#version 330
#extension GL_ARB_separate_shader_objects : require

// Beacon beams past the render distance (FarBeams): each section of a beam a strip standing on
// its beacon's block centre, turned to face the camera across, six vertices each, pulled from a
// texel buffer. Only from where the game's own beams stop (as far across from the camera as the
// render distance) out to the far land's edge.

#include <litelights:frame.glsl>
#include <litelights:farterrain/far_beams.glsl>

uniform usamplerBuffer FarBeams;

layout(location = 0) out vec3 cameraRelative;
layout(location = 1) out float across;
layout(location = 2) flat out vec3 beamColour;

const ivec2 CORNERS[6] = ivec2[](ivec2(0, 0), ivec2(1, 0), ivec2(1, 1), ivec2(0, 0), ivec2(1, 1), ivec2(0, 1));

void main() {
    uvec4 packed = texelFetch(FarBeams, gl_VertexIndex / 6);
    ivec2 corner = CORNERS[gl_VertexIndex % 6];
    int bottom = int(packed.y << 16u) >> 16;
    int height = int(packed.y >> 16u);
    // World minus the camera's block in integers first, so the position keeps its precision anywhere.
    vec3 base = vec3(ivec3(int(packed.x), bottom, int(packed.z)) - LiteCameraBlock.xyz) - LiteCameraFraction.xyz + vec3(0.5, 0.0, 0.5);
    float distance = length(base.xz);
    if (distance < FarBeamReach.x || distance > FarBeamReach.y) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }
    // As wide as the game's own beam's glow at this distance (it grows past 96 blocks so the beam
    // keeps its size on screen), and never under LITE_FAR_BEAM_MIN_PIXELS across.
    float scale = length(vec3(FarBeamViewProjection[0][1], FarBeamViewProjection[1][1], FarBeamViewProjection[2][1]));
    float leastRadius = LITE_FAR_BEAM_MIN_PIXELS * 0.5 * distance / max(scale * LiteScreen.y * 0.5, 1.0);
    float radius = max(LITE_FAR_BEAM_GLOW_RADIUS * max(1.0, distance / 96.0), leastRadius);
    vec3 side = vec3(-base.z, 0.0, base.x) / max(distance, 1.0);
    across = float(corner.x) * 2.0 - 1.0;
    vec3 position = base + side * radius * across + vec3(0.0, float(corner.y * height), 0.0);
    cameraRelative = position;
    beamColour = vec3(float((packed.w >> 16u) & 255u), float((packed.w >> 8u) & 255u), float(packed.w & 255u)) / 255.0;
    gl_Position = FarBeamViewProjection * vec4(position, 1.0);
}
