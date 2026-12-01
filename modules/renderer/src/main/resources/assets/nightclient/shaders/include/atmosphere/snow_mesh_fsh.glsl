const vec2 SNOW_WIND = vec2(0.8944272, 0.4472136);
const vec3 SNOW_SUN_KEY = vec3(0.4506, 0.8211, 0.3505);
const float SNOW_TRAMPLE_INV_SPAN = 1.0 / 32.0;
const float SNOW_TRAMPLE_SIZE = 512.0;
const int SNOW_TRAMPLE_MASK = 511;
const float SNOW_TRAMPLE_TEXEL = 1.0 / 512.0;

float snSaturate(float v) { return clamp(v, 0.0, 1.0); }

float snHash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + vec3(33.33));
    return fract((p3.x + p3.y) * p3.z);
}

vec3 snHash33(vec3 p3) {
    p3 = fract(p3 * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yxz + 33.33);
    return fract((p3.xxy + p3.yxx) * p3.zyx);
}

float snVnoise(vec2 wxz, float period, vec2 offset) {
    vec2 p = wxz * (period / 512.0) + offset;
    vec2 i = floor(p);
    vec2 f = p - i;
    vec2 u = f * f * (3.0 - 2.0 * f);
    vec2 i0 = mod(i, period);
    vec2 i1 = i0 + 1.0;
    i1 = mix(i1, vec2(0.0), greaterThanEqual(i1, vec2(period)));
    float a = snHash12(i0);
    float b = snHash12(vec2(i1.x, i0.y));
    float c = snHash12(vec2(i0.x, i1.y));
    float d = snHash12(i1);
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y) * 2.0 - 1.0;
}

vec3 snVnoiseD(vec2 wxz, float period, vec2 offset) {
    vec2 p = wxz * (period / 512.0) + offset;
    vec2 i = floor(p);
    vec2 f = p - i;
    vec2 u = f * f * (3.0 - 2.0 * f);
    vec2 du = 6.0 * f * (1.0 - f);
    vec2 i0 = mod(i, period);
    vec2 i1 = i0 + 1.0;
    i1 = mix(i1, vec2(0.0), greaterThanEqual(i1, vec2(period)));
    float a = snHash12(i0);
    float b = snHash12(vec2(i1.x, i0.y));
    float c = snHash12(vec2(i0.x, i1.y));
    float d = snHash12(i1);
    float k = a - b - c + d;
    float v = a + (b - a) * u.x + (c - a) * u.y + k * u.x * u.y;
    return vec3(v * 2.0 - 1.0, vec2(b - a + k * u.y, c - a + k * u.x) * du * 2.0);
}

float fetchTrampleYMatch(vec2 uv, float supportY) {
    ivec2 c = ivec2(floor(uv * SNOW_TRAMPLE_SIZE));
    float b = texelFetch(TrampleTex, c & SNOW_TRAMPLE_MASK, 0).b;
    if (b <= 0.002) {
        b = max(
            max(texelFetch(TrampleTex, (c + ivec2(1, 0)) & SNOW_TRAMPLE_MASK, 0).b,
                texelFetch(TrampleTex, (c + ivec2(-1, 0)) & SNOW_TRAMPLE_MASK, 0).b),
            max(texelFetch(TrampleTex, (c + ivec2(0, 1)) & SNOW_TRAMPLE_MASK, 0).b,
                texelFetch(TrampleTex, (c + ivec2(0, -1)) & SNOW_TRAMPLE_MASK, 0).b));
    }
    if (b <= 0.002) return 0.0;
    float stampY = (b * 255.0) * 0.25 - 32.0 + TrampleBaseY;
    return 1.0 - smoothstep(0.25, 0.63, abs(supportY - stampY));
}

float sampleTrampleHeight(vec2 uv) {
    vec2 rg = texture(TrampleTex, uv).rg;
    return -rg.x * 0.42 + rg.y * 0.14;
}

