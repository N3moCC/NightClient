const float STREAK_OFF[6] = float[6](1.4476921, 3.4476921, 5.4476921, 7.4476921, 9.4476921, 11.4476921);
const float STREAK_W[6] = float[6](1.4676311, 0.9643023, 0.6335918, 0.4162995, 0.2735282, 0.1797209);
const float STREAK_INV_TOTAL = 0.1127377;

void main() {
    vec2 uv = texCoord;
    float stepTexel = Step / OutSize.x;
    vec4 c0 = texture(Sampler0, uv);
    vec3 sum = c0.rgb;
    float luma0 = dot(c0.rgb, vec3(0.2126, 0.7152, 0.0722));
    float depthSum = c0.a * luma0;
    float depthWeight = luma0;
    for (int k = 0; k < 6; ++k) {
        float w = STREAK_W[k];
        float dx = STREAK_OFF[k] * stepTexel;
        vec4 sp = texture(Sampler0, uv + vec2(dx, 0.0));
        vec4 sn = texture(Sampler0, uv - vec2(dx, 0.0));
        float lp = dot(sp.rgb, vec3(0.2126, 0.7152, 0.0722)) * w;
        float ln = dot(sn.rgb, vec3(0.2126, 0.7152, 0.0722)) * w;
        depthSum += sp.a * lp + sn.a * ln;
        depthWeight += lp + ln;
        sum += (sp.rgb + sn.rgb) * w;
    }
    vec4 extra = texture(Sampler1, uv);
    float streakDepth = depthSum / max(depthWeight, 0.000001);
    vec3 streak = sum * (STREAK_INV_TOTAL * Gain) * Tint;
    float streakLuma = dot(streak, vec3(0.2126, 0.7152, 0.0722));
    float extraLuma = dot(extra.rgb, vec3(0.2126, 0.7152, 0.0722)) * Mix;
    float depth = (streakLuma * streakDepth + extraLuma * extra.a) / max(streakLuma + extraLuma, 0.000001);
    OutColor = vec4(streak + extra.rgb * Mix, depth);
}
