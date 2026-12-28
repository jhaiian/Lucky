#version 450
#extension GL_GOOGLE_include_directive : require

precision mediump float;

layout(location = 0) out vec4 o_color;
layout(set = 0, binding = 0) uniform mediump sampler2D u_source;
layout(set = 0, binding = 1) uniform mediump sampler2D u_aux;

layout(push_constant) uniform Params {
    float gain;
} params;

#define u_gain params.gain
#include "anime4k.glsl"

void main() {
    o_color = upscale(ivec2(gl_FragCoord.xy));
}
