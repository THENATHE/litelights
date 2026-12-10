#version 330
#extension GL_ARB_separate_shader_objects : require

// The Layered clouds (render.feature.clouds.LayeredClouds): boxes in vanilla's Fancy style, one quad
// per face, four vertices each, read from a list of faces in a texel buffer
// (Layered Clouds' LayeredFaces, two 32-bit words a face; keep the bits in step with it). Each face
// is lit flat, as Fancy's are, by LiteLights' sun, sky and moon, so the fragment shader only
// dithers. Drawn twice with the same shader (a depth pass, then the colour where the depth
// matches), so the position must come out bit for bit the same both times.

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <litelights:frame.glsl>
#include <litelights:skyfog/atmosphere.glsl>
#include <litelights:skyfog/lightning.glsl>

invariant gl_Position;

layout(std140) uniform LayeredCloudInfo {
    vec4 CloudOrigin;   // xyz the build's origin, camera-relative (the wind's drift included), y at the floor; w a step's height in blocks
    vec4 CloudCells;    // each grid's box width in blocks
    vec4 CloudBottoms;  // each grid's lowest step, in blocks over the floor
    vec4 CloudAlphas;   // each grid's opacity
    vec4 CloudColour;   // rgb the clouds' colour for the time of day; a moonlight's strength
    vec4 CloudChange;   // x the change's progress 0..1, y where the reach's fade starts, z where it ends (blocks); w how far the
                        // water's surface lies over the eye while the camera is under water (0 in the air)
    vec4 CloudWhole;    // the whole build shows where the dither is under x and at or over y: (1, 0) all of it; a build
                        // fading in over another has (p, 0) and the one it replaces (1, p) (Layered Clouds' LayeredFade)
};

uniform usamplerBuffer LayeredCloudFaces;

layout(location = 0) out vec4 vertexColor;
// x how much of the reach's fade is left; y an appearing box shows where the dither is under this
// (2: not appearing); z a going box shows where it is at or over this (-1: not going).
layout(location = 1) out vec3 vertexShown;
// Camera-relative, and the water over the eye (CloudChange.w), for the look from under water in
// layered.fsh, which is worked out per pixel.
layout(location = 2) out vec3 vertexPosition;
layout(location = 3) flat out float vertexWaterOverEye;

const int DOWN = 0;
const int UP = 1;
const int WEST = 4;
const uint APPEARING = 1u;
const uint GOING = 2u;

// Each side's corners in the unit box, wound counter-clockwise seen from outside (down, up,
// north, south, west, east).
const vec3 CORNERS[24] = vec3[](
    vec3(0.0, 0.0, 0.0), vec3(1.0, 0.0, 0.0), vec3(1.0, 0.0, 1.0), vec3(0.0, 0.0, 1.0),
    vec3(0.0, 1.0, 0.0), vec3(0.0, 1.0, 1.0), vec3(1.0, 1.0, 1.0), vec3(1.0, 1.0, 0.0),
    vec3(0.0, 0.0, 0.0), vec3(0.0, 1.0, 0.0), vec3(1.0, 1.0, 0.0), vec3(1.0, 0.0, 0.0),
    vec3(0.0, 0.0, 1.0), vec3(1.0, 0.0, 1.0), vec3(1.0, 1.0, 1.0), vec3(0.0, 1.0, 1.0),
    vec3(0.0, 0.0, 0.0), vec3(0.0, 0.0, 1.0), vec3(0.0, 1.0, 1.0), vec3(0.0, 1.0, 0.0),
    vec3(1.0, 0.0, 0.0), vec3(1.0, 1.0, 0.0), vec3(1.0, 1.0, 1.0), vec3(1.0, 0.0, 1.0)
);

const vec3 NORMALS[6] = vec3[](
    vec3(0.0, -1.0, 0.0), vec3(0.0, 1.0, 0.0), vec3(0.0, 0.0, -1.0),
    vec3(0.0, 0.0, 1.0), vec3(-1.0, 0.0, 0.0), vec3(1.0, 0.0, 0.0)
);

// Fancy's fixed shade by side (bottoms darkest, north and south a little darker than west and
// east), which is what makes the boxes read as boxes.
const float SIDE_SHADE[6] = float[](0.72, 1.0, 0.84, 0.84, 0.92, 0.92);

// The light on one face, flat over the whole face. Tops take the sun's colour and the sides
// toward the sun a little more of it; undersides the cool shade of the sky. A low sun warms what
// faces it, the undersides included once it has sunk under them, which is the warm rim a sunset
// gives each cloud. Under a tall or stormy cloud the lower faces sink into its shade.
vec3 faceLight(int side, float stepsOver, float storm) {
    vec3 normal = NORMALS[side];
    float daylight = LiteSunColor.a;
    float sunFacing = max(dot(normal, LiteSunDirection.xyz), 0.0);
    vec3 sunlit = mix(vec3(1.0), LiteSunColor.rgb, 0.55);
    vec3 skyShade = mix(vec3(0.74, 0.78, 0.86), LiteHazeColor.rgb * 1.1, 0.35);
    float lit = side == UP ? 1.0 : (side == DOWN ? 0.3 : 0.72);
    vec3 light = mix(skyShade, sunlit, lit) * SIDE_SHADE[side];
    light *= mix(0.94, 1.06, sunFacing);
    // The sunset's warmth: strongest as the sun nears the horizon, on whatever faces it.
    float lowSun = 1.0 - smoothstep(0.05, 0.45, abs(LiteSunDirection.w));
    light += LiteSunGlow.rgb * (0.35 + 0.65 * lowSun) * sunFacing * (1.0 - daylight * 0.55) * 1.8;
    float under = side == UP ? 0.2 : (side == DOWN ? 1.0 : 0.45);
    float mass = smoothstep(0.0, 22.0, stepsOver) * under * 0.36;
    // A storm's tops stay sunlit from above; its sides and base darken.
    float stormy = storm * (side == UP ? 0.06 : mix(0.18, 0.6, under));
    vec3 stormTint = mix(vec3(1.0), vec3(0.85, 0.89, 0.97), storm);
    return light * stormTint * (1.0 - min(mass + stormy, 0.8));
}

