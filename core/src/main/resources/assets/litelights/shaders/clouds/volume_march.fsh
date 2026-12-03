#version 330
#extension GL_ARB_separate_shader_objects : require

// The volumetric Dynamic clouds, first pass, at a fraction of the screen's resolution
// (render.feature.clouds.CloudVolume): each pixel's line of sight is stepped through the sky's
// cloud, from where it enters the clouds' heights to where it leaves them, meets the scene or
// passes the reach. The cloud at each step comes from the cloud field's column maps
// (clouds.volume.CloudMap, near and far, blended between two builds already): a soft span per
// band of sky, its edges worn into round billows by 3D noise, and the map read a little off to
// the side by more noise, so outlines lean, bulge and overhang. Each step is lit by the sun (or
// the moon) through the cloud toward it, read from the maps a few times along the way, with
// light scattered within the cloud and the sky's light from above. The result is the light the
// cloud sends along the line and how much of what lies behind shows through, with the distance
// at which the cloud first hides half of it, for the depth pass.
//
// Steps grow with distance and stride over empty sky; their number is fixed by the Cloud quality
// row, so no loop runs on data.

#include <litelights:post_common.glsl>
#include <litelights:skyfog/atmosphere.glsl>
#include <litelights:skyfog/lightning.glsl>
#include <litelights:clouds/volume.glsl>

uniform sampler2D SceneDepth;
uniform sampler2D NearMap;
uniform sampler2D FarMap;
uniform sampler2D CloudNoise;
uniform sampler2D CloudLumps;
uniform sampler2D NearCells;
uniform sampler2D FarCells;

layout(std140) uniform CloudVolumeInfo {
    vec4 NearPlace;    // xy the near map's corner, camera-relative; z its blocks per texel; w how far from its middle it is used whole (blocks)
    vec4 FarPlace;     // the same for the far map; w how far from the near map's middle the far one has taken over
    vec4 NearCentre;   // xy the near map's middle, camera-relative; z where the reach's fade starts, w the reach (blocks)
    vec4 CloudShape;   // x the floor, camera-relative y; y extinction per block in a solid cloud; z the noise's period (blocks); w the detail's reach (blocks)
    vec4 CloudColour;  // rgb the clouds' colour for the time of day; a moonlight's strength
    vec4 NoisePlace;   // xyz the camera in the noise's frame (cloud space, wrapped by the coarse warp's period, four of the billows'); w the frame's number (0 to 63), for the steps' start
    vec4 MarchSteps;   // x the most steps, y how much a step grows with distance, z light samples (1 to 4), w the shortest step (blocks)
    vec4 HeldLow;      // xy the low band's heights over the floor where the shown maps hold cloud, with room for the noise; zw the second band's
    vec4 HeldHigh;     // xy the third band's, zw the fourth's (bottom over top: none)
    vec4 Cells;        // x 1 to stride on where the cells say no cloud can be (0: read every step, for timing); y texels a cell;
                       // z, w how far a stride from such a place passes no cloud in the near and far map (CloudMap.cellClearance)
    vec4 Rain;         // x how many storms' rain follows, y extinction per block at full strength, z where the curtains begin (blocks)
    vec4 RainAreas[32]; // two per storm (RainCurtains): xy its centre, camera-relative, zw its long axis's cos and sin;
                        // x, y its long and short semi-axes, z its base (camera-relative y), w its rain's strength
};

layout(location = 0) in vec2 texCoord;
// rgb the light the cloud sends along the line, a: the whole number is the distance at which the
// cloud first hides half of what is behind, or where most of its light comes from when it never
// does (0: no cloud), the fraction how much shows through (under 0.5: it hides half).
layout(location = 0) out vec4 cloudOut;

