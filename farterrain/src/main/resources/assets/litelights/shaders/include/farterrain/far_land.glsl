#ifndef LITELIGHTS_FARTERRAIN_FAR_LAND_GLSL
#define LITELIGHTS_FARTERRAIN_FAR_LAND_GLSL

// LiteLights' own far terrain (render.feature.farterrain.land): the push constants both stages
// read (FarLandPass.writeConstants must match) and the quad layout (FarQuad).

layout(push_constant) uniform FarLand {
    mat4 FarViewProjection;   // camera-relative position -> clip space, as the level is drawn (TAA jitter included)
    ivec4 FarSeamArea;        // xy the camera's chunk, z how many chunks round it the seam mask holds, w unused
    vec4 FarParams;           // x how far each position is pushed back (a share of its distance), y the atlas's last mip level, z hundredths of a second since the world opened (the swap fade's clock), w unused
};

const int LITE_FAR_DOWN = 0;
const int LITE_FAR_UP = 1;
const int LITE_FAR_NORTH = 2;
const int LITE_FAR_SOUTH = 3;
const int LITE_FAR_WEST = 4;
const int LITE_FAR_EAST = 5;
// A plant's two crossed cards (FarQuad.CARD, CARD_CROSSED): lit as tops, from both sides.
const int LITE_FAR_CARD = 6;

// A level swap's dither fade (FarLandSession.SWAP_FADE_MILLIS), in hundredths of a second.
const float LITE_FAR_SWAP_FADE = 25.0;

// A light's point (LITE_FAR_LIGHTS): its glow reaches this many of its voxels out from its centre,
// never fewer pixels than the least nor more than the most. Twice 1.1.4's (seedgen-speed-115).
const float LITE_FAR_LIGHT_REACH = 3.0;
const float LITE_FAR_LIGHT_MIN_PIXELS = 3.0;
const float LITE_FAR_LIGHT_MAX_PIXELS = 48.0;
// The glow's brightness at its centre, against a light's strength: half 1.1.4's.
const float LITE_FAR_LIGHT_PEAK = 0.5;

const int LITE_FAR_FLAG_CUTOUT = 1;
const int LITE_FAR_FLAG_WATER = 2;
// Ice over water (FarAppearances.FLAG_ICE): its top drawn with far water, its sides with the land,
// both over the water's colour, which is their tint.
const int LITE_FAR_FLAG_ICE = 4;
// The water under far ice, as the near water under near ice reads through it: its colour in the
// light, darkened as deep water is by its own depth (the floor under ice isn't meshed).
const float LITE_FAR_ICE_WATER = 0.55;
// Not an appearance's flag: set by the vertex shader on a snowed shaped block's faces (FarQuad),
// whose tops take a layer of the snow the land was seen with.
const int LITE_FAR_FLAG_SNOWED = 8;
// Snow's colour before lighting, as the near snowy leaves use it (weather/snow_cover.glsl), and how
// much of the surface's own texture still shows under one layer; from two layers none.
const vec3 LITE_FAR_SNOW_WHITE = vec3(0.9, 0.93, 0.97);
const float LITE_FAR_SNOW_ONE_LAYER = 0.9;

vec3 lite_far_normal(int face) {
    if (face >= LITE_FAR_CARD) {
        return vec3(0.0, 1.0, 0.0);
    }
    if (face == LITE_FAR_DOWN) {
        return vec3(0.0, -1.0, 0.0);
    }
    if (face == LITE_FAR_UP) {
        return vec3(0.0, 1.0, 0.0);
    }
    if (face == LITE_FAR_NORTH) {
        return vec3(0.0, 0.0, -1.0);
    }
    if (face == LITE_FAR_SOUTH) {
        return vec3(0.0, 0.0, 1.0);
    }
    if (face == LITE_FAR_WEST) {
        return vec3(-1.0, 0.0, 0.0);
    }
    return vec3(1.0, 0.0, 0.0);
}

// Vanilla's face shading: tops full, sides 0.8 and 0.6, bottoms half, as near terrain's vertex colour has
// it; plants' cards aren't shaded by direction, as vanilla's aren't.
float lite_far_face_shade(int face) {
    if (face == LITE_FAR_UP || face >= LITE_FAR_CARD) {
        return 1.0;
    }
    if (face == LITE_FAR_DOWN) {
        return 0.5;
    }
    return face == LITE_FAR_NORTH || face == LITE_FAR_SOUTH ? 0.8 : 0.6;
}

#endif