// A storm deck's walls (weather-lines-123): under a storm the walls low on a cloud, up to about a
// deck's thickness over its base, take this share of the underside's shade, so seen from below the
// deck's one-step walls don't stand out as bright zigzag lines against its dark base. They take it in
// full up to DECK_WALL_FULL steps over their level's base (a middle step, so an eight-step deck's walls are
// covered) and none from DECK_WALL_NONE steps, so a tall storm body's sides keep their own light
// above the deck and still read as sides. Fair-weather clouds (storm 0) are untouched.
const float DECK_WALL_SHADE = 0.8;
const float DECK_WALL_FULL = 4.0;
const float DECK_WALL_NONE = 10.0;

vec3 deckWallLight(int side, float stepsOver, float storm, float middleStep) {
    vec3 light = faceLight(side, stepsOver, storm);
    if (side <= UP || storm <= 0.0) {
        return light;
    }
    float low = 1.0 - smoothstep(DECK_WALL_FULL, DECK_WALL_NONE, middleStep);
    return mix(light, faceLight(DOWN, stepsOver, storm), DECK_WALL_SHADE * storm * low);
}

void hide() {
    gl_Position = vec4(0.0, 0.0, -2.0, 1.0);
    vertexColor = vec4(0.0);
    vertexShown = vec3(0.0);
    vertexPosition = vec3(0.0);
    vertexWaterOverEye = 0.0;
}

void main() {
    uvec2 face = texelFetch(LayeredCloudFaces, gl_VertexIndex / 4).xy;
    uint look = face.y;
    int step = int(look & 127u);
    int side = int((look >> 7u) & 7u);
    int shift = int((look >> 10u) & 7u);
    int run = int((look >> 13u) & 31u) + 1;
    int grid = int((look >> 18u) & 3u);
    uint change = (look >> 20u) & 3u;
    float stepsOver = float((look >> 22u) & 31u);
    float storm = float((look >> 27u) & 31u) / 31.0;
    float progress = CloudChange.x;
    // An appearing box before any of it shows, or a going one after it has gone, draws nothing; nor does a build
    // before any of it shows or after it has gone.
    if (change == APPEARING && progress <= 0.0 || change == GOING && progress >= 1.0 || CloudWhole.x <= 0.0 || CloudWhole.y >= 1.0) {
        hide();
        return;
    }

    // The box's place in its grid's cells, signed 14 bits each, and how deep the face is: rows for a
    // top or bottom, steps for a wall.
    int cellX = int(face.x << 18u) >> 18;
    int cellZ = int(face.x << 4u) >> 18;
    float depth = float((face.x >> 28u) + 1u);
    float cell = CloudCells[grid];
    float width = cell * float(1 << shift);
    vec3 size = vec3(width, CloudOrigin.w, width);
    if (side < WEST) {
        size.x *= float(run);
    } else {
        size.z *= float(run);
    }
    if (side <= UP) {
        size.z *= depth;
    } else {
        size.y *= depth;
    }
    vec3 boxCorner = vec3(float(cellX) * cell, CloudBottoms[grid] + float(step) * CloudOrigin.w, float(cellZ) * cell);
    vec3 position = CloudOrigin.xyz + boxCorner + CORNERS[side * 4 + gl_VertexIndex % 4] * size;
    gl_Position = ProjMat * ModelViewMat * vec4(position, 1.0);

    // A wall's middle step over its level's base; a top or bottom's own step.
    float middleStep = float(step) + (side <= UP ? 0.0 : depth * 0.5);
    vec3 colour = CloudColour.rgb * deckWallLight(side, stepsOver, storm, middleStep);
    // Moonlight, which the night's colour leaves out: a silver on what faces the moon.
    float moonUp = clamp(LiteMoonDirection.w * 4.0, 0.0, 1.0) * LiteAmbientColor.a;
    colour += vec3(0.07, 0.08, 0.11) * CloudColour.a * (0.35 + 0.65 * max(dot(NORMALS[side], LiteMoonDirection.xyz), 0.0)) * moonUp
        * (1.0 - 0.6 * storm);
    // Lightning lights the cloud from within: the undersides and sides most, the tops less.
    float within = side == UP ? 0.55 : (side == DOWN ? 1.0 : 0.85);
    colour += lite_flash_cloud(position) * within * 2.2;

    float fade = smoothstep(CloudChange.y, CloudChange.z, length(position.xz));
    if (lite_feature(LITE_FEATURE_LITE_FOG)) {
        // The same air as the land's along the same line of sight: haze far off, the storm fog
        // (and a cloud's veil round the camera) near.
        if (lite_feature(LITE_FEATURE_HAZE)) {
            vec4 air = lite_air(position, 1.0);
            colour = mix(colour, air.rgb, min(air.a, 0.9));
        }
        float distance = length(position);
        colour = mix(colour, lite_horizon_color(position / max(distance, 1.0e-3)), fade * 0.7);
    }
    float alpha = mix(CloudAlphas[grid], 0.96, storm);
    vertexColor = vec4(colour, alpha);
    vertexShown = vec3(1.0 - fade, min(change == APPEARING ? progress : 2.0, CloudWhole.x), max(change == GOING ? progress : -1.0, CloudWhole.y));
    vertexPosition = position;
    vertexWaterOverEye = CloudChange.w;
}