const int MOST_STEPS = 160;
// Over empty sky a step is this many times longer.
const float EMPTY_STRIDE = 2.2;
const float LONGEST_STEP = 260.0;
// Each band's heights over the floor where it can hold cloud, so its texel is only read there.
const vec2 BAND_HEIGHTS[4] = vec2[](vec2(0.0, 1600.0), vec2(320.0, 820.0), vec2(680.0, 1200.0), vec2(1060.0, 1600.0));
// How deep the billows wear into each band's edges, and the finer heads after them: shallow enough
// that a heaped cloud keeps a full, rounded body with lobes on it rather than shreds, and the small
// alto and cirro puffs stay puffs rather than specks.
const float BAND_BILLOWS[4] = float[](0.62, 0.6, 0.45, 0.4);
const float BAND_HEADS[4] = float[](0.45, 0.35, 0.2, 0.2);
// How much each band's envelope swells before it is worn: the low clouds' bodies fill out above
// their base into bulbous masses instead of tapering to wedges.
const float BAND_SWELL[4] = float[](1.35, 1.15, 1.0, 1.0);
// How much of the warps each band takes: the low clouds less, so they lean without stretching.
const float BAND_WARP[4] = float[](0.6, 1.0, 1.0, 1.0);
// How dense each band's cloud is at most, against the low clouds': the high ones are thin.
const float BAND_THICKNESS[4] = float[](1.0, 0.85, 0.7, 0.3);
// How dark the creases between billows are against their heads.
const float BILLOW_SHADE = 0.85;
// The underside: a span's base sags unevenly by up to this share of its thickness (and never more
// than BASE_SAG_MOST blocks, nor under the floor), in broad swells and in the billows' lobes, and
// rounds in over BASE_ROUNDING of its thickness, so a cloud is a blob all the way round with its
// edge curling under rather than ending on a level plane.
const float BASE_SAG = 0.22;
const float BASE_SAG_MOST = 60.0;
const float BASE_ROUNDING = 0.25;
// How far the noise pushes the map's lookup about, in blocks, so outlines lean and overhang: a fine
// push with the billows, and a coarse one four times as wide that grows from nothing at the floor
// over the first COARSE_WARP_RISE blocks, so tall clouds lean and bulge while bases stay put.
const float WARP = 30.0;
const float COARSE_WARP = 48.0;
const float COARSE_WARP_RISE = 160.0;
// The fine heads' noise is this many times finer than the billows'.
const float HEADS_SCALE = 4.0;
// Toward the light: the samples share this much path (blocks), closer together near the point, so
// every Cloud quality step sees as far toward the sun and only the detail differs.
const float LIGHT_REACH = 400.0;
// Light on its way in is taken away by this share of the extinction seen along the line: what the
// cloud scatters forward still lights what lies behind.
const float LIGHT_EXTINCTION = 0.38;
// The heaped and storm clouds (the low band, all but stratus) are soft rolling billows, as in
// 1.1.3 (the owner, 1.1.8: the cellular lumps read as "voronoi noise solids", "not fluffy but
// rather kinda sharp"): the billows at twice their size (BIG_BILLOWS_PERIODS) carry the ordinary
// ones, BIG_BILLOW_SHARE of each, so big rolling forms bear smaller puffs with no cell size showing.
// The lumps atlas only gives the broad rise and fall of the base (its alpha, smooth gradient noise).
const float LUMPS_PERIODS = 2.0;
const float BIG_BILLOWS_PERIODS = 2.0;
const float BIG_BILLOW_SHARE = 0.6;
// A mass this thick (blocks) or less counts as small, this thick or more as big: a small one is
// worn SMALL_WEAR as deep, so it keeps its outline.
const vec2 LUMP_SIZE = vec2(50.0, 220.0);
const float SMALL_WEAR = 0.6;
// How deep the billows wear into a heaped cloud, how much it swells before that, and how dark the
// shallow hollows between billows are.
const float LUMP_WEAR = 0.62;
const float LUMP_SWELL = 1.4;
const float LUMP_SHADE = 0.86;
// The fine heads on a heaped cloud's edge, against the other clouds' (BAND_HEADS): a little fluff.
const float HEAPED_HEADS = 0.6;
// The underside of a heaped cloud follows its billows: a billow hangs below the base by up to this
// share of the cloud's thickness (and never more than LUMP_HANG_MOST blocks), a hollow draws the
// base up, and the broad gradient lifts and lowers whole stretches.
const float LUMP_HANG = 0.25;
const float LUMP_HANG_MOST = 80.0;
// A heaped cloud fades in over half its thickness below its top, but over no fewer and no more
// blocks than these (and six tenths of that above its base), so its edge is a deep soft fringe of
// vapour, a small cloud still fills and a big one's rim never does. It stands this share of its
// thickness higher to make up for the fade.
const vec2 LUMP_FRINGE = vec2(40.0, 80.0);
const float LUMP_RISE = 0.05;
// How the light at a point is made up: straight from the sun or moon through the cloud, scattered
// on within it (two terms reaching deeper and deeper), a floor of light that reaches anywhere in a
// lit cloud, and the sky's light from above, more at the top of a span than at its base.
const float DIRECT_SHARE = 0.55;
const float DEEP_LIGHT = 0.18;
const float SKY_SHARE = 0.55;

