#version 330
#extension GL_ARB_separate_shader_objects : require

// The Layered clouds' fragments, lit per face in layered.vsh. The last of the reach and the boxes
// fading in or out over a build's change are dithered rather than blended, the same pattern in the
// depth pass and the colour pass, so both keep exactly the same pixels. What shows is blended over
// the picture with the level's opacity, as vanilla's clouds are.

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec3 vertexShown;

layout(location = 0) out vec4 fragColor;

const float BAYER[16] = float[](
    0.0 / 16.0, 8.0 / 16.0, 2.0 / 16.0, 10.0 / 16.0,
    12.0 / 16.0, 4.0 / 16.0, 14.0 / 16.0, 6.0 / 16.0,
    3.0 / 16.0, 11.0 / 16.0, 1.0 / 16.0, 9.0 / 16.0,
    15.0 / 16.0, 7.0 / 16.0, 13.0 / 16.0, 5.0 / 16.0
);

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy) & 3;
    float pattern = BAYER[pixel.y * 4 + pixel.x] + 0.5 / 16.0;
    if (vertexShown.x < 1.0 && vertexShown.x <= pattern) {
        discard;
    }
    // An appearing box and a going one beside it show on complementary pixels.
    if (pattern >= vertexShown.y || pattern < vertexShown.z) {
        discard;
    }
    fragColor = vertexColor;
}
