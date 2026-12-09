float nightRoundedCoverage(vec2 encoded) {
    float header = floor((encoded.x + 8.0) / 16.0);
    vec2 local = vec2(encoded.x - header * 16.0, encoded.y);
    float len = length(local);
    float distance = len - 1.0;
    vec2 dx = dFdx(local);
    vec2 dy = dFdy(local);
    vec2 dir = len > 0.0001 ? (local / len) : vec2(1.0, 0.0);
    float grad = max(length(vec2(dot(dir, dx), dot(dir, dy))), 0.00001);
    float aa = grad * 0.65;
    float coverage = 1.0 - smoothstep(-aa, aa, distance);
    if (header > 0.0) {
        if (grad <= 0.000011 && distance <= -0.999999) return 0.0;
        float stroke = (header - 1.0) / 2048.0;
        if (stroke < 1.0) {
            coverage = clamp((0.5 * stroke - abs(distance + 0.5 * stroke)) / (grad * 1.08) + 0.5, 0.0, 1.0);
        }
    }
    return coverage;
}

float nightHeartCircle(vec2 p, vec2 center, float radius) {
    float distance = length((p - center) / radius) - 1.0;
    float aa = max(length(vec2(dFdx(distance), dFdy(distance))) * 0.5, 0.00001);
    return 1.0 - smoothstep(-aa, aa, distance);
}

float nightHeartEdge(vec2 p, vec2 a, vec2 b) {
    vec2 edge = b - a;
    vec2 relative = p - a;
    return edge.x * relative.y - edge.y * relative.x;
}

float nightHeartEdgeCoverage(vec2 p, vec2 a, vec2 b) {
    float e = nightHeartEdge(p, a, b);
    float aa = max(length(vec2(dFdx(e), dFdy(e))) * 0.5, 0.00001);
    return smoothstep(-aa, aa, e);
}

float nightHeartTriangle(vec2 p, vec2 a, vec2 b, vec2 c) {
    return nightHeartEdgeCoverage(p, a, b)
        * nightHeartEdgeCoverage(p, b, c)
        * nightHeartEdgeCoverage(p, c, a);
}

float nightHeartSilhouette(vec2 p, float opacity) {
    float left = nightHeartCircle(p, vec2(0.27, 0.29), 0.26);
    float right = nightHeartCircle(p, vec2(0.73, 0.29), 0.26);
    float top = nightHeartTriangle(p, vec2(0.27, 0.27), vec2(0.73, 0.27), vec2(0.50, 0.66));
    float bottom = nightHeartTriangle(p, vec2(0.025, 0.34), vec2(0.975, 0.34), vec2(0.50, 0.93));
    return max(max(left, right), max(top, bottom)) * opacity;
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

// -----------------------------------------------------------------------------
// Procedural Winter / Holiday UI Shaders (GLSL 150 & 330 core compatible)
// Dispatched cleanly via encoded.y bands without extra UBOs or pipelines:
//   [30, 32): Backdrop multi-layer parallax snowfall (5 depth layers + mist)
//   [34, 36): Foreground camera-lens optical bokeh snowfall (2 close layers)
//   [38, 40): Analytical SDF braided catenary garland wire
//   [40, 43): Physically-based HDR teardrop fairy-light bulb & bloom halo
//   [44, 50): Procedural per-pixel crystalline glass frost & powdery snow rim
// -----------------------------------------------------------------------------

float nightHash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec3 nightHash32(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yxz + 33.33);
    return fract((p3.xxy + p3.yzz) * p3.zyx);
}

float nightValueNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    float a = nightHash12(i);
    float b = nightHash12(i + vec2(1.0, 0.0));
    float c = nightHash12(i + vec2(0.0, 1.0));
    float d = nightHash12(i + vec2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float nightFbm1D(float x) {
    float v = 0.0;
    float a = 0.52;
    v += a * nightValueNoise(vec2(x, 1.7)); x *= 2.07; a *= 0.5;
    v += a * nightValueNoise(vec2(x + 11.3, 4.9)); x *= 2.03; a *= 0.5;
    v += a * nightValueNoise(vec2(x + 27.1, 8.3));
    return v / 0.91;
}

float nightCrystalFrostNoise(vec2 p) {
    float v = 0.0;
    float a = 0.55;
    mat2 rot = mat2(0.80, -0.60, 0.60, 0.80);
    for (int i = 0; i < 3; i++) {
        float n = nightValueNoise(p);
        float ridge = 1.0 - abs(2.0 * n - 1.0);
        v += a * ridge * ridge;
        p = rot * p * 2.18 + vec2(7.3, 13.1);
        a *= 0.52;
    }
    return v / 0.985;
}

float nightSnowLayer(vec2 uv, float t, float wind, float density, float scale,
                     float tileY, float fallCycles, float layerIdx, bool bokeh) {
    float TWO_PI = 6.28318530718;
    float depth = layerIdx / 6.0;
    float gust = (0.16 * sin(TWO_PI * t + layerIdx * 0.9)
                + 0.08 * sin(TWO_PI * 2.0 * t + 1.3 + layerIdx)) * (0.45 + depth * 0.85);
    float slant = 0.09 + wind * (0.14 + depth * 0.24);
    vec2 warped = vec2(
        uv.x + (uv.y - 0.5) * slant - wind * (0.12 + depth * 0.28) - gust * 0.18,
        uv.y
    );
    vec2 gv = warped * scale - vec2(0.0, t * fallCycles);
    vec2 baseCell = floor(gv - 0.5);
    float keepThreshold = clamp(0.18 + density * (bokeh ? 0.24 : 0.44), 0.12, 0.94);

    float accum = 0.0;
    for (int oy = 0; oy <= 1; oy++) {
        for (int ox = 0; ox <= 1; ox++) {
            vec2 cell = baseCell + vec2(float(ox), float(oy));
            float wrappedY = mod(cell.y, tileY);
            if (wrappedY < 0.0) wrappedY += tileY;
            vec2 hid = vec2(cell.x, wrappedY) + vec2(layerIdx * 137.0, layerIdx * 293.0);
            vec3 h = nightHash32(hid);
            float h4 = nightHash12(hid + vec2(41.7, 19.3));

            float presence = smoothstep(keepThreshold, keepThreshold - 0.14, h4);
            if (presence <= 0.001) continue;

            float f1 = 2.0 + floor(h.z * 3.0);
            float f2 = f1 + 2.0;
            float swayX = (0.20 * sin(TWO_PI * f1 * t + h.x * TWO_PI)
                         + 0.09 * cos(TWO_PI * f2 * t + h.y * TWO_PI)) * (bokeh ? 0.85 : 1.0);
            float swayY = 0.05 * cos(TWO_PI * f1 * t + h.y * TWO_PI);

            vec2 center = cell + vec2(0.5) + (h.xy - 0.5) * 0.52 + vec2(swayX, swayY);
            vec2 delta = gv - center;

            float radius = bokeh
                ? mix(0.17, 0.29, h.z)
                : mix(0.065, 0.135, h.z) * mix(0.82, 1.15, depth);

            if (bokeh) {
                float rn = length(delta) / radius;
                if (rn < 1.0) {
                    // Pure creamy out-of-focus prime-lens Gaussian bokeh (no soap-bubble ring)
                    float soft = 1.0 - smoothstep(0.0, 1.0, rn);
                    float gauss = exp(-rn * rn * 2.65) * smoothstep(1.0, 0.62, rn);
                    accum += (gauss * 0.78 + soft * soft * 0.22) * presence * mix(0.55, 1.0, h.x);
                }
            } else {
                // Authentic soft circular-fluffy snowflakes (zero triangular distortion)
                vec2 tiltD = vec2(delta.x - delta.y * slant * 0.16, delta.y * 0.96);
                float d = length(tiltD);
                if (d < radius * 2.25) {
                    float rn = d / radius;
                    float ang = atan(tiltD.y, tiltD.x);
                    float organic = 1.0 + 0.035 * cos(6.0 * ang + h.z * TWO_PI + t * TWO_PI)
                                        + 0.025 * cos(2.0 * ang + h.x * TWO_PI);
                    float rAdj = rn / organic;
                    float crispCore = exp(-rAdj * rAdj * 4.8);
                    float softHalo = exp(-rAdj * rAdj * 1.25) * 0.44;
                    float outerWin = smoothstep(2.25, 1.25, rn);
                    float glintFreq = 4.0 + floor(h.y * 5.0);
                    float twinkle = 0.84 + 0.20 * pow(0.5 + 0.5 * sin(TWO_PI * glintFreq * t + h.x * TWO_PI), 6.0);
                    accum += (crispCore + softHalo) * outerWin * twinkle * presence * mix(0.55, 1.0, h.y);
                }
            }
        }
    }
    return accum;
}

vec4 nightHolidaySnow(vec2 encoded, vec4 color) {
    bool foreground = encoded.y >= 33.0;
    float vBase = foreground ? 34.0 : 30.0;
    float bucket = floor(encoded.x / 16.0);
    float density = clamp(bucket * 0.05, 0.20, 1.50);
    vec2 uv = vec2(encoded.x - bucket * 16.0 - 1.0, encoded.y - vBase);

    vec3 bytes = floor(color.rgb * 255.0 + 0.5);
    float t = (bytes.r * 256.0 + bytes.g) / 65535.0;
    float wind = (bytes.b / 255.0) * 2.0 - 1.0;
    float master = color.a;
    if (master <= 0.001) return vec4(0.0);

    vec3 snowRgb = vec3(0.0);
    float snowAlpha = 0.0;

    if (!foreground) {
        // Subtle cool winter moonlight upper-edge mist so snow pops over bright sky
        float topMist = exp(-uv.y * 3.8) * 0.055 * master;
        snowRgb += vec3(0.68, 0.82, 0.98) * topMist;
        snowAlpha += topMist;

        float l0 = nightSnowLayer(uv, t, wind, density, 24.0, 28.0, 28.0, 0.0, false);
        float l1 = nightSnowLayer(uv, t, wind, density, 18.5, 24.0, 48.0, 1.0, false);
        float l2 = nightSnowLayer(uv, t, wind, density, 14.0, 20.0, 40.0, 2.0, false);
        float l3 = nightSnowLayer(uv, t, wind, density, 10.2, 16.0, 48.0, 3.0, false);
        float l4 = nightSnowLayer(uv, t, wind, density,  7.4, 13.0, 52.0, 4.0, false);

        float a0 = clamp(l0 * 0.26, 0.0, 0.34);
        float a1 = clamp(l1 * 0.38, 0.0, 0.48);
        float a2 = clamp(l2 * 0.52, 0.0, 0.64);
        float a3 = clamp(l3 * 0.68, 0.0, 0.78);
        float a4 = clamp(l4 * 0.78, 0.0, 0.86);

        vec3 contrib = vec3(0.76, 0.88, 1.00) * a0
                     + vec3(0.84, 0.92, 1.00) * a1
                     + vec3(0.91, 0.96, 1.00) * a2
                     + vec3(0.96, 0.98, 1.00) * a3
                     + vec3(1.00, 1.00, 1.00) * a4;
        float totalA = (a0 + a1 + a2 + a3 + a4) * master;
        snowRgb += contrib * master;
        snowAlpha += totalA;
    } else {
        float l5 = nightSnowLayer(uv, t, wind, density, 5.6, 11.0, 55.0, 5.0, true);
        float l6 = nightSnowLayer(uv, t, wind, density, 3.8,  9.0, 54.0, 6.0, true);
        // Keep the ClickGUI reading zone extra clean while softly framing edges with snowy bokeh
        float centerDist = length(vec2(uv.x / 1.7778 - 0.5, uv.y - 0.5));
        float edgeBias = mix(0.28, 1.0, smoothstep(0.18, 0.58, centerDist));
        float a5 = clamp(l5 * 0.13, 0.0, 0.16) * edgeBias;
        float a6 = clamp(l6 * 0.085, 0.0, 0.11) * edgeBias;
        snowRgb = (vec3(0.93, 0.97, 1.00) * a5 + vec3(0.90, 0.96, 1.00) * a6) * master;
        snowAlpha = (a5 + a6) * master;
    }

    float outA = clamp(snowAlpha, 0.0, 0.92);
    if (outA <= 0.001) return vec4(0.0);
    vec3 outRgb = clamp(snowRgb / max(snowAlpha, 0.0001), 0.0, 1.0);
    return vec4(outRgb, outA);
}

vec4 nightGarlandWire(vec2 encoded, vec4 color, float duDx, float dvDy) {
    float u = encoded.x;
    float vy = encoded.y - 37.5;
    vec3 bytes = floor(color.rgb * 255.0 + 0.5);
    float swags = max(1.0, bytes.r);
    float sagNorm = bytes.g / 255.0;
    float thickNorm = max(0.008, (bytes.b / 255.0) * 0.16);
    float alpha = color.a;
    if (alpha <= 0.001) return vec4(0.0);

    float s = fract(u * swags);
    float p4 = 4.0 * s * (1.0 - s);
    float curveY = 0.08 + sagNorm * p4 * (0.86 + 0.14 * p4);

    float dydU = sagNorm * swags * (4.0 - 8.0 * s) * (0.86 + 0.28 * p4);
    float safeDu = max(duDx, 0.00001);
    float safeDv = max(dvDy, 0.00001);
    float slopePx = dydU * (safeDu / safeDv);
    float invSlope = inversesqrt(1.0 + slopePx * slopePx);

    float signedDist = (vy - curveY) * invSlope;
    float perpDist = abs(signedDist);
    float aa = clamp(safeDv * 0.85, 0.004, 0.08);

    // Soft ambient contact shadow slightly below the braided cable
    float shadowDist = max(0.0, signedDist - thickNorm * 0.55);
    float shadowA = exp(-shadowDist / (thickNorm * 2.4)) * step(0.0, signedDist) * 0.26 * alpha;

    // Crisp dark braided fairy-light cord with delicate upper highlight
    float wireMask = 1.0 - smoothstep(thickNorm - aa, thickNorm + aa, perpDist);
    float braid = 0.5 + 0.5 * sin(u * swags * 110.0);
    float sheen = smoothstep(thickNorm, -thickNorm * 0.7, signedDist) * (0.18 + 0.07 * braid);
    vec3 wireRgb = mix(vec3(0.09, 0.11, 0.15), vec3(0.32, 0.37, 0.46), sheen);
    float wireA = wireMask * 0.88 * alpha;

    float outA = wireA + shadowA * (1.0 - wireA);
    if (outA <= 0.001) return vec4(0.0);
    vec3 outRgb = (wireRgb * wireA + vec3(0.02, 0.03, 0.05) * shadowA * (1.0 - wireA)) / outA;
    return vec4(outRgb, outA);
}

float nightSdUnevenCapsule(vec2 p, vec2 pa, vec2 pb, float r1, float r2) {
    // Exact axis-aligned vertical uneven capsule (pa.x == pb.x, pb.y > pa.y)
    vec2 q = vec2(abs(p.x - pa.x), p.y - pa.y);
    float h = pb.y - pa.y;
    float b = (r1 - r2) / h;
    float a = sqrt(max(0.0, 1.0 - b * b));
    float k = dot(q, vec2(-b, a));
    if (k < 0.0) return length(q) - r1;
    if (k > a * h) return length(q - vec2(0.0, h)) - r2;
    return dot(q, vec2(a, b)) - r1;
}

vec4 nightFairyBulb(vec2 encoded, vec4 color, float pxStep) {
    vec2 p = vec2(encoded.x - 1.0, encoded.y - 41.5);
    float rQuad = length(p);
    if (rQuad >= 1.0) return vec4(0.0);

    vec3 hue = color.rgb;
    float bright = color.a;
    if (bright <= 0.001) return vec4(0.0);

    float px = clamp(pxStep, 0.002, 0.045);
    vec2 glowCenter = vec2(0.0, 0.022);
    vec2 gp = p - glowCenter;
    float d = length(gp);
    float win = smoothstep(0.98, 0.30, rQuad);

    // 1. Physically-based 3-tier HDR optical bloom halo (zero stepped rings!)
    float hTight = exp(-d * 10.2) * 0.84;
    float hMid   = exp(-d * 3.85) * 0.44;
    float hWide  = (0.042 / (d * d * 7.8 + 0.085)) * 0.30 * win;
    float glint  = (exp(-abs(gp.x) * 44.0 - abs(gp.y) * 7.8)
                  + exp(-abs(gp.x) * 7.8 - abs(gp.y) * 44.0)) * 0.14 * bright * win;

    vec3 hotCoreRgb = mix(hue, vec3(1.0, 0.98, 0.92), 0.74);
    vec3 deepSpillRgb = pow(max(hue, vec3(0.001)), vec3(1.18));
    vec3 haloLight = (hotCoreRgb * (hTight + glint)
                    + hue * hMid
                    + deepSpillRgb * hWide) * bright;

    // Non-muddy luminance-preserving alpha under SRC_ALPHA, ONE_MINUS_SRC_ALPHA
    float haloPeak = max(haloLight.r, max(haloLight.g, haloLight.b));
    float haloA = clamp(haloPeak, 0.0, 0.92) * win;
    vec3 haloRgb = haloPeak > 0.0001 ? clamp(haloLight / haloPeak, 0.0, 1.0) : vec3(0.0);

    // 2. Teardrop glass fairy-bulb envelope (exact C1-smooth uneven capsule SDF)
    float bulbSdf = nightSdUnevenCapsule(p, vec2(0.0, -0.070), vec2(0.0, 0.044), 0.026, 0.068);
    float bulbMask = 1.0 - smoothstep(-px, px, bulbSdf);

    // 3. Brushed gunmetal micro-socket attached cleanly to the wire above the neck
    vec2 sp = p - vec2(0.0, -0.132);
    vec2 sd = abs(sp) - vec2(0.035, 0.044);
    float sockSdf = length(max(sd, 0.0)) + min(max(sd.x, sd.y), 0.0) - 0.008;
    float sockMask = 1.0 - smoothstep(-px, px, sockSdf);

    vec4 outC = vec4(haloRgb * haloA, haloA);

    if (bulbMask > 0.001) {
        // Internal incandescent filament + warm translucent glass body + specular glint
        float filDist = length(vec2(p.x * 1.45, p.y - 0.015));
        float filament = exp(-filDist * 26.0);
        float innerGlow = smoothstep(0.062, -0.032, bulbSdf);
        float rim = smoothstep(-0.024, 0.0, bulbSdf);
        float spec = exp(-length(p - vec2(-0.022, -0.010)) * 52.0) * 0.55;

        // When dimmed, show tinted glass bulb with soft warm ember; when bright, white-hot core
        vec3 dimGlass = hue * 0.34 + vec3(0.06, 0.07, 0.09);
        vec3 litGlass = mix(hue, vec3(1.0, 0.985, 0.93), clamp(filament * 0.85 + innerGlow * 0.35, 0.0, 0.95));
        vec3 bulbRgb = mix(dimGlass, litGlass, clamp(0.28 + bright * 0.85, 0.0, 1.0));
        bulbRgb += hue * rim * 0.22 * bright + vec3(1.0) * spec;
        bulbRgb = clamp(bulbRgb, 0.0, 1.0);
        float bulbA = bulbMask * clamp(0.68 + 0.30 * bright, 0.0, 0.98);
        outC = vec4(bulbRgb * bulbA, bulbA) + outC * (1.0 - bulbA);
    }

    if (sockMask > 0.001) {
        float bounce = smoothstep(-0.145, -0.088, p.y) * 0.38 * bright;
        float metalGrad = 0.5 + 0.5 * (-sp.x / 0.036);
        vec3 sockRgb = mix(vec3(0.11, 0.13, 0.17), vec3(0.28, 0.32, 0.39), metalGrad * 0.55)
                     + hue * bounce;
        float sockA = sockMask * clamp(0.45 + 0.50 * min(1.0, bright * 2.0), 0.0, 0.95);
        outC = vec4(clamp(sockRgb, 0.0, 1.0) * sockA, sockA) + outC * (1.0 - sockA);
    }

    if (outC.a <= 0.001) return vec4(0.0);
    return vec4(clamp(outC.rgb / outC.a, 0.0, 1.0), clamp(outC.a, 0.0, 1.0));
}

vec4 nightFrostRim(vec2 encoded, vec4 color, float dvDy) {
    float vBase = encoded.y >= 47.5 ? 48.0 : (encoded.y >= 45.5 ? 46.0 : 44.0);
    bool hasFrost = encoded.y < 47.5;
    bool hasSnow  = encoded.y >= 45.5;

    float u = encoded.x;
    float vy = encoded.y - vBase;
    vec3 bytes = floor(color.rgb * 255.0 + 0.5);
    float boxW = max(16.0, bytes.r * 3.0);
    float cornerR = bytes.g * 0.125;
    float stripH = max(8.0, bytes.b * 0.25);
    float intensity = color.a;
    if (intensity <= 0.001) return vec4(0.0);

    float px = u * boxW;
    float edgeX = min(u, 1.0 - u) * boxW;
    // py = 0.0 is the exact top border of the glass panel; py < 0 sits above (6px headroom) for sculpted snow
    float py = vy * stripH - 6.0;
    float aa = clamp(dvDy * stripH, 0.25, 1.5);

    // Exact signed distance INSIDE the rounded top contour of the panel
    float rClamped = min(cornerR, boxW * 0.48);
    vec2 q = vec2(max(0.0, rClamped - edgeX), max(0.0, rClamped - py));
    float distInside = (q.x > 0.0 && q.y > 0.0)
        ? (rClamped - length(q))
        : min(edgeX, py);
    float insideMask = smoothstep(-aa * 0.7, aa * 0.7, distInside);

    vec4 outC = vec4(0.0);

    // 1. Procedural crystalline frost rime along rounded top corners & glass bevel
    if (hasFrost && insideMask > 0.001 && py >= -aa) {
        float cNoise = nightCrystalFrostNoise(vec2(px, max(py, 0.0)) * 0.175);
        float fineCrystal = nightCrystalFrostNoise(vec2(px, max(py, 0.0)) * 0.46 + vec2(3.7, 9.2));
        float cornerReach = min(34.0, boxW * 0.32);
        float cornerYReach = min(22.0, (stripH - 6.0) * 0.78);
        float cornerEnv = exp(-edgeX / max(8.0, cornerReach * 0.56))
                        * exp(-max(py, 0.0) / max(5.0, cornerYReach * 0.56));
        float bezelEnv = exp(-max(distInside, 0.0) / 2.4) * smoothstep(cornerYReach, 0.0, max(py, 0.0));

        float crystalField = smoothstep(0.30, 0.76, cNoise * 0.72 + fineCrystal * 0.28);
        float rimeAlpha = (cornerEnv * crystalField * 0.38 + bezelEnv * (0.14 + 0.20 * fineCrystal))
                        * insideMask * intensity;
        float edgeHighlight = exp(-max(distInside, 0.0) / 0.90) * smoothstep(16.0, 0.0, max(py, 0.0))
                            * (0.18 + 0.16 * fineCrystal) * insideMask * intensity;
        float frostA = clamp(rimeAlpha + edgeHighlight, 0.0, 0.56);
        if (frostA > 0.001) {
            vec3 frostRgb = mix(vec3(0.75, 0.89, 1.00), vec3(0.97, 0.99, 1.00),
                                clamp(fineCrystal * 0.72 + edgeHighlight * 1.4, 0.0, 1.0));
            outC = vec4(frostRgb * frostA, frostA);
        }
    }

    // 2. Organic sculpted powdery snow pillows settled along the top edge (never flat-clipped!)
    if (hasSnow) {
        float cornerClear = max(rClamped * 0.62, 3.5);
        float taperEnd = min(boxW * 0.44, cornerClear + 18.0);
        float spanMask = smoothstep(cornerClear, max(cornerClear + 2.5, taperEnd), edgeX);
        if (spanMask > 0.001) {
            float driftScale = clamp(boxW / 240.0, 0.55, 1.05);
            // Smooth multi-scale rolling snow drifts (natural crests and thin valleys)
            float billow = 0.5 + 0.5 * sin(px * 0.045 + 0.9) * cos(px * 0.023 + 2.1);
            float nUp = nightFbm1D(px * 0.036 + 2.3);
            float nDn = nightFbm1D(px * 0.052 + 14.7);
            float mound = clamp(nUp * 0.62 + billow * 0.38, 0.0, 1.0);
            float topY = -(0.55 + 3.45 * pow(mound, 1.35)) * driftScale * spanMask;
            float botY =  (0.45 + 1.85 * pow(nDn, 1.15)) * driftScale * spanMask;

            // Whisper-soft ambient occlusion shadow seated right beneath the snow lip
            if (py > botY - 0.5 && insideMask > 0.001) {
                float sd = max(0.0, py - botY);
                float shA = exp(-sd / 1.8) * spanMask * insideMask * 0.22 * intensity;
                if (shA > 0.001) {
                    outC = vec4(vec3(0.03, 0.06, 0.12) * shA, shA) + outC * (1.0 - shA);
                }
            }

            float snowTop = smoothstep(topY - aa, topY + aa, py);
            float snowBot = 1.0 - smoothstep(botY - aa, botY + aa, py);
            float snowMask = snowTop * snowBot * smoothstep(0.0, 0.20, spanMask);
            if (snowMask > 0.001) {
                float heightFrac = clamp((py - topY) / max(0.6, botY - topY), 0.0, 1.0);
                // Soft isotropic snow powder shading (no horizontal scanline banding)
                float powder = nightValueNoise(vec2(px * 0.55, py * 0.55 + 3.1));
                float sparkle = pow(nightValueNoise(vec2(px * 1.45 + 4.3, py * 1.45 + 1.9)), 7.0);
                vec3 crestRgb = vec3(0.985, 0.992, 1.00);
                vec3 bellyRgb = vec3(0.76, 0.85, 0.96);
                vec3 snowShade = mix(crestRgb, bellyRgb, smoothstep(0.18, 0.95, heightFrac) * 0.88);
                snowShade *= 0.95 + 0.05 * powder;
                snowShade = clamp(snowShade + vec3(0.28) * sparkle * (1.0 - heightFrac * 0.5), 0.0, 1.0);
                float snowA = snowMask * clamp(0.88 * intensity, 0.0, 0.94);
                outC = vec4(snowShade * snowA, snowA) + outC * (1.0 - snowA);
            }
        }
    }

    if (outC.a <= 0.001) return vec4(0.0);
    return vec4(clamp(outC.rgb / outC.a, 0.0, 1.0), clamp(outC.a, 0.0, 1.0));
}

float nightSdRoundBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + vec2(r);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

// Band [52, 53): 1-quad GPU Liquid Glass top specular catchlight (0.5px exact 12-bit dimensions, zero interior haze)
vec4 nightGlassSpecularRim(vec2 encoded, vec4 color, float dvDy) {
    float rIdx = floor(encoded.x * 0.25);
    float u = clamp(encoded.x - rIdx * 4.0 - 1.0, 0.0, 1.0);
    float vy = clamp(encoded.y - 52.0, 0.0, 1.0);
    ivec3 bytes = ivec3(floor(color.rgb * 255.0 + 0.5));
    float boxW = max(4.0, float((bytes.r << 4) | ((bytes.g >> 4) & 15)) * 0.5);
    float boxH = max(4.0, float(((bytes.g & 15) << 8) | bytes.b) * 0.5);
    float cornerR = (rIdx >= 254.5) ? min(boxW, boxH) * 0.5 : min(rIdx * 0.25, min(boxW, boxH) * 0.5);
    float intensity = color.a;
    if (intensity <= 0.001) return vec4(0.0);

    vec2 halfSize = vec2(boxW, boxH) * 0.5;
    vec2 p = vec2(u * boxW, vy * boxH) - halfSize;
    float d = nightSdRoundBox(p, halfSize, cornerR);
    float px = clamp(dvDy * boxH, 0.25, 1.5);
    float inside = 1.0 - smoothstep(-px * 0.5, px * 0.5, d);
    if (inside <= 0.001) return vec4(0.0);

    float distIn = max(0.0, -d);
    float py = vy * boxH;
    // Crisp 1px top inner specular hairline wrapping smoothly around rounded top corners (no milky interior fog)
    float topBand = pow(clamp(1.0 - py / max(cornerR + 3.0, 7.0), 0.0, 1.0), 1.85);
    float rimLine = exp(-distIn / max(0.55, px * 0.78));
    float a = clamp(rimLine * topBand * inside * intensity, 0.0, 0.65);
    if (a <= 0.001) return vec4(0.0);
    return vec4(1.0, 1.0, 1.0, a);
}

// Band [54, 55): 1-quad analytical Gaussian rounded-box outer drop shadow with unshifted panel knockout
vec4 nightSoftShadow(vec2 encoded, vec4 color, float dvDy) {
    float hdr = floor(encoded.x * 0.5);
    int hdrInt = int(hdr + 0.5);
    float u = clamp(encoded.x - hdr * 2.0 - 0.5, 0.0, 1.0);
    float vScaled = (encoded.y - 54.0) * 16.0;
    float offHdr = clamp(floor(vScaled), 0.0, 15.0);
    float vy = clamp((vScaled - offHdr - 0.25) * 2.0, 0.0, 1.0);
    ivec3 bytes = ivec3(floor(color.rgb * 255.0 + 0.5));
    float boxW = max(8.0, float((bytes.r << 4) | ((bytes.g >> 4) & 15)) * 0.5);
    float boxH = max(8.0, float(((bytes.g & 15) << 8) | bytes.b) * 0.5);
    int rBits = (hdrInt >> 5) & 127;
    float spread = max(1.0, float(hdrInt & 31));
    float offY = offHdr * 0.5;
    float intensity = color.a;
    if (intensity <= 0.001) return vec4(0.0);

    float fullW = boxW + spread * 2.0;
    float fullH = boxH + offY + spread * 2.0;
    vec2 halfSize = vec2(boxW, boxH) * 0.5;
    float rClamped = (rBits == 127)
        ? min(halfSize.x, halfSize.y)
        : min(float(rBits) * 0.5, min(halfSize.x, halfSize.y));
    vec2 pPanel = vec2(u * fullW - spread - halfSize.x, vy * fullH - spread - halfSize.y);
    float dPanel = nightSdRoundBox(pPanel, halfSize, rClamped);
    float aa = clamp(dvDy * 32.0 * fullH * 0.5, 0.12, 0.45);
    if (dPanel <= -aa) return vec4(0.0);

    vec2 pShadow = vec2(pPanel.x, pPanel.y - offY);
    float dShadow = nightSdRoundBox(pShadow, halfSize, rClamped);
    if (dShadow >= spread) return vec4(0.0);

    float knockout = smoothstep(-aa, aa, dPanel);
    float t = max(0.0, dShadow) / spread;
    float sigma = 0.42;
    float falloff = exp(-(t * t) / (2.0 * sigma * sigma)) * smoothstep(1.0, 0.58, t);
    float a = clamp(falloff * knockout * intensity, 0.0, 0.85);
    if (a <= 0.001) return vec4(0.0);
    return vec4(0.015, 0.02, 0.035, a);
}

vec4 nightRoundedSurface(vec2 encoded, vec4 color) {
    // Evaluate screen-space derivatives in uniform control flow (zero 2x2 lane divergence!)
    vec2 dEncX = dFdx(encoded);
    vec2 dEncY = dFdy(encoded);
    if (encoded.y > 10.0) {
        if (encoded.y < 24.0) return nightHeartColor(encoded - vec2(0.0, 16.0), color);
        if (encoded.y < 36.5) return nightHolidaySnow(encoded, color);
        if (encoded.y < 39.5) return nightGarlandWire(encoded, color, abs(dEncX.x), abs(dEncY.y));
        if (encoded.y < 43.25) return nightFairyBulb(encoded, color, length(vec2(dEncX.x, dEncY.x)));
        if (encoded.y < 51.0) return nightFrostRim(encoded, color, abs(dEncY.y));
        if (encoded.y < 53.5) return nightGlassSpecularRim(encoded, color, abs(dEncY.y));
        return nightSoftShadow(encoded, color, abs(dEncY.y));
    }
    return vec4(color.rgb, color.a * nightRoundedCoverage(encoded));
}