// Whether a band can hold cloud at a height over the floor: within its own range and within the
// heights the shown maps hold for it (CloudVolume: each band's lowest bottom and highest top over
// both maps and both builds, with room for the base hanging and the top rising), so a step where
// no band has any cloud reads nothing at all.
bool bandHolds(int index, float height) {
    vec2 held = index == 0 ? HeldLow.xy : (index == 1 ? HeldLow.zw : (index == 2 ? HeldHigh.xy : HeldHigh.zw));
    return height >= max(BAND_HEIGHTS[index].x, held.x) && height <= min(BAND_HEIGHTS[index].y, held.y);
}

// The room round the heights the maps hold cloud at, as CloudVolume.HELD_BELOW and HELD_ABOVE give
// it for the bands: the base hanging and the top rising in this shader.
const float HELD_BELOW = 100.0;
const float HELD_ABOVE = 100.0;
// How far the choice of map may differ between a point and its pushed lookup, in blocks.
const float CELLS_HANDOVER_SLACK = 100.0;

// A cell's lowest bottom and highest top over the floor (CloudMap's cells), none off the map.
vec2 cellHeights(sampler2D cells, vec3 place, vec2 xz) {
    ivec2 cell = ivec2(floor((xz - place.xy) / (place.z * Cells.y)));
    if (any(lessThan(cell, ivec2(0))) || any(greaterThanEqual(cell, textureSize(cells, 0)))) {
        return vec2(1.0e9, -1.0e9);
    }
    return texelFetch(cells, cell, 0).rg;
}

// Whether no band's cloud can be met at this height over this place, the noise's sideways push of
// the lookup allowed for (the cells of both builds being blended): the march then strides on
// without reading the noise or the maps.
bool cellsEmpty(vec2 xz, float height) {
    if (Cells.x < 0.5) {
        return false;
    }
    float fromNear = length(xz - NearCentre.xy);
    vec2 heights = vec2(1.0e9, -1.0e9);
    if (fromNear < FarPlace.w + CELLS_HANDOVER_SLACK) {
        heights = cellHeights(NearCells, NearPlace.xyz, xz);
    }
    if (fromNear > NearPlace.w - CELLS_HANDOVER_SLACK) {
        vec2 far = cellHeights(FarCells, FarPlace.xyz, xz);
        heights = vec2(min(heights.x, far.x), max(heights.y, far.y));
    }
    return height < heights.x - HELD_BELOW || height > heights.y + HELD_ABOVE;
}

// Along a line rising (or falling) by rise per block, from a height no band holds cloud at: how far
// to the next height one does, in blocks along the line; negative when none lies ahead.
float toNextHeld(float height, float rise) {
    float ahead = 1.0e9;
    for (int i = 0; i < 4; i++) {
        vec2 held = i == 0 ? HeldLow.xy : (i == 1 ? HeldLow.zw : (i == 2 ? HeldHigh.xy : HeldHigh.zw));
        float bottom = max(BAND_HEIGHTS[i].x, held.x);
        float top = min(BAND_HEIGHTS[i].y, held.y);
        if (top < bottom) {
            continue;
        }
        if (rise > 1.0e-5 && bottom > height) {
            ahead = min(ahead, (bottom - height) / rise);
        } else if (rise < -1.0e-5 && top < height) {
            ahead = min(ahead, (top - height) / rise);
        }
    }
    return ahead < 1.0e9 ? ahead : -1.0;
}

// The cloud's span over a point, the near map's or the far one's, blended where one hands over.
vec4 band(vec2 xz, int index) {
    float fromNear = length(xz - NearCentre.xy);
    if (fromNear <= NearPlace.w) {
        return lite_cloud_band(NearMap, NearPlace.xyz, xz, index);
    }
    vec4 far = lite_cloud_band(FarMap, FarPlace.xyz, xz, index);
    if (fromNear >= FarPlace.w) {
        return far;
    }
    vec4 near = lite_cloud_band(NearMap, NearPlace.xyz, xz, index);
    return mix(near, far, smoothstep(NearPlace.w, FarPlace.w, fromNear));
}

