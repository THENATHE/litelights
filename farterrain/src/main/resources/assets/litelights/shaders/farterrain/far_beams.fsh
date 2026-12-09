#version 330
#extension GL_ARB_separate_shader_objects : require

// Beacon beams past the render distance (FarBeams): the beam's colour at full brightness, day or
// night, as the game draws it, solid in the middle and faint at its glow's edges, then hazed by the
// air between as far land is (lite_fog).

#include <minecraft:fog.glsl>
#include <litelights:frame.glsl>
#include <litelights:material.glsl>
#include <litelights:shadow.glsl>
#include <litelights:lighting.glsl>
#include <litelights:surface.glsl>
#include <litelights:hooks/sky_fog.glsl>
#include <litelights:farterrain/far_beams.glsl>

layout(location = 0) in vec3 cameraRelative;
layout(location = 1) in float across;
layout(location = 2) flat in vec3 beamColour;

layout(location = 0) out vec4 fragColor;

void main() {
    vec4 color = vec4(beamColour, abs(across) < LITE_FAR_BEAM_CORE ? 1.0 : 0.25);
    LiteSurface surface;
    surface.position = cameraRelative;
    surface.normal = vec3(0.0, 1.0, 0.0);
    surface.uv = vec2(0.0);
    surface.textureTexels = vec2(1.0);
    surface.lightCoord = vec2(240.0, 240.0);
    surface.material = 0;
    surface.kind = LITE_SURFACE_TERRAIN;
    surface.facing = 1.0;
    surface.shadow = 1.0;
    if (!lite_fog(color, surface, FogColor)) {
        color = apply_fog(color, fog_spherical_distance(cameraRelative), fog_cylindrical_distance(cameraRelative),
            FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
    }
    fragColor = color;
}
