#version 450
#extension GL_GOOGLE_include_directive : require

layout(location = 0) out vec4 o_color;
layout(set = 0, binding = 0) uniform sampler2D u_source;
layout(set = 0, binding = 1) uniform sampler2D u_aux;

#include "ravu_lite.glsl"

void main() {
    o_color = upscale(ivec2(gl_FragCoord.xy));
}