// The cloud's envelope at a point, no noise: for the light's samples, which only need its bulk.
// lowWarp is a heaped cloud's warp at the lit point, taken for the low band's samples too, so its
// light follows the outline it is drawn with rather than changing sharply at the map's own rim.
float envelopeAt(vec3 position, vec2 lowWarp) {
    float height = position.y - CloudShape.x;
    float densest = 0.0;
    for (int i = 0; i < 4; i++) {
        if (!bandHolds(i, height)) {
            continue;
        }
        vec2 xz = i == 0 ? position.xz + lowWarp : position.xz;
        densest = max(densest, lite_cloud_envelope(band(xz, i), height) * BAND_THICKNESS[i]);
    }
    return densest;
}

// A heaped cloud's base over a column, lowered under lumps and raised at clefts. It may come down
// toward the floor but eases off as it nears it, so it never lies flat along the floor.
float heapedBase(float bottom, float thickness, float lumps, float broad) {
    float reach = min(LUMP_HANG * thickness, LUMP_HANG_MOST);
    float hang = reach * (1.3 * (lumps - 0.5) + 0.3 * (broad - 0.5));
    if (hang <= 0.0) {
        return bottom - hang;
    }
    float room = max(bottom - 2.0, 1.0);
    return bottom - room * (1.0 - exp(-hang / room));
}

