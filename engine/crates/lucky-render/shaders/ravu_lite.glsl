const float RAVU_PI = 3.14159265358979;
const float RAVU_EPSILON = 1.192092896e-7;

float ravu_strength(float lambda) {
    if (lambda >= 0.05) {
        return 3.0;
    }
    if (lambda >= 0.016) {
        return 2.0;
    }
    return lambda >= 0.004 ? 1.0 : 0.0;
}

float ravu_coherence(float mu) {
    if (mu >= 0.5) {
        return 2.0;
    }
    return mu >= 0.25 ? 1.0 : 0.0;
}

int ravu_row(vec3 tensor) {
    float trace = tensor.x + tensor.z;
    float delta = sqrt(max(trace * trace / 4.0 - (tensor.x * tensor.z - tensor.y * tensor.y), 0.0));
    float strongest = trace / 2.0 + delta;
    float lambda = sqrt(strongest);
    float weakest = sqrt(max(trace / 2.0 - delta, 0.0));
    float theta = abs(tensor.y) < RAVU_EPSILON ? 0.0 : mod(atan(strongest - tensor.x, tensor.y) + RAVU_PI, RAVU_PI);
    float mu = lambda + weakest < RAVU_EPSILON ? 0.0 : (lambda - weakest) / (lambda + weakest);
    float angle = min(floor(theta * 24.0 / RAVU_PI), 23.0);
    return int((angle * 4.0 + ravu_strength(lambda)) * 3.0 + ravu_coherence(mu));
}

vec4 upscale(ivec2 at) {
    ivec2 last = textureSize(u_source, 0) - 1;
    float luma[25];
    for (int x = 0; x < 5; x++) {
        for (int y = 0; y < 5; y++) {
            luma[x * 5 + y] = texelFetch(u_source, clamp(at + ivec2(x - 2, y - 2), ivec2(0), last), 0).r;
        }
    }
    vec3 tensor = vec3(0.0);
    for (int x = 1; x < 4; x++) {
        for (int y = 1; y < 4; y++) {
            int center = x * 5 + y;
            float gx = (luma[center + 5] - luma[center - 5]) / 2.0;
            float gy = (luma[center + 1] - luma[center - 1]) / 2.0;
            int away = abs(x - 2) + abs(y - 2);
            float weight = away == 0 ? 0.13080118386382833 : (away == 1 ? 0.11543163961422666 : 0.1018680644198163);
            tensor += vec3(gx * gx, gx * gy, gy * gy) * weight;
        }
    }
    int row = ravu_row(tensor);
    vec4 result = luma[12] * texelFetch(u_aux, ivec2(12, row), 0);
    for (int i = 0; i < 12; i++) {
        vec4 weights = texelFetch(u_aux, ivec2(i, row), 0);
        result += luma[i] * weights + luma[24 - i] * weights.wzyx;
    }
    return clamp(result, 0.0, 1.0).xzyw;
}
