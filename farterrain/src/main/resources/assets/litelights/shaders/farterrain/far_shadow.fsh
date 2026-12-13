#version 330
#extension GL_ARB_separate_shader_objects : require

// Far shadows at half resolution (render.feature.farterrain.FarShadows), for every pixel past the
// point where the cached sun map fades out: r = how much the sun (or moon) reaches it, g = its
// distance from the camera, for the far-terrain pass's depth-aware upsample, b = how open it is to
// the sky round it (the far land's ambient occlusion, 1 where it is off).
//
// Screen space (always): marches from the pixel toward the light through the depth buffer. It
// finds hills and mountains between the pixel and the light that are on screen.
// LITE_FAR_SHADOW_HEIGHTFIELD (Advanced): also marches the cached heightfield of the loaded land
// around the camera (FarHeightfield), which finds casters off screen too, such as a mountain
// behind the camera. The darker of the two wins.
//
// In these passes FarSwitches holds the heightfield's values: x its lowest block height, y blocks
// it covers around the camera, z how far to march in blocks, w its highest texel; FarDepthInfo.x is
// 1 on side B of the A/B timing switch farshadows.full_march (every texel read, as up to 1.3.3);
// and FarPlayer the player the camera
// follows: xyz the middle of their body, camera-relative, w how far around it the screen march
// ignores what it sees (0: nobody).

#include <litelights:farterrain/source.glsl>

uniform sampler2D SceneDepth;
#ifdef LITE_FAR_SHADOW_HEIGHTFIELD
// Top surface per block column, world x and z modulo the texture size; 0 = nothing known there.
uniform sampler2D HeightField;
// The highest texel of each chunk's 16 x 16 in HeightField, chunk x and z modulo its size.
uniform sampler2D HeightMax;
#endif

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const int LITE_FAR_SCREEN_STEPS = 20;
const int LITE_FAR_HEIGHT_STEPS = 40;

vec2 lite_far_project(vec3 position, mat4 viewProjection) {
    vec4 clip = viewProjection * vec4(position, 1.0);
    return clip.w > 0.05 ? clip.xy / clip.w * 0.5 + 0.5 : vec2(-1.0);
}

// The player's own body and what they hold fill much of the screen in third person; they never
// cast far shadows.
bool lite_far_is_player(vec3 seenPosition) {
    return FarPlayer.w > 0.0 && distance(seenPosition, FarPlayer.xyz) < FarPlayer.w;
}

// Only land can cast a far shadow. The sky, the sun and the moon leave the depth buffer at the far
// plane (lite_far_has_depth), and the land at the edge of the render distance, which the
// render-distance fade has mostly turned the sky's colour (brightest round a low sun), counts as
// sky too: four fifths of the way through the fade (LiteFogRange) it reads as sky, and would otherwise darken the land in front of it, as if
// the sun cast a shadow.
bool lite_far_can_cast(vec3 seenPosition) {
    float skyFromHere = mix(LiteFogRange.x, LiteFogRange.y, 0.8);
    return length(seenPosition.xz) < skyFromHere && !lite_far_is_player(seenPosition);
}

float lite_far_screen_visibility(vec3 position, float distance, vec3 light) {
    mat4 viewProjection = LiteViewProjection;
    // Steps grow with distance: a pixel 1000 blocks out looks for hills tens of blocks away, not
    // for the block next to it, which the depth buffer can't resolve there anyway.
    float step = max(1.0, distance * 0.012);
    float travelled = step * 1.5;
    for (int i = 0; i < LITE_FAR_SCREEN_STEPS; i++) {
        vec3 point = position + light * travelled;
        vec2 uv = lite_far_project(point, viewProjection);
        if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) {
            break;
        }
        float depth = texture(SceneDepth, uv).r;
        if (lite_far_has_depth(depth)) {
            vec3 seenPosition = lite_far_position(uv, depth);
            float seen = length(seenPosition);
            float along = length(point);
            // In front of the ray by more than the step error, and not so far in front that it is
            // a separate thing the ray passes behind. How deep a thing can be is held to half its
            // own distance as well as to how far the ray has come. With a low sun behind the camera
            // a long march comes back toward it, and a tree a few blocks away covers the ray on
            // screen while the ray is hundreds of blocks behind the tree in open air; up to 1.2.1
            // that shaded a patch of far land far bigger than the tree's shadow, which moved with it.
            float gap = along - seen;
            float thickness = min(travelled * 0.6 + 16.0, seen * 0.5 + 4.0);
            if (gap > step * 0.5 && gap < thickness && lite_far_can_cast(seenPosition)) {
                vec2 edge = min(uv, 1.0 - uv);
                return 1.0 - smoothstep(0.0, 0.05, min(edge.x, edge.y));
            }
        }
        step *= 1.12;
        travelled += step;
    }
    return 1.0;
}