// The cloud at a point: x its density (0..1 of a solid low cloud's), y its storminess, z how high
// in its span the point is, w how much light reaches into it there (less in the creases between
// billows, and less again in the clefts between lumps). detail
// fades the fine heads out with distance; worn fades the billows' wear out further off, where the
// steps are long and a cloud is a few columns of the far map wide, so a distant cloud keeps its soft
// body rather than breaking into specks.
// lightWarp is the warp the light's samples take for the low band (envelopeAt).
vec4 cloudAt(vec3 position, float detail, float worn, out vec2 lightWarp) {
    float height = position.y - CloudShape.x;
    lightWarp = vec2(0.0);
    if (!bandHolds(0, height) && !bandHolds(1, height) && !bandHolds(2, height) && !bandHolds(3, height)) {
        return vec4(0.0);
    }
    vec4 noise = lite_cloud_noise(CloudNoise, (position + NoisePlace.xyz) / CloudShape.z);
    vec2 coarse = lite_cloud_noise(CloudNoise, (position + NoisePlace.xyz) / (CloudShape.z * 4.0)).ba;
    vec2 warp = (noise.ba - 0.5) * (2.0 * WARP) + (coarse - 0.5) * (2.0 * COARSE_WARP) * smoothstep(0.0, COARSE_WARP_RISE, height);
    float billowShade = mix(BILLOW_SHADE, 1.0, noise.r);
    vec4 cloud = vec4(0.0, 0.0, 0.0, billowShade);
    for (int i = 0; i < 4; i++) {
        if (!bandHolds(i, height)) {
            continue;
        }
        vec4 span = band(position.xz + warp * BAND_WARP[i], i);
        if (span.b < 0.004) {
            continue;
        }
        float bottom = span.r * LITE_CLOUD_HEIGHT_RANGE;
        float top = span.g * LITE_CLOUD_HEIGHT_RANGE;
        float thickness = max(top - bottom, 1.0);
        // The low band's alpha says whether the cloud is heaped, from 128 of 255 up, and how stormy
        // above that (CloudMap.HEAPED); stratus is 0.
        float heaped = i == 0 ? smoothstep(0.2, 0.45, span.a) : 0.0;
        if (i == 0) {
            lightWarp = warp * (BAND_WARP[0] * heaped);
        }
        float storm = i == 0 ? clamp((span.a * 255.0 - 128.0) / 127.0, 0.0, 1.0) : span.a;
        float crease = noise.r;
        float shade = billowShade;
        float base = max(bottom - min(BASE_SAG * thickness, BASE_SAG_MOST) * (0.3 * coarse.x + 0.7 * noise.r), 2.0);
        float swell = BAND_SWELL[i];
        float billows = BAND_BILLOWS[i];
        float rounded = smoothstep(base, base + max(LITE_CLOUD_BASE_SOFTNESS, BASE_ROUNDING * thickness), height)
            * (1.0 - smoothstep(top - thickness * LITE_CLOUD_TOP_SOFTNESS, top, height));
        if (heaped > 0.0) {
            float broad = lite_cloud_noise(CloudLumps, (position + NoisePlace.xyz) / (CloudShape.z * LUMPS_PERIODS)).a;
            float big = lite_cloud_noise(CloudNoise, (position + NoisePlace.xyz) / (CloudShape.z * BIG_BILLOWS_PERIODS)).r;
            // A small mass is worn less deep, so it keeps its own outline instead of dissolving.
            float size = smoothstep(LUMP_SIZE.x, LUMP_SIZE.y, thickness);
            float lumps = mix(noise.r, big, BIG_BILLOW_SHARE * mix(0.5, 1.0, size));
            // A heaped cloud fades in over a set depth from its top and base rather than a share of
            // its thickness, so a thin rim never fills solid: the lumps wear its sides into lobes
            // as they do its top, where a share of a rim's thickness left a sheer wall that stood
            // as a straight upright line. Raised a little so the lumps heap up as turrets.
            float heapedTop = top + LUMP_RISE * thickness;
            float heapedBottom = heapedBase(bottom, thickness, lumps, broad);
            float fringe = clamp(0.5 * thickness, LUMP_FRINGE.x, LUMP_FRINGE.y);
            float heapedRounded = smoothstep(heapedBottom, heapedBottom + fringe * 0.6, height)
                * (1.0 - smoothstep(heapedTop - fringe, heapedTop, height));
            rounded = mix(rounded, heapedRounded, heaped);
            crease = mix(crease, lumps, heaped);
            shade = mix(shade, mix(LUMP_SHADE, 1.0, lumps), heaped);
            swell = mix(swell, LUMP_SWELL, heaped);
            billows = mix(billows, LUMP_WEAR * mix(SMALL_WEAR, 1.0, size), heaped);
        }
        float envelope = min(span.b * rounded * swell, 1.0);
        if (envelope <= 0.0) {
            continue;
        }
        float within = lite_cloud_height_in(span, height);
        // Billows (or lumps) wear the edges and the underside alike, so lobes hang below a cloud as they bulge from its sides.
        float wear = billows * (1.0 - crease) * worn;
        // Worn through a smooth step rather than a straight cut, so the billows' edges round off
        // into soft fringes with no crease where the wear starts.
        float density = smoothstep(0.0, 1.0, (envelope - wear) / max(1.0 - wear, 0.05));
        if (density > 0.0 && density < 1.0 && detail > 0.0) {
            float heads = lite_cloud_noise(CloudNoise, (position + NoisePlace.xyz) * (HEADS_SCALE / CloudShape.z)).g;
            float fine = BAND_HEADS[i] * detail * (1.0 - heads) * mix(1.0, HEAPED_HEADS, heaped);
            density = smoothstep(0.0, 1.0, (density - fine) / max(1.0 - fine, 0.05));
        }
        // Thin at the fringe and solid inside, so edges are soft rather than cut.
        density *= density * BAND_THICKNESS[i];
        if (density > cloud.x) {
            cloud = vec4(density, storm, within, shade);
        }
    }
    return cloud;
}

// The rain under distant storms: how much of it a line of sight crosses, as optical depth (x), and
// how far along the line it is on average (y), out to end. Each storm's rain falls in an ellipse
// from its base to the ground; the line's chord through it below the base counts, thinning toward
// the ellipse's rim so a curtain's sides are soft, and broken up by the noise so it hangs in sheets.
vec2 rainCurtains(vec3 eye, vec3 ray, float end) {
    float depth = 0.0;
    float weighted = 0.0;
    int count = int(Rain.x);
    for (int i = 0; i < 16; i++) {
        if (i >= count) {
            break;
        }
        vec4 place = RainAreas[i * 2];
        vec4 shape = RainAreas[i * 2 + 1];
        // The line in the ellipse's frame, scaled so the ellipse is the unit circle.
        vec2 from = eye.xz - place.xy;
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
            far = min(far, (shape.z - eye.y) / ray.y);
        } else if (ray.y < -1.0e-4) {
            near = max(near, (shape.z - eye.y) / ray.y);
        } else if (eye.y > shape.z) {
            continue;
        }
        if (far <= near) {
            continue;
        }
        // How close the chord comes to the middle: 0 through it, 1 grazing the rim.
        float middle = 0.5 * (near + far);
        float closest = length(origin + heading * middle);
        float soft = 1.0 - smoothstep(0.55, 1.0, closest);
        vec3 at = eye + ray * middle;
        float sheets = lite_cloud_noise(CloudNoise, vec3(at.x + NoisePlace.x, 0.0, at.z + NoisePlace.z) / (CloudShape.z * 2.0)).r;
        float piece = shape.w * soft * mix(0.45, 1.25, sheets) * (far - near) * Rain.y;
        depth += piece;
        weighted += piece * middle;
    }
    return vec2(depth, depth > 0.0 ? weighted / depth : 0.0);
}

