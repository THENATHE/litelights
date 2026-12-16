#ifndef LITELIGHTS_PARTICLE_HAZE_GLSL
#define LITELIGHTS_PARTICLE_HAZE_GLSL

// The Mist field's noise (post/mist_field.fsh): the drifting world-space noise that breaks the mist
// up into wisps, clumps and gaps. Until 1.3.7 the 3D puffs and the classic haze billboards used it
// too. DECISIONS fog097 has the reasoning.

#include <litelights:frame.glsl>

// Noise positions are world positions wrapped every 2048 blocks, as the fog's wisps are, so they keep
// their precision far from the origin. Every noise scale below divides 2048, and the lattice wraps
// with it, so crossing a wrap line changes nothing.
const int LITE_HAZE_WRAP_MASK = 2047;

// World position (wrapped) of a camera-relative point, moved back along the haze's drift
// (LiteFeatureValuesB.xyz, the wind's travel integrated over game ticks and wrapped the same way), so
// the pattern rides the wind instead of sticking to the screen.
vec3 lite_haze_world(vec3 cameraRelative) {
    return vec3(LiteCameraBlock.xyz & LITE_HAZE_WRAP_MASK) + lite_block_local(cameraRelative) - LiteFeatureValuesB.xyz;
}

// A hash of a lattice cell, 0..1. Cells wrap at cellMask + 1 (a power of two), so the pattern repeats
// exactly with the world positions. The wrapped cell goes through Dave Hoskins' float hash (the
// hash13 form of lite_hash33, under its notice in noise.glsl): float multiplies run at full rate
// where 32-bit integer ones don't, and the integer version made the haze shaders cost about three
// times as much (fog097-bench).
float lite_haze_hash(ivec3 cell, int cellMask) {
    vec3 p = fract(vec3(cell & ivec3(cellMask)) * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yzx + 33.33);
    return fract((p.x + p.y) * p.z);
}

// Smooth 3D value noise, 0..1, on cells of `scale` blocks (a power of two from 1 to 64).
float lite_haze_noise(vec3 world, float scale) {
    vec3 p = world / scale;
    vec3 cellFloor = floor(p);
    vec3 f = p - cellFloor;
    vec3 blend = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    ivec3 cell = ivec3(cellFloor);
    int cellMask = int(2048.0 / scale) - 1;
    float n000 = lite_haze_hash(cell, cellMask);
    float n100 = lite_haze_hash(cell + ivec3(1, 0, 0), cellMask);
    float n010 = lite_haze_hash(cell + ivec3(0, 1, 0), cellMask);
    float n110 = lite_haze_hash(cell + ivec3(1, 1, 0), cellMask);
    float n001 = lite_haze_hash(cell + ivec3(0, 0, 1), cellMask);
    float n101 = lite_haze_hash(cell + ivec3(1, 0, 1), cellMask);
    float n011 = lite_haze_hash(cell + ivec3(0, 1, 1), cellMask);
    float n111 = lite_haze_hash(cell + ivec3(1, 1, 1), cellMask);
    float bottom = mix(mix(n000, n100, blend.x), mix(n010, n110, blend.x), blend.y);
    float top = mix(mix(n001, n101, blend.x), mix(n011, n111, blend.x), blend.y);
    return mix(bottom, top, blend.z);
}

// Clumps and gaps: a slow 32-block noise that makes some stretches of air thick and others nearly
// clear, so the haze isn't one even sheet. 0.45 to 1.55, averaging about 1.
float lite_haze_clumps(vec3 world) {
    return mix(0.45, 1.55, smoothstep(0.15, 0.85, lite_haze_noise(world, 32.0)));
}

// The wind's heading as a horizontal unit vector (x its cosine, z its sine, as Wind.heading).
vec3 lite_haze_wind_axis() {
    return vec3(cos(LiteFeatureValuesD.y), 0.0, sin(LiteFeatureValuesD.y));
}

#endif
