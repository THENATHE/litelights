#version 330
#extension GL_ARB_separate_shader_objects : require

// Vanilla chunk terrain, with LiteLights shading. Same inputs, outputs and defines as
// minecraft:core/terrain; the lightmap is sampled per fragment instead, so shadows can lower the
// sky light where they fall.

#include <minecraft:fog.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:terrainglobals.glsl>
#ifndef MULTIDRAW_TERRAIN
    #include <minecraft:chunksection.glsl>
#endif
#include <litelights:terrain_parts.glsl>
#ifdef LITE_TERRAIN_LITELIGHTS
#include <litelights:frame.glsl>
#include <litelights:material.glsl>
#include <litelights:hooks.glsl>
#endif

#ifdef MULTIDRAW_TERRAIN
layout(location = 0) in ivec3 ChunkPosition;
layout(location = 1) in float ChunkVisibility;
layout(location = 2) in ivec2 BufferStartOffsets;
#endif

uniform usamplerBuffer TerrainVertexBuffer;

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
layout(location = 2) out vec4 vertexColor;
layout(location = 3) out vec2 texCoord0;
layout(location = 4) out float chunkVisibility;
layout(location = 5) out vec3 cameraRelativePosition;
layout(location = 6) out vec2 lightCoord;
#ifdef LITE_TERRAIN_FOG
layout(location = 7) out float mistWisps;
#endif

// Since 26.4 vanilla's chunk meshes have no vertex attributes: the shader reads each corner from a
// texel buffer (four 32-bit words a texel). A section's faces come first (BufferStartOffsets.x),
// each with its place in the section, tint, the four corners' shade and light, and the index of
// the model quad it was made from. The model quads follow (BufferStartOffsets.y), each corner with
// its offset in the block and its atlas coordinate; faces made from the same model quad share it.
struct TerrainVertex {
    vec3 position;
    vec4 color;
    vec2 atlasUv;
    // Block and sky light, 0 to 240 each, as the UV2 attribute gave them before 26.4.
    vec2 lightCoord;
    int modelQuad;
    int corner;
};

int lite_model_corner_texel(int modelQuad, int corner) {
    return BufferStartOffsets.y + modelQuad * PER_BAKED_FACE_INCREMENT + corner * PER_BAKED_FACE_VERTEX_INCREMENT;
}

// A model quad's corner: its offset in the block (xyz) and its atlas u (w); v is the first word of
// the next texel.
vec4 lite_model_corner(int texel) {
    return uintBitsToFloat(texelFetch(TerrainVertexBuffer, texel));
}

vec2 lite_model_corner_uv(int modelQuad, int corner) {
    int texel = lite_model_corner_texel(modelQuad, corner);
    return vec2(lite_model_corner(texel).w, uintBitsToFloat(texelFetch(TerrainVertexBuffer, texel + 1).x));
}

TerrainVertex lite_read_vertex(int vertexIndex) {
    int face = vertexIndex >> 2;
    int corner = vertexIndex & 3;
    int faceTexel = BufferStartOffsets.x + face * PER_FACE_INCREMENT;
    uvec4 faceWords = texelFetch(TerrainVertexBuffer, faceTexel);
    uvec4 moreFaceWords = texelFetch(TerrainVertexBuffer, faceTexel + 1);

    // The face's place in the section: a byte an axis, in fifteenths of a block, from 7/15 below.
    vec3 facePosition = (vec3(uvec3(faceWords.x, faceWords.x >> 8, faceWords.x >> 16) & 0xFFu) - 7.0) / 15.0;
    // The tint's red, green and blue are the word's upper three bytes; the shade (vanilla's face
    // shading and ambient occlusion) is a byte for each corner. Vanilla keeps no alpha here.
    vec3 tint = vec3(uvec3(faceWords.y >> 8, faceWords.y >> 16, faceWords.y >> 24) & 0xFFu) / 255.0;
    float shade = float((faceWords.z >> (8u * uint(corner))) & 0xFFu) / 255.0;
    // Two bytes of light a corner, corners 0 and 1 in one word and 2 and 3 in the next.
    uint lightPair = corner < 2 ? faceWords.w : moreFaceWords.x;
    uint light = (lightPair >> (16u * uint(corner & 1))) & 0xFFFFu;

    TerrainVertex vertex;
    vertex.modelQuad = int(moreFaceWords.y);
    vertex.corner = corner;
    int cornerTexel = lite_model_corner_texel(vertex.modelQuad, corner);
    vec4 modelCorner = lite_model_corner(cornerTexel);
    vertex.position = facePosition + modelCorner.xyz;
    vertex.color = vec4(tint * shade, 1.0);
    vertex.atlasUv = vec2(modelCorner.w, uintBitsToFloat(texelFetch(TerrainVertexBuffer, cornerTexel + 1).x));
    vertex.lightCoord = vec2(light & 0xFFu, light >> 8);
    return vertex;
}

void main() {
    TerrainVertex vertex = lite_read_vertex(gl_VertexIndex);
    vec3 pos = vertex.position + (ChunkPosition - CameraBlockPos) + CameraOffset;
#ifdef LITE_TERRAIN_SWAY
    if (lite_world_pass()) {
        vec3 unmoved = pos;
        // The vertex's corner of its sprite, from its own atlas coordinate and the opposite corner's.
        vec2 oppositeUv = lite_model_corner_uv(vertex.modelQuad, vertex.corner ^ 2);
        pos += lite_vegetation_offset(unmoved, vertex.atlasUv, lite_vegetation_corner(vertex.atlasUv, oppositeUv));
        pos += lite_hanging_offset(unmoved);
    }
#endif
    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);

    sphericalVertexDistance = fog_spherical_distance(pos);
    cylindricalVertexDistance = fog_cylindrical_distance(pos);
    vertexColor = vertex.color;
    texCoord0 = vertex.atlasUv;
    cameraRelativePosition = pos;
    lightCoord = vertex.lightCoord;
#ifdef LITE_TERRAIN_FOG
    mistWisps = lite_vertex_wisps(pos);
#endif

    const float chunkFullyVisibleRange = 16.0;
    float dist = length(pos);
    chunkVisibility = mix(1.0, ChunkVisibility, clamp((dist - chunkFullyVisibleRange) / chunkFullyVisibleRange, 0.0, 1.0));
}