// Ambient occlusion on far land, past FarShadowRange.w (the render distance's edge; 0: off). In a
// few directions across the screen, the steepest rise of the land within a reach that grows with
// distance, measured from the surface's own plane and weighed down toward the reach's end, so a
// cliff foot or a valley floor darkens and open ground, or a hill far behind, doesn't. A pixel's
// four directions are turned by where it lies in a 2 x 2 block, which the upsample then averages.
const int LITE_FAR_AO_DIRECTIONS = 4;
const int LITE_FAR_AO_STEPS = 4;
// The reach: this share of the distance, in blocks, within these bounds, and at most this many pixels.
const float LITE_FAR_AO_REACH = 0.03;
const float LITE_FAR_AO_MIN_REACH = 6.0;
const float LITE_FAR_AO_MAX_REACH = 64.0;
const float LITE_FAR_AO_MAX_PIXELS = 48.0;
// A rise this steep or less (the sine of its angle) counts as open: gentle slopes and the depth
// buffer's own steps don't darken.
const float LITE_FAR_AO_BIAS = 0.15;
// Kept weak (the study's warning: halos at depth edges): at most this much darker.
const float LITE_FAR_AO_STRENGTH = 0.6;
const float LITE_FAR_AO_MOST = 0.35;

float lite_far_ambient_open(ivec2 pixel, ivec2 full, vec3 position, float distance) {
    if (FarShadowRange.w <= 0.0 || length(position.xz) < FarShadowRange.w - LITE_FAR_AO_FADE) {
        return 1.0;
    }
    float reach = clamp(distance * LITE_FAR_AO_REACH, LITE_FAR_AO_MIN_REACH, LITE_FAR_AO_MAX_REACH);
    // Pixels a block spans at this distance: the projection's scale is the length of the matrix's
    // second row (the view only turns things).
    float scale = length(vec3(LiteViewProjection[0][1], LiteViewProjection[1][1], LiteViewProjection[2][1]));
    float reachPixels = min(reach * scale * float(full.y) * 0.5 / max(distance, 1.0), LITE_FAR_AO_MAX_PIXELS);
    if (reachPixels < 2.0) {
        return 1.0;
    }
    vec3 normal = lite_far_normal(SceneDepth, pixel, position);
    ivec2 cell = (pixel >> 1) & 1;
    float turn = float(cell.x + cell.y * 2) * 0.25 + 0.125;
    float occluded = 0.0;
    for (int d = 0; d < LITE_FAR_AO_DIRECTIONS; d++) {
        float angle = (float(d) + turn) * 6.2831853 / float(LITE_FAR_AO_DIRECTIONS);
        vec2 direction = vec2(cos(angle), sin(angle));
        float steepest = 0.0;
        for (int s = 1; s <= LITE_FAR_AO_STEPS; s++) {
            ivec2 at = pixel + ivec2(round(direction * reachPixels * float(s) / float(LITE_FAR_AO_STEPS)));
            if (any(lessThan(at, ivec2(0))) || any(greaterThanEqual(at, full))) {
                break;
            }
            float depth = texelFetch(SceneDepth, at, 0).r;
            if (!lite_far_has_depth(depth)) {
                continue;
            }
            vec3 toSeen = lite_far_position((vec2(at) + 0.5) / vec2(full), depth) - position;
            float apart = dot(toSeen, toSeen);
            if (apart > reach * reach || apart < 1.0e-4) {
                continue;
            }
            float rise = dot(normal, toSeen) * inversesqrt(apart);
            steepest = max(steepest, (rise - LITE_FAR_AO_BIAS) * (1.0 - apart / (reach * reach)));
        }
        occluded += steepest;
    }
    return 1.0 - min(occluded / float(LITE_FAR_AO_DIRECTIONS) * LITE_FAR_AO_STRENGTH, LITE_FAR_AO_MOST);
}

#ifdef LITE_FAR_SHADOW_HEIGHTFIELD
// A sample whose ray passes at least this far above the land, per block travelled, is fully lit and
// can't change the answer: the penumbra's smoothstep ends at 0.03, so a clearance of 0.04 or more
// only ever adds a 1 to the minimum. The margin keeps float rounding well clear of that edge.
const float LITE_FAR_HEIGHT_CLEAR = 0.04;

