vec4 autumnGroundFragment(float vignette) {
    vec2 p = precipUv;
    float seed = precipLook.x;
    float type = precipLook.y;
    float species = type < 0.5 ? 0.25 : (type < 1.5 ? 0.60 : 0.86);
    p.x += precipAutumn.z * 0.22 * (p.y * p.y - 0.3);

    vec2 dx = dFdx(p), dy = dFdy(p);
    vec2 diagonal = dx * dx + dy * dy;
    float xy = dx.x * dx.y + dy.x * dy.y;
    float gap = length(vec2(diagonal.x - diagonal.y, 2.0 * xy));
    float major = 0.5 * (diagonal.x + diagonal.y + gap);
    float minor = 0.5 * max(diagonal.x + diagonal.y - gap, 0.0);
    float width = sqrt(major);
    float thin = sqrt(minor);
    float split = smoothstep(1.30, 2.40, width / max(thin, 0.0001));
    vec2 axis = diagonal.x >= diagonal.y ? vec2(major - diagonal.y, xy) : vec2(xy, major - diagonal.x);
    vec2 tap = axis * (0.24 * width * split / max(length(axis), 0.000001));
    float px = max(thin, width * (1.0 - 0.5 * split));
    float bladeA = botanicalLeafBlade(p - tap, species);
    float bladeB = botanicalLeafBlade(p + tap, species);
    float stemA = botanicalLeafStem(p - tap);
    float stemB = botanicalLeafStem(p + tap);
    float coverage = 0.5 * (botanicalGroundCoverage(bladeA, stemA, px) + botanicalGroundCoverage(bladeB, stemB, px));
    float alpha = coverage * precipLook.z;
    if (alpha < 0.004) discard;
    float distance = min(0.5 * (bladeA + bladeB), 0.5 * (stemA + stemB) - 0.026);
    vec3 pigment = autumnLeafPalette(seed) * (0.87 + 0.22 * fract(seed * 7.7));
    vec3 leaf = pigment * precipAutumn.x * botanicalLeafShade(p, species, distance, seed, width);
    float fog = 1.0 - exp(-precipAutumn.y * FallDetail[6].w);
    return vec4(mix(leaf, FallDetail[6].rgb, fog) * vignette, alpha);
}

void autumnFragment() {
    vec2 uv = clamp((precipClip.xy / max(abs(precipClip.w), 0.0001)) * 0.5 + 0.5, vec2(0.001), vec2(0.999));
    vec2 frameUv = (uv - 0.5) * 2.0;
    float edge2 = dot(frameUv, frameUv) * 0.5;
    float vignette = 1.0 - Vignette * 0.48 * edge2 * edge2;
    if (precipLook.y < 2.5 && precipLook.w > 0.5) {
        OutColor = autumnGroundFragment(vignette);
        return;
    }
    bool thread = precipLook.y > 2.5;
    float daylight = FallDetail[1].w;
    float air = thread ? dot(texture(Scene, uv).rgb, vec3(0.2126, 0.7152, 0.0722))
        : mix(0.12, 0.35, daylight) * mix(0.65, 1.0, precipAutumn.w);
    vec3 sun = FallDetail[2].rgb;
    float day = (thread ? smoothstep(0.04, 0.35, air) : daylight) * precipAutumn.w;
    float px = max(fwidth(precipUv.x), fwidth(precipUv.y));
    if (thread) {
        float s = precipUv.x;
        float glintAt = precipAutumn.x + precipAutumn.y * s;
        float glint = exp(-12.0 * glintAt * glintAt) * (0.2 + 0.8 * precipLook.w);
        vec3 iris = 0.8 + 0.2 * cos(6.2831853 * (s * 0.4 + precipLook.x + vec3(0.0, 0.33, 0.67)));
        float alpha = (1.0 - smoothstep(0.2, 1.0, abs(precipUv.y))) * (1.0 - smoothstep(0.75, 1.0, abs(s)))
            * precipLook.z * (0.1 + 0.2 * precipLook.w + 0.8 * glint * day) * min(1.0, 0.6 + precipAutumn.z);
        if (alpha < 0.004) discard;
        OutColor = vec4(mix(vec3(0.85, 0.85, 0.82) * (0.4 + 0.6 * air), sun * iris * 1.3, glint * day) * vignette, alpha);
        return;
    }
    float type = precipLook.y;
    float species = type < 0.5 ? 0.25 : (type < 1.5 ? 0.60 : 0.86);
    float seed = precipLook.x;
    float curl = precipAutumn.z;
    vec2 p = precipUv;
    p.x += curl * 0.22 * (p.y * p.y - 0.3);
    float simple = spriteEllipse(p, vec2(0.48, 0.82));
    float detail = FallDetail[3].w > 0.5 ? 1.0 - smoothstep(0.22, 0.52, px) : 0.0;
    float shape = detail > 0.0 ? mix(simple, botanicalLeaf(p, species), detail) : simple;
    float alpha = spriteMask(shape, px) * precipLook.z * 0.96;
    if (alpha < 0.004) discard;

    float tone = type < 0.5 ? seed * 0.59 : (type < 1.5 ? 0.56 + seed * 0.44 : 0.42 + seed * 0.43);
    vec3 albedo = autumnLeafPalette(tone);
    if (detail > 0.0) albedo *= mix(1.0, botanicalLeafShade(p, species, shape, seed, px), detail);
    albedo *= 1.0 + 0.16 * curl * p.x;
    float ambient = 0.26 + 0.58 * smoothstep(0.0, 0.60, air);
    vec3 color = albedo * (ambient + sun * (0.78 * precipAutumn.x * day));
    float through = precipAutumn.y * day * FallDetail[2].w;
    color += albedo * albedo * sun * (1.9 * through);
    OutColor = vec4(color * vignette, alpha);
}

float vignetteAt(vec2 uv) {
    vec2 frameUv = (uv - 0.5) * 2.0;
    float edge2 = dot(frameUv, frameUv) * 0.5;
    return 1.0 - Vignette * 0.48 * edge2 * edge2;
}

void main() {
    vec2 uv = clamp((precipClip.xy / max(abs(precipClip.w), 0.0001)) * 0.5 + 0.5, vec2(0.001), vec2(0.999));
    if (Kind == 4) {
        autumnFragment();
        return;
    }
    float pixel = max(fwidth(precipUv.x), fwidth(precipUv.y));
    vec3 tint = Tint / vec3(1.0, 0.62, 0.80);
    vec4 look = precipLook.y > 0.5 ? cherryBlossom(precipUv, precipLook.x, pixel, tint)
        : cherryPetal(precipUv, precipLook.x, pixel, tint);
    look.rgb *= 0.84 + 0.16 * precipLook.w;
    float alpha = look.a * precipLook.z;
    if (alpha < 0.004) discard;
    vec3 behind = texture(Scene, uv).rgb;
    float lit = 0.4 + 0.6 * dot(behind, vec3(0.2126, 0.7152, 0.0722));
    lit = 0.56 + 0.44 * (lit - 0.4) / 0.6;
    OutColor = vec4(look.rgb * lit * vignetteAt(uv), alpha);
}