void main() {
    int surfKind = int(vMeta.x + 0.5);
    bool isEntitySnow = (surfKind == 8);
    float dist = length(vRelPos);
    float horizDist = length(vRelPos.xz);
    if (!isEntitySnow && horizDist > FadeStartDist) {
        float coverage = 1.0 - smoothstep(FadeStartDist, FadeEndDist, horizDist);
        float threshold = fract(52.9829189 * fract(dot(floor(gl_FragCoord.xy), vec2(0.06711056, 0.00583715))));
        if (coverage <= threshold) discard;
    }

    vec3 rd = vRelPos / max(dist, 0.0001);
    vec3 N = normalize(vNormal);

    float skyLight = vLightThick.x;
    float blockLight = vLightThick.y;
    float thickness = vLightThick.z;
    float trampleW = vLightThick.w;

    float drapeEdge = vSurface.x;
    float creviceAO = vSurface.y;
    float warmth = vSurface.z;
    float driftAmt = vSurface.w;

    vec2 wxz = vWorldMod.xz;
    float wy = vWorldMod.y;

    if (!isEntitySnow && warmth > 0.35) {
        float meltNoise = 0.5 + 0.5 * snVnoise(wxz, 1741.0, vec2(wy * 0.7));
        float meltCutoff = smoothstep(0.45, 0.96, warmth);
        if (meltNoise < meltCutoff * 0.85 && thickness < 0.06) discard;
    }

    float printDepth = 0.0;
    float printBerm = 0.0;
    float printFresh = 0.0;
    float trampleRange = (!isEntitySnow && trampleW > 0.04)
        ? ((1.0 - smoothstep(13.0, 15.5, horizDist)) * TrampleStrength * trampleW)
        : 0.0;
    if (trampleRange > 0.01) {
        vec2 tuv = wxz * SNOW_TRAMPLE_INV_SPAN;
        vec4 cRaw = texture(TrampleTex, tuv);
        float yMatch = any(greaterThan(cRaw.rga, vec3(0.0))) ? fetchTrampleYMatch(tuv, vMeta.w) : 0.0;
        if (yMatch > 0.005) {
            float scale = trampleRange * yMatch;
            printDepth = cRaw.r * scale;
            printBerm = cRaw.g * scale;
            printFresh = cRaw.a * scale;
            if (printDepth > 0.004 || printBerm > 0.004) {
                vec2 du = vec2(SNOW_TRAMPLE_TEXEL, 0.0);
                vec2 dv = vec2(0.0, SNOW_TRAMPLE_TEXEL);
                float hTL = sampleTrampleHeight(tuv - du - dv);
                float hTC = sampleTrampleHeight(tuv      - dv);
                float hTR = sampleTrampleHeight(tuv + du - dv);
                float hML = sampleTrampleHeight(tuv - du     );
                float hMR = sampleTrampleHeight(tuv + du     );
                float hBL = sampleTrampleHeight(tuv - du + dv);
                float hBC = sampleTrampleHeight(tuv      + dv);
                float hBR = sampleTrampleHeight(tuv + du + dv);
                float dHx = (hTR + 2.0 * hMR + hBR) - (hTL + 2.0 * hML + hBL);
                float dHz = (hBL + 2.0 * hBC + hBR) - (hTL + 2.0 * hTC + hTR);
                vec2 grad = vec2(dHx, dHz) * (1.36 * scale);
                N = normalize(N + vec3(-grad.x, 0.0, -grad.y));
            }
        }
    }

    float detailFade = 1.0 - smoothstep(0.010, 0.036, dist * PixelWorld);
    float midFade = 1.0 - smoothstep(18.0, 46.0, dist);
    vec2 microSlope = vec2(0.0);
    float microGrain = 0.0;

    if (!isEntitySnow && midFade > 0.005 && TextureStrength > 0.01) {
        vec3 broad = snVnoiseD(wxz, 717.0, vec2(3.1, -0.9));
        microSlope += broad.yz * (0.14 * TextureStrength * midFade);

        if (surfKind == 2 || surfKind == 7) {
            vec3 fluff = snVnoiseD(wxz, 1946.0, vec2(wy * 1.7, 5.3));
            microSlope += fluff.yz * (0.26 * midFade);
        } else {
            float wavePhase = dot(wxz, vec2(766.0, 383.0)) * (6.2831853 / 512.0) + broad.x * 2.4;
            float ripple = cos(wavePhase) * 0.22 * TextureStrength * midFade * (0.45 + 0.55 * driftAmt);
            microSlope += SNOW_WIND * ripple;
        }
    }

    if (detailFade > 0.005 && TextureStrength > 0.01) {
        float grain = isEntitySnow ? snVnoise(vMeta.yz, 3840.0, vec2(0.0))
                                   : snVnoise(wxz, 3840.0, vec2(wy * 2.7));
        microGrain = grain * 0.044 * TextureStrength * detailFade;
        if (!isEntitySnow) {
            vec3 fineD = snVnoiseD(wxz, 3072.0, vec2(3.7, 9.1));
            microSlope += fineD.yz * (0.072 * TextureStrength * detailFade);
        }
    }

    N = normalize(N + vec3(-microSlope.x, 0.0, -microSlope.y) * max(0.20, N.y));

    float ndotl = dot(N, SNOW_SUN_KEY);
    float wrapDiffuse = snSaturate((ndotl + 0.34) / 1.34);
    float hemi = snSaturate(0.5 + 0.5 * N.y);
    float sideBevel = 1.0 - smoothstep(0.08, 0.86, N.y);

    float dayScale = mix(0.24, 1.0, 1.0 - NightFactor * 0.82);
    float skyCurve = mix(0.14, 1.0, pow(snSaturate(skyLight), 1.15));
    float envLevel = snSaturate(dayScale * skyCurve);

    vec3 snowPure = vec3(0.925, 0.955, 0.990);
    vec3 coldCreviceTint = mix(vec3(0.66, 0.76, 0.93), vec3(0.44, 0.58, 0.85), ColdShadows);

    float shadowMask = snSaturate(
        creviceAO * 0.62
        + drapeEdge * 0.34
        + sideBevel * 0.38
        + printDepth * (0.46 + 0.17 * printFresh)
        + (1.0 - wrapDiffuse) * 0.48
    );
    shadowMask = snSaturate(shadowMask - printBerm * 0.30);

    if (surfKind == 2 || surfKind == 7) {
        snowPure = mix(snowPure, vec3(0.95, 0.98, 1.0), 0.35);
        shadowMask *= 0.82;
    } else if (surfKind == 5) {
        snowPure = vec3(0.88, 0.94, 0.99);
    } else if (surfKind == 8) {
        snowPure = vec3(0.89, 0.93, 0.97);
    }

    vec3 V = -rd;
    float fresnel = pow(1.0 - snSaturate(dot(V, N)), 3.0);
    float rimGlow = fresnel * (0.14 + 0.16 * (1.0 - drapeEdge)) * envLevel;
    if (isEntitySnow) rimGlow *= 0.35;
    vec3 H = normalize(SNOW_SUN_KEY + V);
    float snowSheen = pow(snSaturate(dot(N, H)), 28.0) * (0.11 + 0.10 * printBerm) * envLevel;

    vec3 skyLit = snowPure * mix(vec3(1.03, 1.03, 1.04), coldCreviceTint, shadowMask * (0.48 + 0.52 * ColdShadows));
    skyLit *= (0.66 + 0.34 * hemi) * (0.76 + 0.28 * wrapDiffuse);
    skyLit *= mix(vec3(0.17, 0.21, 0.32), vec3(0.97, 0.98, 1.00), envLevel);
    skyLit += vec3(0.86, 0.93, 1.0) * rimGlow + vec3(1.0, 0.99, 0.96) * snowSheen;

    float blkPow = pow(snSaturate(blockLight), 1.60);
    vec3 warmGlow = vec3(1.06, 0.74, 0.44) * blkPow * (0.68 + 0.32 * hemi) * (1.0 - shadowMask * 0.32);
    vec3 color = max(skyLit, skyLit * 0.72 + warmGlow * 0.92);
    color += warmGlow * 0.28;

    if (!isEntitySnow && warmth > 0.15) {
        float meltRim = smoothstep(0.15, 0.75, warmth);
        color = mix(color, color * vec3(0.88, 0.93, 1.0) + vec3(0.06, 0.08, 0.11) * fresnel, meltRim * 0.45);
    }

    color *= 1.0 + microGrain;
    float packing = clamp(printDepth * (0.72 + 0.20 * printFresh), 0.0, 0.78);
    color *= mix(vec3(1.0), vec3(0.64, 0.74, 0.86), packing);
    if (!isEntitySnow) {
        float driftShade = driftAmt * (0.35 + 0.65 * sideBevel);
        color = mix(color, color * vec3(0.88, 0.94, 1.0), driftShade * ColdShadows);
    }

    if (!isEntitySnow && SparkleStrength > 0.01 && dist < 38.0) {
        vec2 g = wxz * 14.0;
        vec3 h3 = snHash33(vec3(mod(floor(g), 7168.0), floor(wy)) + vec3(0.37, 1.13, 0.71));
        if (h3.x > 0.68) {
            vec3 facet = normalize(vec3((h3.y - 0.5) * 1.4, 0.92, (h3.z - 0.5) * 1.4));
            float mirror = pow(snSaturate(dot(reflect(rd, facet), SNOW_SUN_KEY)), 22.0);
            vec2 spot = fract(g) - 0.22 - 0.56 * fract(h3.yz * 7.31);
            float sz = max(0.18, 1.15 * dist * PixelWorld * 14.0);
            float pt = 1.0 - smoothstep(sz * 0.42, sz, length(spot));
            float sparkLit = max(envLevel, blkPow * 0.85);
            float glint = mirror * pt * SparkleStrength * sparkLit
                * (1.0 - smoothstep(14.0, 38.0, dist))
                * (1.0 - printDepth * 0.45);
            color += vec3(0.95, 0.98, 1.0) * (glint * 1.45);
        }
    }

    if (printBerm > 0.04) {
        color *= 1.0 + printBerm * 0.045 * envLevel;
    }

    OutColor = vec4(clamp(color, vec3(0.0), vec3(1.0)), 1.0);
}