// Whether a ray starting at startHeight and rising `rise` a block passes LITE_FAR_HEIGHT_CLEAR above
// `top` all the way from `from` to `to` blocks out. The test is linear in the distance, so its two
// ends decide it.
bool lite_far_clear_above(float top, float startHeight, float rise, float from, float to) {
    float slope = rise - LITE_FAR_HEIGHT_CLEAR;
    return startHeight - top + slope * from >= 0.0 && startHeight - top + slope * to >= 0.0;
}

float lite_far_height_visibility(vec3 position, vec3 light) {
    float across = length(light.xz);
    if (across < 1.0e-3) {
        return 1.0;
    }
    vec2 heading = light.xz / across;
    float rise = light.y / across;
    vec3 world = vec3(LiteCameraBlock.xyz) + lite_block_local(position);
    ivec2 size = textureSize(HeightField, 0);
    ivec2 chunkSlots = textureSize(HeightMax, 0);
    float covered = FarSwitches.y;
    float startHeight = world.y + 0.6;
    // The highest land the heightfield holds anywhere (FarHeightfield.highest), as a top surface.
    float highestTop = FarSwitches.x + FarSwitches.w;
    float step = 1.0;
    float travelled = 1.5;
    float clearance = 1.0e9;
    // The chunk the last samples fell in and its highest column (FarHeightfield's chunk maxima):
    // the march visits the same sample points as before, but a sample whose ray clears its whole
    // chunk's highest column skips its texel read (empty-space skipping, an idea transferred from a
    // voxel brick mask). Up to about 100 blocks out several samples share a chunk.
    ivec2 cellOfTop = ivec2(0x7FFFFFFF);
    float cellTop = 0.0;
    bool skipping = FarDepthInfo.x < 0.5;
    for (int i = 0; i < LITE_FAR_HEIGHT_STEPS && travelled < FarSwitches.z; i++) {
        // Above everything stored for the rest of the march: nothing further can shade it.
        if (skipping && lite_far_clear_above(highestTop, startHeight, rise, travelled, FarSwitches.z)) {
            break;
        }
        vec2 column = world.xz + heading * travelled;
        if (length(column - vec2(LiteCameraBlock.xz)) > covered) {
            break;
        }
        ivec2 block = ivec2(floor(column));
        ivec2 cell = block >> 4;
        if (cell != cellOfTop) {
            cellOfTop = cell;
            cellTop = texelFetch(HeightMax, cell & (chunkSlots - 1), 0).r * 65535.0;
        }
        bool clearOfCell = skipping
            && (cellTop < 0.5 || lite_far_clear_above(FarSwitches.x + cellTop, startHeight, rise, travelled, travelled));
        if (!clearOfCell) {
            ivec2 texel = block & (size - 1);
            float stored = texelFetch(HeightField, texel, 0).r * 65535.0;
            if (stored > 0.5) {
                float top = FarSwitches.x + stored;
                float rayHeight = world.y + 0.6 + rise * travelled;
                // How far above the land the ray passes, relative to how far it has come: the penumbra.
                clearance = min(clearance, (rayHeight - top) / travelled);
            }
        }
        step *= 1.1;
        travelled += step;
    }
    return smoothstep(-0.01, 0.03, clearance);
}
#endif

void main() {
    ivec2 full = textureSize(SceneDepth, 0);
    ivec2 pixel = min(ivec2(texCoord * vec2(full)), full - 1);
    float depth = texelFetch(SceneDepth, pixel, 0).r;
    if (!lite_far_has_depth(depth)) {
        fragColor = vec4(1.0, 65000.0, 1.0, 0.0);
        return;
    }
    vec3 position = lite_far_position((vec2(pixel) + 0.5) / vec2(full), depth);
    float distance = length(position);
    float open = lite_far_ambient_open(pixel, full, position, distance);
    vec3 light = LiteShadowLightDirection.xyz;
    if (length(position.xz) < FarShadowRange.x || light.y <= 0.0 || LiteShadowFade.y <= 0.0) {
        fragColor = vec4(1.0, distance, open, 0.0);
        return;
    }
    // The sea floor takes the shadow that falls on the water above it. Before translucent terrain
    // the depth under LiteLights' own water is the floor's, and marched from down there every rise of the floor and the water's own column shaded it:
    // long dark streaks seen through the water with a low sun.
    vec3 from = position;
    if (position.y < FarShadowRange.z - 0.5) {
        from.y = FarShadowRange.z;
    }
    float visibility = lite_far_screen_visibility(from, distance, light);
    #ifdef LITE_FAR_SHADOW_HEIGHTFIELD
    visibility = min(visibility, lite_far_height_visibility(from, light));
    #endif
    fragColor = vec4(visibility, distance, open, 0.0);
}
