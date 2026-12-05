void main() {
    vec2 uv = texCoord;
    vec2 texel = 1.0 / max(OutSize, vec2(1.0));
    float maxR = 0.72 + MaxRadius + 0.55;
    const int TAPS = 24;
    const float GOLDEN_ANGLE = 2.39996323;
    float sampleArea = (3.14159265 * maxR * maxR) / float(TAPS + 1);
    vec3 sum = vec3(0.0);
    float depthSum = 0.0;
    float depthWeight = 0.0;

    vec4 s0 = texture(Sampler0, uv);
    if (s0.a > 0.0001) {
        float coc0 = clamp(2.0 - 1.0 / max(s0.a, 0.0001), 0.0, 1.0);
        float radius0 = 0.72 + coc0 * MaxRadius;
        float area0 = 2.95 * (radius0 + 0.25) * (radius0 + 0.25);
        vec3 c0 = s0.rgb * (0.85 * sampleArea / area0);
        float w0 = dot(c0, vec3(0.2126, 0.7152, 0.0722));
        sum += c0;
        depthSum += s0.a * w0;
        depthWeight += w0;
    }

    float baseAngle = (mod(floor(gl_FragCoord.x), 2.0) + 2.0 * mod(floor(gl_FragCoord.y), 2.0)) * 1.5707963;
    for (int i = 0; i < TAPS; ++i) {
        float fi = (float(i) + 0.5) / float(TAPS);
        float radial = sqrt(fi) * maxR;
        float theta = baseAngle + float(i) * GOLDEN_ANGLE;
        vec2 offset = vec2(cos(theta), sin(theta)) * radial;
        vec4 s = texture(Sampler0, uv + offset * texel);
        if (s.a <= 0.0001) continue;
        float hexDist = max(abs(offset.x) * 0.8660254 + abs(offset.y) * 0.5, abs(offset.y));
        float coc = clamp(2.0 - 1.0 / max(s.a, 0.0001), 0.0, 1.0);
        float radius = 0.72 + coc * MaxRadius;
        float r = mix(radial, hexDist * 1.04, smoothstep(1.2, 3.0, radius));
        float inside = 1.0 - smoothstep(radius - 0.65, radius + 0.55, r);
        if (inside <= 0.0) continue;
        float rim = 0.85 + 0.72 * smoothstep(radius * 0.52, radius * 0.96, r);
        float area = 2.95 * (radius + 0.25) * (radius + 0.25);
        vec3 contribution = s.rgb * (inside * rim * sampleArea / area);
        float weight = dot(contribution, vec3(0.2126, 0.7152, 0.0722));
        sum += contribution;
        depthSum += s.a * weight;
        depthWeight += weight;
    }
    OutColor = vec4(sum * Gain, depthSum / max(depthWeight, 0.000001));
}
