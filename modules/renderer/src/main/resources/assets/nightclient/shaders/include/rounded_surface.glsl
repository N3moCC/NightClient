float nightRoundedCoverage(vec2 encoded) {
    float header = floor((encoded.x + 8.0) / 16.0);
    vec2 local = vec2(encoded.x - header * 16.0, encoded.y);
    float distance = length(local) - 1.0;
    float aa = max(fwidth(distance) * 0.5, 0.00001);
    float coverage = 1.0 - smoothstep(-aa, aa, distance);
    if (header > 0.0) {
        float stroke = (header - 1.0) / 2048.0;
        coverage *= smoothstep(-stroke - aa, -stroke + aa, distance);
    }
    return coverage;
}

float nightHeartCircle(vec2 p, vec2 center, float radius) {
    float distance = length((p - center) / radius) - 1.0;
    float aa = max(fwidth(distance) * 0.5, 0.00001);
    return 1.0 - smoothstep(-aa, aa, distance);
}

float nightHeartEdge(vec2 p, vec2 a, vec2 b) {
    vec2 edge = b - a;
    vec2 relative = p - a;
    return edge.x * relative.y - edge.y * relative.x;
}

float nightHeartTriangle(vec2 p, vec2 a, vec2 b, vec2 c) {
    return step(0.0, nightHeartEdge(p, a, b)) * step(0.0, nightHeartEdge(p, b, c))
        * step(0.0, nightHeartEdge(p, c, a));
}

float nightHeartSilhouette(vec2 p, float opacity) {
    float left = nightHeartCircle(p, vec2(0.27, 0.29), 0.26);
    float right = nightHeartCircle(p, vec2(0.73, 0.29), 0.26);
    float top = nightHeartTriangle(p, vec2(0.27, 0.27), vec2(0.73, 0.27), vec2(0.50, 0.66));
    float bottom = nightHeartTriangle(p, vec2(0.025, 0.34), vec2(0.975, 0.34), vec2(0.50, 0.93));
    return 1.0 - (1.0 - left * opacity) * (1.0 - right * opacity)
        * (1.0 - top * opacity) * (1.0 - bottom * opacity);
}

vec4 nightHeartOver(vec4 under, vec3 rgb, float opacity) {
    return vec4(rgb * opacity, opacity) + under * (1.0 - opacity);
}

vec4 nightHeartColor(vec2 p, vec4 encoded) {
    vec3 bytes = floor(encoded.rgb * 255.0 + 0.5);
    float pad = (bytes.r * 256.0 + bytes.g) / 65535.0;
    int flags = int(bytes.b);
    int fill = flags & 3;
    bool gold = (flags & 4) != 0;
    bool tinyGlint = (flags & 8) != 0;
    vec3 emptyColor = (gold ? vec3(30.0, 25.0, 18.0) : vec3(31.0, 25.0, 36.0)) / 255.0;
    vec3 brightColor = (gold ? vec3(250.0, 204.0, 21.0) : vec3(255.0, 66.0, 88.0)) / 255.0;
    vec3 shadeColor = (gold ? vec3(245.0, 158.0, 11.0) : vec3(220.0, 38.0, 38.0)) / 255.0;
    vec3 glintColor = (gold ? vec3(254.0, 240.0, 138.0) : vec3(255.0, 179.0, 189.0)) / 255.0;

    vec2 outline = (p + vec2(pad, pad * 0.7)) / (1.0 + pad * 2.0);
    float outlineAlpha = nightHeartSilhouette(outline, 240.0 / 255.0);
    vec4 composite = vec4(vec3(6.0, 8.0, 12.0) / 255.0 * outlineAlpha, outlineAlpha);
    float base = nightHeartSilhouette(p, 1.0);
    composite = nightHeartOver(composite, fill == 2 ? shadeColor : emptyColor, base);
    if (fill != 0) {
        float bright;
        if (fill == 1) {
            float lobe = nightHeartCircle(p, vec2(0.26, 0.29), 0.245);
            float point = nightHeartTriangle(p, vec2(0.03, 0.34), vec2(0.50, 0.27), vec2(0.50, 0.93));
            bright = max(lobe, point);
        } else {
            bright = nightHeartSilhouette((p - vec2(0.021, 0.0)) / 0.93, 1.0);
        }
        composite = nightHeartOver(composite, brightColor, bright);
        float radius = fill == 1 ? 0.085 : 0.09;
        vec2 glintPoint = p - vec2(0.23);
        float glint = tinyGlint ? step(max(abs(glintPoint.x), abs(glintPoint.y)), radius)
                                : nightHeartCircle(p, vec2(0.23), radius);
        composite = nightHeartOver(composite, glintColor, glint * (fill == 1 ? 217.0 : 224.0) / 255.0);
    }
    return vec4(composite.rgb / max(composite.a, 0.00001), composite.a * encoded.a);
}

vec4 nightRoundedSurface(vec2 encoded, vec4 color) {
    if (encoded.y > 15.0) return nightHeartColor(encoded - vec2(0.0, 16.0), color);
    return vec4(color.rgb, color.a * nightRoundedCoverage(encoded));
}
