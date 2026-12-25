#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D YSampler;
uniform sampler2D USampler;
uniform sampler2D VSampler;

layout(std140) uniform VideoInfo {
    // Every row turns (Y, U, V, 1) into one color channel
    vec4 RedRow;
    vec4 GreenRow;
    vec4 BlueRow;
    // xy = scale, zw = offset, from pixels of the picture to texture coordinates of the chroma planes
    vec4 ChromaTransform;
};

layout(location = 0) out vec4 fragColor;

// Converts the YUV 4:2:0 planes of a video picture to RGB. The output has the size of the Y plane, and row 0 is the top of the picture in all textures.
void main() {
    vec2 chromaCoord = gl_FragCoord.xy * ChromaTransform.xy + ChromaTransform.zw;
    vec4 yuv = vec4(texelFetch(YSampler, ivec2(gl_FragCoord.xy), 0).r, textureLod(USampler, chromaCoord, 0.0).r, textureLod(VSampler, chromaCoord, 0.0).r, 1.0);
    fragColor = vec4(dot(RedRow, yuv), dot(GreenRow, yuv), dot(BlueRow, yuv), 1.0);
}