// The rain curtains: the most optical depth a line of sight takes through them, short of hiding
// half of what is behind (exp(-0.65) is 0.52), so by themselves they never write the clouds' depth
// and never hide water or anything else drawn after them; and how bright their grey is against the
// sky's light.
const float RAIN_DEEPEST = 0.65;
const float RAIN_SHADE = 0.55;

// Henyey-Greenstein's phase, against light scattered evenly (1).
float phase(float cosine, float g) {
    float g2 = g * g;
    return (1.0 - g2) / pow(max(1.0 + g2 - 2.0 * g * cosine, 1.0e-4), 1.5);
}

void main() {
    vec3 eye = lite_view_origin();
    vec3 ray = lite_view_direction(texCoord);
    ivec2 screen = textureSize(SceneDepth, 0);
    int scale = int(round(float(screen.x) * texCoord.x / gl_FragCoord.x));
    float depth = lite_cloud_farthest_depth(SceneDepth, ivec2(gl_FragCoord.xy), clamp(scale, 1, 4), screen);
    float sceneDistance = depth > 0.0 ? length(lite_position_from_depth(texCoord, depth) - eye) : 1.0e9;
    cloudOut = vec4(0.0, 0.0, 0.0, 0.998);

    // The part of the line inside the heights the shown maps hold cloud at.
    float lowest = min(min(max(HeldLow.x, BAND_HEIGHTS[0].x), max(HeldLow.z, BAND_HEIGHTS[1].x)),
        min(max(HeldHigh.x, BAND_HEIGHTS[2].x), max(HeldHigh.z, BAND_HEIGHTS[3].x)));
    float highest = max(max(min(HeldLow.y, BAND_HEIGHTS[0].y), min(HeldLow.w, BAND_HEIGHTS[1].y)),
        max(min(HeldHigh.y, BAND_HEIGHTS[2].y), min(HeldHigh.w, BAND_HEIGHTS[3].y)));
    // A line that never enters those heights marches no cloud, but may still cross the rain under
    // a distant storm (below), so nothing returns early here.
    float low = CloudShape.x + lowest;
    float high = CloudShape.x + highest;
    float start = 0.0;
    float end = 1.0e9;
    if (highest <= lowest) {
        end = 0.0;
    } else if (abs(ray.y) > 1.0e-5) {
        float toLow = (low - eye.y) / ray.y;
        float toHigh = (high - eye.y) / ray.y;
        start = max(min(toLow, toHigh), 0.0);
        end = max(toLow, toHigh);
    } else if (eye.y < low || eye.y > high) {
        end = 0.0;
    }
    end = min(end, sceneDistance);
    end = min(end, NearCentre.w / max(length(ray.xz), 1.0e-4));
    if (end <= start && Rain.x < 0.5) {
        return;
    }

    vec3 lightDirection = LiteSunDirection.y > -0.05 ? LiteSunDirection.xyz : LiteMoonDirection.xyz;
    float daylight = LiteSunColor.a;
    float moonUp = clamp(LiteMoonDirection.w * 4.0, 0.0, 1.0) * LiteAmbientColor.a;
    // The light from the sun or moon, and the sky's from above, before the cloud's own shade.
    vec3 sunlit = mix(vec3(1.0), LiteSunColor.rgb, 0.6) + LiteSunGlow.rgb * 0.8 * (1.0 - daylight * 0.6);
    vec3 direct = LiteSunDirection.y > -0.05 ? CloudColour.rgb * sunlit * 0.85 : vec3(0.07, 0.08, 0.11) * 2.2 * CloudColour.a * moonUp;
    vec3 skylight = CloudColour.rgb * mix(vec3(0.70, 0.74, 0.82), LiteHazeColor.rgb * 1.1, 0.35);
    float cosine = dot(ray, lightDirection);
    float scatter = mix(phase(cosine, 0.6), phase(cosine, -0.2), 0.4);
    bool flashes = LiteLightning[1].w > 0.0 || LiteLightning[2].w > 0.0;
    int lightSamples = int(clamp(MarchSteps.z, 1.0, 4.0));

    // A different start within the first step per pixel, and per frame, so the steps don't show as
    // bands and the resolve pass (volume_resolve.fsh) averages their pattern away.
    float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))) + NoisePlace.w * 0.61803399);
    float t = start + jitter * max(MarchSteps.w, start * MarchSteps.y);
    float through = 1.0;
    vec3 light = vec3(0.0);
    float front = 0.0;
    float weighted = 0.0;
    float weights = 0.0;
    int steps = int(clamp(MarchSteps.x, 8.0, float(MOST_STEPS)));
    // Whether the last step strode over empty sky: on meeting cloud it steps back and comes in
    // again at the ordinary pace, so every pixel enters a cloud at about the same depth.
    bool striding = false;
    float lastStride = 0.0;
    for (int i = 0; i < MOST_STEPS; i++) {
        if (i >= steps || t >= end || through < 0.01) {
            break;
        }
        float stepLength = clamp(t * MarchSteps.y, MarchSteps.w, LONGEST_STEP);
        vec3 position = eye + ray * t;
        float height = position.y - CloudShape.x;
        if (!bandHolds(0, height) && !bandHolds(1, height) && !bandHolds(2, height) && !bandHolds(3, height)) {
            // A gap between the heights the maps hold cloud at: straight on to the next one.
            float ahead = toNextHeld(height, ray.y);
            if (ahead < 0.0) {
                break;
            }
            // Landing at this pixel's own offset within a step, as the march began, so the steps
            // beyond the gap stay staggered between pixels and frames rather than showing as bands.
            t += ahead + (0.5 + jitter) * stepLength;
            striding = false;
            continue;
        }
        if (cellsEmpty(position.xz, height)) {
            // At least as far as the cells guarantee no cloud, sideways and up or down (their
            // heights' room), so near the camera, where steps are short, empty sky passes quickly.
            float clearance = length(position.xz - NearCentre.xy) < FarPlace.w + CELLS_HANDOVER_SLACK ? Cells.z : Cells.w;
            clearance = min(clearance, min(HELD_BELOW, HELD_ABOVE) / max(abs(ray.y), 1.0e-3));
            lastStride = max(stepLength * EMPTY_STRIDE, clearance);
            striding = true;
            t += lastStride;
            continue;
        }
        float fade = 1.0 - smoothstep(NearCentre.z, NearCentre.w, length(position.xz));
        float detail = 1.0 - smoothstep(CloudShape.w * 0.6, CloudShape.w, t);
        float worn = 1.0 - 0.75 * smoothstep(CloudShape.w, CloudShape.w * 4.0, t);
        vec2 lightWarp = vec2(0.0);
        vec4 cloud = fade > 0.0 ? cloudAt(position, detail, worn, lightWarp) : vec4(0.0);
        float density = cloud.x * fade;
        if (density <= 0.0) {
            lastStride = stepLength * EMPTY_STRIDE;
            striding = true;
            t += lastStride;
            continue;
        }
        if (striding) {
            striding = false;
            t = max(t - lastStride + stepLength, start);
            continue;
        }
        float storm = cloud.y;
        float within = cloud.z;
        // How much cloud lies between the point and the light.
        float toLight = 0.0;
        for (int j = 0; j < 4; j++) {
            if (j >= lightSamples) {
                break;
            }
            float from = float(j) / float(lightSamples);
            float to = float(j + 1) / float(lightSamples);
            float at = LIGHT_REACH * 0.5 * (from * from + to * to);
            toLight += envelopeAt(position + lightDirection * at, lightWarp) * LIGHT_REACH * (to * to - from * from);
        }
        toLight *= CloudShape.y * LIGHT_EXTINCTION;
        float lit = exp(-toLight) * scatter + 0.5 * exp(-toLight * 0.2) + 0.25 * exp(-toLight * 0.05);
        // A storm is dark low down; its towering top is lit as any cloud's.
        float stormShade = 1.0 - storm * mix(0.62, 0.08, within);
        // The creases between heads lie in their own shade, so the billows read as heads.
        float crease = cloud.w;
        vec3 shine = (direct * (DIRECT_SHARE * lit + DEEP_LIGHT) * crease
            + skylight * SKY_SHARE * mix(0.7, 1.0, within) * mix(1.0, crease, 0.5)) * stormShade;
        if (flashes) {
            shine += lite_flash_cloud(position) * 2.2 * (1.0 - 0.45 * within);
        }
        float extinction = density * CloudShape.y;
        float stepThrough = exp(-extinction * stepLength);
        float taken = through * (1.0 - stepThrough);
        light += shine * taken;
        weighted += taken * t;
        weights += taken;
        if (front == 0.0 && through * stepThrough < 0.5) {
            // Where along this step what shows through falls to half, not where the step began: each
            // frame's steps begin somewhere else, so the step's start jumped by up to a step from
            // frame to frame, and with it the depth the clouds write, which particles, glass and the
            // sky events sort against (a camera in a cloud saw everything round it flicker).
            float halfway = log(2.0 * through) / max(extinction, 1.0e-6);
            front = max(t + clamp(halfway, 0.0, stepLength), 1.0);
        }
        through *= stepThrough;
        t += stepLength;
    }
    // The rain under distant storms, below their bases: in front of the clouds from under them, and
    // behind them from over them.
    vec2 rain = Rain.x > 0.5 ? rainCurtains(eye, ray, min(sceneDistance, NearCentre.w)) : vec2(0.0);
    // Curtains are seen from the side: looking steeply down on them they would only darken the
    // land under the storm, which its shadow already does.
    rain.x *= 1.0 - smoothstep(0.25, 0.6, -ray.y);
    if (rain.x > 0.0) {
        float rainThrough = exp(-min(rain.x, RAIN_DEEPEST));
        vec3 rainLight = (skylight * 0.55 + direct * 0.08) * RAIN_SHADE * (1.0 - rainThrough);
        if (lite_feature(LITE_FEATURE_LITE_FOG) && lite_feature(LITE_FEATURE_HAZE)) {
            // Lost in the haze with distance as the land is, but only half as fast: a curtain is darker than the air round it.
            float haze = clamp(1.0 - exp(-0.5 * lite_haze_depth(ray * rain.y, rain.y)), 0.0, 0.8);
            rainLight = mix(rainLight, lite_horizon_color(ray) * (1.0 - rainThrough), haze);
        }
        if (eye.y < CloudShape.x) {
            light = rainLight + light * rainThrough;
        } else {
            light += rainLight * through;
        }
        weighted += rain.y * (1.0 - rainThrough);
        weights += 1.0 - rainThrough;
        through *= rainThrough;
    }
    if (weights <= 1.0e-5) {
        return;
    }
    // The air between: the cloud sinks into the haze along the same line of sight as the land
    // below it, and into a storm's fog.
    float seen = weighted / weights;
    vec3 middle = ray * seen;
    if (lite_feature(LITE_FEATURE_LITE_FOG)) {
        float haze = lite_feature(LITE_FEATURE_HAZE) ? 1.0 - exp(-lite_haze_depth(middle, seen)) : 0.0;
        float storm = lite_feature(LITE_FEATURE_STORM_FOG) ? 1.0 - exp(-lite_storm_depth(seen)) : 0.0;
        float covered = clamp(max(haze, storm), 0.0, 0.9);
        vec3 air = mix(lite_horizon_color(ray), LiteStormFog.rgb, storm / max(haze + storm, 1.0e-4));
        light = mix(light, air * (1.0 - through), covered);
    }
    // A cloud that never hides half of what is behind still gives its distance (where most of its
    // light comes from), so the resolve reprojects it from where it is rather than from far away;
    // whether it hides half is told by the share alone.
    cloudOut = vec4(light, floor(front > 0.0 ? front : max(seen, 1.0)) + min(through, 0.998));
}
