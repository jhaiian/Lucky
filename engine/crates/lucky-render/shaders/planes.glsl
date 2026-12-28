const vec2 BYTE_WEIGHTS = vec2(255.0, 65280.0) / 65535.0;

vec2 join_bytes(vec4 bytes) {
    return vec2(dot(bytes.rg, BYTE_WEIGHTS), dot(bytes.ba, BYTE_WEIGHTS));
}

vec2 read_split_plane(sampler2D plane, vec2 uv) {
    ivec2 size = textureSize(plane, 0);
    ivec2 last = size - ivec2(1);
    vec2 pos = uv * vec2(size) - 0.5;
    vec2 nearest = floor(pos + 0.5);
    if (all(lessThan(abs(pos - nearest), vec2(1.0 / 256.0)))) {
        return join_bytes(texelFetch(plane, clamp(ivec2(nearest), ivec2(0), last), 0));
    }
    vec2 base = floor(pos);
    vec2 f = pos - base;
    ivec2 a = clamp(ivec2(base), ivec2(0), last);
    ivec2 b = clamp(ivec2(base) + ivec2(1), ivec2(0), last);
    vec4 top = mix(texelFetch(plane, a, 0), texelFetch(plane, ivec2(b.x, a.y), 0), f.x);
    vec4 bottom = mix(texelFetch(plane, ivec2(a.x, b.y), 0), texelFetch(plane, b, 0), f.x);
    return join_bytes(mix(top, bottom, f.y));
}

vec2 read_plane(sampler2D plane, vec2 uv) {
    return split_samples() ? read_split_plane(plane, uv) : texture(plane, uv).rg;
}
