#ifndef LITELIGHTS_FARTERRAIN_FAR_BEAMS_GLSL
#define LITELIGHTS_FARTERRAIN_FAR_BEAMS_GLSL

// Beacon beams past the render distance (FarBeams): the push constants both stages read
// (FarBeams.draw must match).

layout(push_constant) uniform FarBeamConstants {
    mat4 FarBeamViewProjection;   // camera-relative position -> clip space, as the level is drawn
    vec4 FarBeamReach;            // x where the game's own beams stop, y where far land ends, both in blocks across from the camera; zw unused
};

// The game's beam: a solid core 0.2 of a block out from its middle, a glow to 0.25 (BeaconRenderer).
const float LITE_FAR_BEAM_GLOW_RADIUS = 0.25;
const float LITE_FAR_BEAM_CORE = 0.8;
const float LITE_FAR_BEAM_MIN_PIXELS = 2.0;

#endif
