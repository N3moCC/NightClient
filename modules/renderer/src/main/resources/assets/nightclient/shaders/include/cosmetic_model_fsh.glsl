float ncKillHash11(float p) {
    p = fract(p * 0.1031);
    p *= p + 33.33;
    p *= p + p;
    return fract(p);
}

float ncKillHash21(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float ncKillNoise2(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(ncKillHash21(i), ncKillHash21(i + vec2(1.0, 0.0)), u.x),
        mix(ncKillHash21(i + vec2(0.0, 1.0)), ncKillHash21(i + vec2(1.0, 1.0)), u.x),
        u.y
    );
}

float ncKillFbm2(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * ncKillNoise2(p);
        p = p * 2.04 + vec2(17.1, 9.7);
        a *= 0.5;
    }
    return v / 0.9375;
}

vec3 ncKillBlackbody(float t) {
    t = clamp(t, 0.0, 1.45);
    vec3 c = vec3(0.42, 0.08, 0.01) * smoothstep(0.03, 0.28, t);
    c = mix(c, vec3(1.0, 0.32, 0.04), smoothstep(0.22, 0.58, t));
    c = mix(c, vec3(1.0, 0.72, 0.24), smoothstep(0.55, 0.92, t));
    c = mix(c, vec3(1.0, 0.96, 0.86), smoothstep(0.90, 1.32, t));
    return c * (0.25 + 2.35 * t * t) * step(0.02, t);
}

void main() {
    vec4 tex = texture(Sampler0, vUv);
    vec4 base = tex * vColor;

    float metallic = clamp(vMat.x, 0.0, 1.0);
    float roughness = clamp(vMat.y, 0.05, 1.0);
    float emissiveStr = vMat.z;
    float tintMask = clamp(vMat.w, 0.0, 1.0);
    int flags = int(vEmissive.w + 0.5);
    bool isPlasmaCore = (flags & 1) != 0;
    bool isFresnelAura = (flags & 2) != 0;
    bool isPulseGlow = (flags & 4) != 0;
    bool isUnlitSprite = (flags & 8) != 0;
    bool isCrystalGlass = (flags & 16) != 0;
    bool isKillFx = (flags & 32) != 0;

    if (isKillFx) {
        int fxMode = int(vEmissive.r * 255.0 + 0.5);
        float aux0 = vEmissive.g;
        float aux1 = vEmissive.b;
        float progress = clamp(LightTint.a, 0.0, 1.0);
        float opacity = clamp(ExtraParams.x, 0.0, 2.0);
        float intensity = max(0.2, ExtraParams.y);
        float paramA = ExtraParams.z;
        float paramB = ExtraParams.w;
        float time = AccentColor.a;
        bool isAdd = HurtColor.a > 0.5;
        vec3 colA = AccentColor.rgb;
        vec3 colB = LightTint.rgb;

        float nLenSqK = dot(vNormal, vNormal);
        vec3 NK = nLenSqK > 1.0e-12 ? vNormal * inversesqrt(nLenSqK) : vec3(0.0, 1.0, 0.0);
        if (!gl_FrontFacing) NK = -NK;
        float vLenSqK = dot(vViewPos, vViewPos);
        vec3 VK = vLenSqK > 1.0e-12 ? -vViewPos * inversesqrt(vLenSqK) : vec3(0.0, 0.0, 1.0);
        float NdotVK = clamp(dot(NK, VK), 0.0, 1.0);

        if (fxMode == 1) {
            // Drone motion-blurred twin-blade pusher propeller disc
            vec2 p = (vUv - vec2(0.5)) * 2.0;
            float r = length(p);
            if (r > 1.0) discard;
            float hub = 0.18;
            if (r < hub) {
                vec3 hubCol = mix(vec3(0.08, 0.085, 0.095), colA * 0.4, 0.22);
                OutColor = vec4(hubCol, opacity);
                return;
            }
            float rn = clamp((r - hub) / (1.0 - hub), 0.0, 1.0);
            float theta = atan(p.y, p.x);
            float w = mix(0.38, 0.13, rn);
            float blur = clamp(paramA, 0.05, 3.1415926 - w);
            float ph = mod(theta - paramB + blur, 3.1415926) - blur;
            float soft = 0.03 + 0.09 * (blur / 3.1415926);
            float blade = smoothstep(-blur - soft, -blur + soft, ph) * (1.0 - smoothstep(w - soft, w + soft, ph));
            float a = blade * (w / (w + blur)) * (1.0 - smoothstep(0.92, 1.0, rn));
            float spin = blur / 3.1415926;
            float tipRing = smoothstep(0.84, 0.92, rn) * (1.0 - smoothstep(0.92, 0.99, rn)) * 0.30 * spin;
            a = clamp(max(a, tipRing) * opacity, 0.0, 1.0);
            if (a < 0.008) discard;
            vec3 bladeCol = mix(vec3(0.05, 0.055, 0.062), vec3(0.26, 0.28, 0.30), smoothstep(0.82, 0.96, rn));
            OutColor = vec4(bladeCol, a);
            return;
        }

        if (fxMode == 2) {
            // Volumetric-style FBM fireball dome & cauliflower smoke plume
            vec2 p = (vUv - vec2(0.5)) * 2.0;
            float r = length(p);
            if (r > 1.05) discard;
            float seed = paramB;
            float heat = clamp(paramA, 0.0, 1.5);
            vec2 drift = vec2(seed * 3.7, -time * (0.32 + 0.25 * aux0));
            float big = ncKillFbm2(p * 2.2 + drift);
            float fine = ncKillNoise2(p * 5.8 + drift * 1.6 + vec2(seed * 11.3, 4.1));
            float erode = smoothstep(0.45, 1.0, progress) * 0.62;
            float shape = (1.0 - r) + (big - 0.5) * 0.56 + (fine - 0.5) * 0.26 - erode;
            float fill = smoothstep(0.0, 0.28, shape);
            if (fill < 0.006) discard;

            float core = 1.0 - smoothstep(0.0, 0.72, r);
            float litTop = clamp(0.48 - p.y * 0.45 + (big - 0.45) * 0.72, 0.14, 1.0);
            vec3 dustCol = mix(vec3(0.075, 0.070, 0.068), vec3(0.44, 0.39, 0.34), litTop);
            dustCol = mix(dustCol, vec3(0.05, 0.048, 0.046), clamp(core * 0.38 + aux1 * 0.55, 0.0, 1.0));
            float temp = heat * (0.35 + 0.85 * core + (big - 0.45) * 1.15 + (fine - 0.5) * 0.72);
            vec3 fireCol = ncKillBlackbody(temp);
            vec3 themedFire = mix(fireCol, colA * (0.65 + 1.55 * temp), clamp(aux1 * 0.35, 0.0, 0.45));
            float alpha = clamp(fill * opacity * (1.0 - smoothstep(0.75, 1.0, progress)), 0.0, 0.96);
            if (alpha < 0.005) discard;
            if (isAdd) {
                vec3 addCol = themedFire * (alpha * (0.58 + 0.8 * heat) * intensity);
                OutColor = vec4(addCol, alpha);
            } else {
                vec3 rgb = dustCol * (1.0 - 0.75 * smoothstep(0.20, 0.75, temp)) + themedFire * 0.74;
                rgb = rgb / (vec3(1.0) + rgb * 0.18);
                OutColor = vec4(rgb, alpha);
            }
            return;
        }

        if (fxMode == 3) {
            // TRUE 3D Parallax-Occluded Deep Blast Crater + Raised Blasted Rubble Rim + Long-Lasting Scorch Scar
            vec2 p = (vUv - vec2(0.5)) * 2.0;
            float r = length(p);
            if (r > 1.02) discard;
            float seed = paramB;
            float angle = atan(p.y, p.x);
            float fbm = ncKillFbm2(p * 3.8 + vec2(seed * 9.1, seed * 4.3));
            float fine = ncKillNoise2(p * 12.5 + vec2(seed * 5.7, 2.3));
            float streaks = ncKillFbm2(vec2(angle * 4.2 + seed, r * 3.0));
            float jagRim = 0.86 + 0.28 * ncKillFbm2(vec2(cos(angle) * 2.3 + seed, sin(angle) * 2.3 + seed * 1.4));
            float craterR = 0.42 * jagRim;

            // Compute tangent-space view ray for true 3D parallax pit depth from every viewing angle
            vec3 dp1 = dFdx(vViewPos);
            vec3 dp2 = dFdy(vViewPos);
            vec2 duv1 = dFdx(vUv);
            vec2 duv2 = dFdy(vUv);
            float det = duv1.x * duv2.y - duv2.x * duv1.y;
            float invDet = 1.0 / max(abs(det), 1.0e-5);
            float sgnDet = det >= 0.0 ? 1.0 : -1.0;
            vec3 tanU = (dp1 * duv2.y - dp2 * duv1.y) * (sgnDet * invDet);
            vec3 tanV = (-dp1 * duv2.x + dp2 * duv1.x) * (sgnDet * invDet);
            float tuLen = max(length(tanU), 1.0e-5);
            float tvLen = max(length(tanV), 1.0e-5);
            tanU /= tuLen;
            tanV /= tvLen;
            float ndv = max(dot(NK, VK), 0.22);
            vec2 viewTan = clamp(vec2(dot(VK, tanU), dot(VK, tanV)) / ndv, vec2(-2.2), vec2(2.2));

            // 7-step parallax raymarch DOWN into the rocky recessed crater bowl
            vec2 q = p;
            float pitDepth = 0.0;
            float rayDepth = 0.0;
            float rr = r / max(craterR, 0.05);
            float inside = 1.0 - smoothstep(0.90, 1.03, rr);
            if (inside > 0.01) {
                for (int s = 0; s < 7; s++) {
                    float qR = length(q) / max(craterR, 0.05);
                    float rockStep = 0.72 + 0.52 * ncKillFbm2(q * 5.2 + vec2(seed * 3.1, 1.7));
                    float bowl = max(0.0, 1.0 - qR * qR) * 0.36 * rockStep;
                    if (rayDepth >= bowl) {
                        pitDepth = bowl;
                        break;
                    }
                    rayDepth += 0.052;
                    q -= viewTan * 0.052;
                    pitDepth = bowl;
                }
            }

            // Ground block base color (passed in colB) + charred soot & scorched blast streaks
            vec3 groundTone = mix(vec3(0.28, 0.23, 0.17), colB, 0.65);
            float scorchEdge = r + (fbm - 0.5) * 0.34 - streaks * 0.20;
            float scorch = (1.0 - smoothstep(0.38, 0.98, scorchEdge)) * 0.88;

            // Raised jagged rubble rim (aux0 carries physical 3D rim elevation from mesh)
            float lipMask = (1.0 - smoothstep(0.94, 1.48, rr)) * (1.0 - inside);
            float rubble = ncKillFbm2(p * 9.5 + vec2(seed * 6.3, 4.1));
            vec3 sunDir = normalize(vec3(0.45, 0.82, 0.38));
            float rimShade = 0.38 + 0.62 * max(dot(NK, sunDir), 0.0);
            vec3 rimCol = groundTone * (0.42 + 0.52 * rubble) * rimShade;
            rimCol = mix(rimCol, vec3(0.045, 0.040, 0.036), smoothstep(0.32, 0.82, fbm + (1.0 - rr) * 0.35) * 0.68);

            // Deep parallax pit rock terraces & heavy ambient occlusion inside the blast hole
            float wallTex = ncKillFbm2(q * 8.5 + vec2(seed * 4.7, 9.2));
            float terrace = 0.65 + 0.35 * sin(pitDepth * 42.0 + wallTex * 4.5);
            float pitAo = exp(-pitDepth * 4.8);
            float wallShade = clamp(0.45 + 0.55 * dot(normalize(q + vec2(1.0e-4)), vec2(0.62, -0.78)), 0.16, 1.0);
            vec3 pitRock = mix(vec3(0.025, 0.022, 0.020), groundTone * 0.34 * terrace * wallShade, pitAo * (0.55 + 0.45 * wallTex));

            vec3 sootCol = vec3(0.032, 0.028, 0.026) * (0.75 + 0.50 * fine);
            vec3 baseCol = mix(sootCol, rimCol, clamp(lipMask * 0.92 + aux0 * 0.85, 0.0, 1.0));
            baseCol = mix(baseCol, pitRock, inside);

            // Cooling fractured magma cracks & smoldering embers deep in the blast floor
            float heat = clamp(paramA, 0.0, 1.4);
            float crackField = abs(ncKillFbm2(q * 6.8 + vec2(seed * 2.9, 5.1)) - 0.5);
            float cracks = (1.0 - smoothstep(0.0, 0.055, crackField)) * inside * heat;
            float emberNoise = ncKillNoise2(q * 15.0 + vec2(seed * 7.3, 2.1));
            float flicker = 0.72 + 0.28 * sin(time * 6.5 + emberNoise * 18.0);
            float ember = smoothstep(0.66, 0.88, emberNoise) * (inside * 0.95 + lipMask * 0.42) * heat;
            float moltenFloor = exp(-dot(q, q) * 9.5) * heat * heat * inside;
            vec3 fireGlow = mix(vec3(1.0, 0.36, 0.04), colA, clamp(aux1, 0.0, 0.80));
            vec3 emit = (fireGlow * (cracks * 2.2 + ember * 1.7 + moltenFloor * 1.6) + vec3(1.0, 0.84, 0.42) * cracks * heat * 0.9) * flicker * intensity;

            float alpha = clamp(max(scorch, max(inside * 0.97, max(lipMask * 0.92, aux0 * 0.95))) * opacity, 0.0, 0.98);
            if (alpha < 0.006 && length(emit) < 0.01) discard;
            vec3 finalRgb = baseCol + emit * 0.82;
            finalRgb = finalRgb / (vec3(1.0) + finalRgb * 0.16);
            OutColor = vec4(finalRgb, alpha);
            return;
        }

        if (fxMode == 4) {
            // TRUE RAYMARCHED INTERSTELLAR GARGANTUA 3D GRAVITATIONAL-LENSING BLACK HOLE
            vec2 uv = (vUv - vec2(0.5)) * 2.0;
            float uvLen = length(uv);
            if (uvLen > 1.0) discard;
            float seed = paramB;

            // Camera ray in tilted black hole frame (oblique 20-deg Interstellar view angle)
            vec3 ro = vec3(0.0, 0.0, 3.35);
            vec3 rd = normalize(vec3(uv * 1.48, -2.35));

            float tiltX = 0.30 + 0.05 * sin(time * 0.45 + seed);
            float tiltZ = 0.23;
            float cx = cos(tiltX), sx = sin(tiltX);
            float cz = cos(tiltZ), sz = sin(tiltZ);
            // Apply Z roll then X pitch tilt to ray origin and direction
            ro = vec3(ro.x * cz - ro.y * sz, ro.x * sz + ro.y * cz, ro.z);
            rd = vec3(rd.x * cz - rd.y * sz, rd.x * sz + rd.y * cz, rd.z);
            ro = vec3(ro.x, ro.y * cx - ro.z * sx, ro.y * sx + ro.z * cx);
            rd = vec3(rd.x, rd.y * cx - rd.z * sx, rd.y * sx + rd.z * cx);

            vec3 pos = ro;
            float rEH = 0.36;
            float minR = 10.0;
            bool hitEH = false;
            vec3 diskAccum = vec3(0.0);
            float diskAlpha = 0.0;

            for (int stepIdx = 0; stepIdx < 32; stepIdx++) {
                float r = length(pos);
                minR = min(minR, r);
                if (r < rEH) {
                    hitEH = true;
                    break;
                }
                if (r > 5.0 && dot(pos, rd) > 0.0) break;

                float dt = clamp(r * 0.145, 0.042, 0.27);
                // Schwarzschild photon geodesic deflection: bends background disk OVER & UNDER the sphere!
                vec3 grav = -pos * (0.31 / max(r * r * r, 0.018));
                rd = normalize(rd + grav * dt);
                vec3 nextPos = pos + rd * dt;

                float midY = 0.5 * (pos.y + nextPos.y);
                float diskThick = 0.062 + 0.042 * smoothstep(0.52, 1.85, r);
                bool crossed = (pos.y * nextPos.y <= 0.0);
                if (crossed || abs(midY) < diskThick) {
                    float frac = crossed ? clamp(abs(pos.y) / max(abs(pos.y - nextPos.y), 1.0e-5), 0.0, 1.0) : 0.5;
                    vec3 hitP = mix(pos, nextPos, frac);
                    float hr = length(hitP.xz);
                    if (hr > 0.46 && hr < 1.90) {
                        float ang = atan(hitP.z, hitP.x);
                        float kepler = ang + 3.9 / max(hr, 0.34) - time * (2.5 + 1.35 / max(hr, 0.42));
                        float turb1 = ncKillFbm2(vec2(cos(kepler) * 2.1 + seed, sin(kepler) * 2.1 + hr * 4.4));
                        float turb2 = ncKillFbm2(vec2(cos(kepler * 2.0) * 3.1 - time * 0.6, sin(kepler * 2.0) * 3.1 + hr * 7.8));
                        float rings = 0.52 + 0.48 * sin(hr * 28.0 - time * 3.2 + turb1 * 4.8);
                        float radial = smoothstep(0.46, 0.58, hr) * (1.0 - smoothstep(1.10, 1.90, hr));
                        float vertW = crossed ? 1.0 : exp(-pow(midY / max(diskThick * 0.55, 0.01), 2.0)) * 0.40;
                        float dens = radial * vertW * (0.28 + 0.72 * turb1 * (0.62 + 0.58 * turb2)) * rings;

                        // Relativistic Doppler beaming (approaching side glows incandescent white-hot)
                        float doppler = clamp(0.64 - 0.50 * (hitP.x / max(hr, 0.2)), 0.28, 1.48);
                        float innerHot = exp(-(hr - 0.46) * 4.2);
                        vec3 outerCol = mix(colB * 0.65, colA, clamp(turb1 * 0.88 + innerHot * 0.45, 0.0, 1.0));
                        vec3 incand = mix(vec3(1.0, 0.88, 0.68), vec3(1.0, 0.99, 0.96), clamp(innerHot * doppler, 0.0, 1.0));
                        vec3 plasma = mix(outerCol, incand, clamp(innerHot * 0.72 + max(0.0, doppler - 0.85) * 0.72, 0.0, 0.94));

                        float contrib = dens * doppler * (1.0 - diskAlpha * 0.72);
                        diskAccum += plasma * contrib * (1.20 + innerHot * 1.55);
                        diskAlpha = clamp(diskAlpha + dens * 0.78, 0.0, 0.98);
                    }
                }
                pos = nextPos;
            }

            // Razor-thin Einstein Photon Sphere ring hugging the pitch-black Event Horizon silhouette
            float photonRing = exp(-pow((minR - (rEH + 0.018)) / 0.025, 2.0)) * (hitEH ? 0.55 : 2.1);
            float corona = exp(-pow((minR - rEH) / 0.40, 2.0)) * 0.24;
            float edgeFade = 1.0 - smoothstep(0.76, 0.99, uvLen);
            vec3 photonCol = mix(colA, vec3(1.0, 0.97, 0.92), 0.72) * photonRing + mix(colB, colA, 0.5) * corona * edgeFade;
            vec3 glowRgb = (diskAccum + photonCol) * intensity;
            glowRgb = glowRgb / (vec3(1.0) + glowRgb * 0.34);

            if (hitEH) {
                // Solid pitch-black Event Horizon eating the world behind it + foreground plasma crossing in front!
                OutColor = vec4(glowRgb, clamp(opacity, 0.0, 1.0));
            } else {
                float a = clamp((diskAlpha + photonRing * 0.72 + corona * 0.55) * edgeFade * opacity, 0.0, 0.98);
                if (a < 0.006) discard;
                OutColor = vec4(glowRgb, a);
            }
            return;
        }

        if (fxMode == 5) {
            // Abyssal Void Parallax Ground Rift
            vec2 p = (vUv - vec2(0.5)) * 2.0;
            float r = length(p);
            if (r > 1.0) discard;
            float seed = paramB;
            float angle = atan(p.y, p.x);
            float jag = ncKillFbm2(vec2(cos(angle) * 2.4 + seed, sin(angle) * 2.4 + seed * 1.7));
            float openR = max(0.04, progress * (0.64 + 0.16 * (jag - 0.5)));
            float mouth = 1.0 - smoothstep(openR - 0.05, openR + 0.02, r);
            float rimBand = exp(-pow((r - openR) / 0.055, 2.0)) * smoothstep(0.02, 0.15, progress);

            float swirl1 = ncKillFbm2(vec2(angle * 3.0 + time * 1.2 + 2.2 / max(r, 0.15), r * 5.5 - time * 0.9));
            float swirl2 = ncKillFbm2(vec2(angle * 5.0 - time * 1.8, r * 9.0 + seed));
            float runes = smoothstep(0.76, 0.90, sin(angle * 12.0 + time * 1.2) * 0.5 + 0.5) * exp(-pow((r - openR * 1.14) / 0.045, 2.0));

            float crackRay = abs(sin(angle * 7.0 + jag * 4.2));
            float cracks = (1.0 - smoothstep(0.0, 0.08, crackRay)) * smoothstep(openR * 0.85, openR * 1.05, r) * (1.0 - smoothstep(openR, min(0.98, openR + 0.36 * paramA), r));

            if (!isAdd) {
                vec3 voidDepth = mix(vec3(0.012, 0.008, 0.022), colA * 0.28, swirl1 * swirl2 * smoothstep(0.0, openR, r));
                vec3 rgb = mix(vec3(0.04, 0.03, 0.06), voidDepth, mouth);
                rgb += colA * (rimBand * 0.85 + cracks * 0.55) * intensity;
                float a = clamp(max(mouth * 0.96, max(rimBand * 0.85, cracks * 0.80)) * opacity, 0.0, 0.98);
                if (a < 0.006) discard;
                OutColor = vec4(rgb, a);
            } else {
                vec3 glow = (colA * (rimBand * 1.35 + cracks * 0.85) + colB * (runes * 1.2 + swirl2 * mouth * 0.45)) * intensity * opacity;
                float a = clamp((rimBand + cracks + runes) * opacity, 0.0, 1.0);
                if (a < 0.005) discard;
                OutColor = vec4(glow, a);
            }
            return;
        }

        if (fxMode == 7) {
            // Charred composite drone wreckage with procedural soot & glowing molten torn edges
            float soot = ncKillFbm2(vUv * 7.5 + vec2(paramB * 5.0, aux1 * 11.0));
            vec3 L = normalize(vec3(0.45, 0.80, 0.42));
            float diff = 0.35 + 0.65 * max(dot(NK, L), 0.0);
            float spec = pow(max(dot(NK, normalize(L + VK)), 0.0), 26.0) * 0.25;
            vec3 hullCol = base.rgb * mix(vec3(1.0), colA, tintMask * 0.72);
            // Darken with explosion soot & darker inner composite face
            float sootMask = smoothstep(0.32, 0.78, soot);
            hullCol *= mix(0.55, 0.16, sootMask) * (gl_FrontFacing ? 1.0 : 0.48);
            vec3 lit = hullCol * diff + vec3(spec) * (1.0 - sootMask * 0.7);
            // Fiery cooling molten tear-edge along jagged perimeter (aux0 = edge proximity 0..1)
            float heat = clamp(paramA, 0.0, 1.0);
            float jagEdge = clamp(aux0 + (soot - 0.5) * 0.28, 0.0, 1.0);
            float emberEdge = pow(smoothstep(0.42, 1.0, jagEdge), 2.2) * heat;
            float flicker = 0.74 + 0.26 * sin(time * 10.0 + soot * 14.0);
            vec3 molten = vec3(1.0, 0.34, 0.05) * emberEdge * 2.4 * flicker
                + vec3(1.0, 0.82, 0.42) * pow(emberEdge, 3.0) * 1.5;
            float spots = smoothstep(0.76, 0.92, ncKillNoise2(vUv * 15.0 + vec2(paramB * 3.0, 7.0))) * heat * heat;
            molten += vec3(1.0, 0.32, 0.04) * spots * 0.9 * flicker;
            vec3 outRgb = lit + molten * intensity;
            outRgb = outRgb / (vec3(1.0) + outRgb * 0.20);
            OutColor = vec4(outRgb, opacity);
            return;
        }

        if (fxMode == 8) {
            // 3D Pixelated Charred Cinder & Cooling Cremation Ash Voxel (Pyre body disintegration + Drone sparks)
            vec2 pxUv = floor(vUv * 4.0) / 4.0;
            float pxH = ncKillHash21(pxUv * 13.0 + vec2(paramB * 7.3, aux1 * 11.1));
            vec3 L = normalize(vec3(0.42, 0.84, 0.36));
            float diff = 0.42 + 0.58 * max(dot(NK, L), 0.0);

            // Transition from pitch-black charred body crust -> pale grey flaking cremation ash
            float ashMix = smoothstep(0.18, 0.78, progress);
            vec3 charCol = mix(vec3(0.055, 0.048, 0.046), vec3(0.14, 0.125, 0.12), pxH);
            vec3 ashCol = mix(vec3(0.46, 0.44, 0.42), vec3(0.76, 0.74, 0.70), pxH);
            vec3 bodyRgb = mix(charCol, ashCol, ashMix) * diff;

            // Incandescent burning ember edge cooling along voxel corners & pixels
            vec2 edgeDist = min(vUv, vec2(1.0) - vUv);
            float border = 1.0 - step(0.24, min(edgeDist.x, edgeDist.y));
            float heat = clamp(paramA, 0.0, 1.4);
            float hotMask = clamp(border * 0.85 + step(0.56 - heat * 0.28, pxH) * 0.75, 0.0, 1.0);
            float flicker = 0.82 + 0.18 * sin(time * 14.0 + paramB * 9.0 + pxH * 12.0);
            vec3 fireCol = ncKillBlackbody(heat * (0.65 + 0.55 * pxH));
            fireCol = mix(fireCol, colA * (0.9 + 1.1 * heat), clamp(aux0 * 0.32, 0.0, 0.40));
            vec3 outRgb = bodyRgb + fireCol * (hotMask * heat * flicker * intensity);
            outRgb = outRgb / (vec3(1.0) + outRgb * 0.18);
            OutColor = vec4(outRgb, clamp(opacity, 0.0, 1.0));
            return;
        }

        if (fxMode == 9) {
            // Crisp 16x24 Minecraft-Style Pixel-Art Incineration Flame Tongue (zero soapy blur!)
            vec2 grid = vec2(16.0, 24.0);
            vec2 cell = floor(vUv * grid);
            vec2 gv = (cell + vec2(0.5)) / grid;
            float tick = floor(time * 14.0 + paramB * 7.0);

            float cx = abs(gv.x - 0.5) * 2.0; // 0 at center, 1 at side edges
            float y = gv.y;                   // 0 at base, 1 at top tip
            // Quantized rising flame columns in discrete Minecraft pixel steps
            float colWave = ncKillNoise2(vec2(cell.x * 0.34 + paramB * 3.1, cell.y * 0.24 - tick * 0.42));
            float fineBit = ncKillHash21(vec2(cell.x + paramB * 11.0, cell.y - tick));
            float taper = mix(0.88, 0.12, pow(y, 0.82));
            float flameVal = (taper - cx) + (colWave - 0.46) * 0.62 + (fineBit - 0.5) * 0.16 - progress * 0.35;

            // Detached 1-pixel rising fire sparks near top crest
            float topSpark = step(0.45, y) * step(y, 0.96) * step(cx, 0.55) * step(0.92, fineBit) * (1.0 - progress);
            if (flameVal <= 0.04 && topSpark < 0.5) discard;

            // Stepped crisp 4-band Minecraft fire palette (white-gold core -> gold -> orange -> ember red)
            float temp = clamp(flameVal * 1.65 + (1.0 - y) * 0.45 + topSpark * 0.55, 0.0, 1.35);
            vec3 fCol;
            if (temp > 0.96) {
                fCol = vec3(1.0, 0.97, 0.78);
            } else if (temp > 0.66) {
                fCol = mix(vec3(1.0, 0.76, 0.18), colB, 0.25);
            } else if (temp > 0.34) {
                fCol = mix(vec3(1.0, 0.36, 0.05), colA, 0.35);
            } else {
                fCol = mix(vec3(0.72, 0.14, 0.03), colA * 0.65, 0.30);
            }
            float baseFade = step(0.03, y) * (1.0 - smoothstep(0.78, 1.0, progress));
            float a = clamp((flameVal > 0.04 ? 0.94 : 0.85) * opacity * baseFade, 0.0, 0.96);
            if (a < 0.01) discard;
            vec3 outRgb = fCol * (0.95 + 0.35 * intensity);
            outRgb = outRgb / (vec3(1.0) + outRgb * 0.16);
            OutColor = vec4(outRgb, a);
            return;
        }

        if (fxMode == 10 || fxMode == 11 || fxMode == 12) {
            // Hardware depth-tested 16x16 Pixel-Art Terrain Block Tile (ZERO flicker, ZERO entity overlap!)
            // paramA/paramB = tile block center offset (dx, dz) from effect center; intensity = radius;
            // progress = heat (0..1); HurtColor.r = seed/100; HurtColor.g = extra (ashBuild / open01)
            vec2 pix = floor(clamp(vUv, vec2(0.0), vec2(0.9999)) * 16.0);
            vec2 localXZ = (pix + vec2(0.5)) / 16.0 - vec2(0.5);
            vec2 relXZ = vec2(paramA, paramB) + localXZ;
            float radius = max(intensity, 0.5);
            float dist = length(relXZ);
            float normR = dist / radius;
            if (normR > 1.24) discard;

            float seed = HurtColor.r * 100.0;
            float extra = clamp(HurtColor.g, 0.0, 1.0);
            float heat = clamp(progress, 0.0, 1.0);
            float effAlpha = clamp(opacity, 0.0, 1.0);
            if (effAlpha < 0.008) discard;

            vec2 texelId = floor(relXZ * 16.0 + vec2(0.5));
            float pxH = ncKillHash21(texelId + vec2(seed * 3.1, seed * 2.3 + 1.7));
            float pxH2 = ncKillHash21(texelId + vec2(9.4 + seed, 5.2 + seed * 1.3));
            vec2 cellId = floor(texelId * 0.5);
            float coarseN = ncKillNoise2(cellId * 0.19 + vec2(seed * 2.3, seed * 1.7));
            float medN = ncKillNoise2(cellId * 0.44 + vec2(4.1, seed * 3.1));

            float ang = dist > 0.03 ? atan(relXZ.y, relXZ.x) : 0.0;
            float rayFade = smoothstep(0.06, 0.28, dist);

            if (fxMode == 10) {
                // ===== DRONE HE BLAST CRATER (radial shrapnel soot rays + shattered rock cracks) =====
                float ray1 = sin(ang * 7.0 + seed * 2.1 + medN * 1.1) * 0.5 + 0.5;
                float ray2 = sin(ang * 13.0 - seed * 3.7) * 0.5 + 0.5;
                float rayBoost = (pow(ray1, 2.3) * 0.72 + pow(ray2, 3.2) * 0.35) * rayFade;

                float crackW1 = abs(sin(ang * 5.0 + seed * 4.3 + coarseN * 2.6));
                float isCrack = step(crackW1, 0.078) * step(0.16, normR) * step(normR, 0.94) * rayFade;
                float crackW2 = abs(sin(ang * 9.0 - seed * 1.9 + medN * 2.2));
                isCrack = max(isCrack, step(crackW2, 0.056) * step(0.24, normR) * step(normR, 0.68) * rayFade);

                float blastDist = normR - rayBoost * 0.28 + (coarseN - 0.5) * 0.24 + (pxH - 0.5) * 0.13;
                float inPit = step(blastDist, 0.32);
                float inRubble = step(blastDist, 0.66) * (1.0 - inPit);
                float inRays = step(blastDist, 0.98) * (1.0 - step(blastDist, 0.66))
                    * step(0.32 + (normR - 0.62) * 0.75 - rayBoost * 0.35, pxH);
                float outerSpeck = step(0.92, normR) * step(normR, 1.20)
                    * step(0.76 + (normR - 0.92) * 0.75 - rayBoost * 0.25, pxH);

                if (max(inPit, max(inRubble, max(inRays, max(outerSpeck, isCrack)))) < 0.5) discard;

                vec3 rgb;
                float a;
                if (inPit > 0.5) {
                    rgb = (pxH < 0.35) ? vec3(0.032, 0.030, 0.035)
                        : ((pxH < 0.75) ? vec3(0.062, 0.060, 0.066) : vec3(0.11, 0.105, 0.112));
                    a = 0.95;
                } else if (isCrack > 0.5) {
                    rgb = vec3(0.022, 0.020, 0.025);
                    a = 0.90;
                } else if (inRubble > 0.5) {
                    rgb = (pxH2 < 0.35) ? vec3(0.075, 0.072, 0.078)
                        : ((pxH2 < 0.72) ? mix(colB * 0.28, vec3(0.14, 0.135, 0.14), 0.68)
                        : vec3(0.20, 0.195, 0.19));
                    a = 0.84;
                } else if (inRays > 0.5) {
                    rgb = vec3(0.085, 0.082, 0.088);
                    a = 0.70;
                } else {
                    rgb = vec3(0.10, 0.095, 0.095);
                    a = 0.56;
                }

                // Brief hot blast flash ONLY in deepest pit & inner cracks (cools rapidly!)
                if (heat > 0.03 && (inPit > 0.5 || (isCrack > 0.5 && normR < 0.46))) {
                    float spark = step(0.68 - heat * 0.24, pxH2);
                    float flk = 0.78 + 0.22 * sin(time * 9.0 + pxH * 24.0);
                    vec3 hotCol = (pxH > 0.82 && heat > 0.55) ? vec3(1.0, 0.86, 0.42) : vec3(1.0, 0.34, 0.05);
                    rgb += hotCol * (spark * heat * 0.95 * flk);
                }
                OutColor = vec4(rgb, a * effAlpha);
                return;
            }

            if (fxMode == 11) {
                // ===== PYRE CREMATION ASH MOUND & BLINKING PIXEL COALS =====
                float ashSpread = 0.50 + 0.50 * extra;
                float ashDist = normR + (coarseN - 0.5) * 0.30 + (pxH - 0.5) * 0.15;
                float inAsh = step(ashDist, 0.52 * ashSpread);
                float inChar = step(ashDist, 0.86 * ashSpread) * (1.0 - inAsh);
                float ashDust = step(ashDist, 1.10 * ashSpread) * (1.0 - step(ashDist, 0.86 * ashSpread))
                    * step(0.62, pxH);
                if (max(inAsh, max(inChar, ashDust)) < 0.5) discard;

                vec3 rgb;
                float a;
                if (inAsh > 0.5) {
                    rgb = (pxH < 0.22) ? vec3(0.32, 0.30, 0.29)
                        : ((pxH < 0.52) ? vec3(0.55, 0.53, 0.50)
                        : ((pxH < 0.82) ? vec3(0.71, 0.69, 0.66) : vec3(0.83, 0.81, 0.78)));
                    a = 0.94;
                } else if (inChar > 0.5) {
                    rgb = (pxH2 < 0.42) ? vec3(0.075, 0.064, 0.058)
                        : ((pxH2 < 0.76) ? vec3(0.135, 0.118, 0.110) : vec3(0.48, 0.46, 0.44));
                    a = 0.80;
                } else {
                    rgb = vec3(0.64, 0.62, 0.60);
                    a = 0.54;
                }

                // Discrete single-pixel hot glowing coals cooling into grey ash
                if (heat > 0.02 && ashDist < 0.72 * ashSpread) {
                    float coalTh = 0.82 - clamp(heat * 0.28, 0.0, 0.34);
                    if (pxH2 > coalTh) {
                        float pulse = 0.58 + 0.42 * sin(time * (4.2 + pxH * 5.0) + pxH2 * 31.0);
                        float cTemp = clamp((pxH2 - coalTh) / max(1.0 - coalTh, 0.05) * heat * 1.25, 0.0, 1.3);
                        vec3 coalRgb = (cTemp > 0.80) ? vec3(1.0, 0.90, 0.52)
                            : mix(vec3(0.96, 0.26, 0.03), colA, 0.25);
                        rgb = mix(rgb, coalRgb * (1.05 + 0.55 * pulse), clamp(cTemp * pulse, 0.0, 1.0));
                    }
                }
                OutColor = vec4(rgb, a * effAlpha);
                return;
            }

            // ===== fxMode == 12: ABYSS CLEAN PIXEL-ART VOID RIFT ON GROUND BLOCKS =====
            float open01 = extra;
            float mouthR = max(0.05, open01 * 0.52) + (coarseN - 0.5) * 0.14 + (pxH - 0.5) * 0.04;
            float inMouth = step(normR, mouthR);
            float inLip = step(mouthR, normR) * step(normR, mouthR + 0.075);
            float inCrust = step(mouthR + 0.075, normR) * step(normR, mouthR + 0.28 + (medN - 0.5) * 0.14);
            float vCrack = abs(sin(ang * 6.0 + seed * 3.3 + coarseN * 2.8));
            float isVoidCrack = step(vCrack, 0.068) * step(mouthR, normR) * step(normR, 0.98 * open01 + 0.08) * rayFade;

            if (max(inMouth, max(inLip, max(inCrust, isVoidCrack))) < 0.5) discard;

            vec3 rgb;
            float a;
            if (inMouth > 0.5) {
                float tick = floor(time * 6.0);
                float spk = ncKillHash21(texelId + vec2(tick * 0.19, -tick * 0.23));
                float rimDepth = smoothstep(mouthR * 0.55, mouthR, normR);
                rgb = vec3(0.012, 0.010, 0.020);
                if (spk > 0.93) {
                    rgb += colA * (0.38 + 0.35 * rimDepth);
                } else if (pxH > 0.78) {
                    rgb += colA * (0.10 * rimDepth);
                }
                a = 0.98;
            } else if (inLip > 0.5) {
                rgb = mix(vec3(0.05, 0.04, 0.09), colA * 0.85, (pxH > 0.55) ? 0.68 : 0.35);
                a = 0.92;
            } else if (isVoidCrack > 0.5) {
                float cPulse = 0.68 + 0.32 * sin(time * 4.5 - normR * 7.0 + seed);
                rgb = mix(vec3(0.02, 0.015, 0.035), colA * (0.78 * cPulse), (pxH > 0.48) ? 0.65 : 0.22);
                a = 0.88;
            } else {
                rgb = (pxH2 < 0.40) ? vec3(0.045, 0.038, 0.068) : vec3(0.095, 0.082, 0.135);
                a = 0.78 * (1.0 - smoothstep(mouthR + 0.16, mouthR + 0.38, normR) * 0.45);
            }
            OutColor = vec4(rgb, a * effAlpha);
            return;
        }

        if (fxMode == 13) {
            // Razor-sharp Minecraft-native interlocking pixel-art forged iron chain (crossed X-planes!)
            // paramA = world chain length in blocks; aux0 = 0.0 (plane A) or 1.0 (plane B, +0.5 link phase!)
            float chainLen = max(paramA, 0.25);
            float linkPhase = aux0 > 0.5 ? 0.5 : 0.0;
            float linksTotal = chainLen * 2.35;
            float vy = vUv.y * linksTotal + linkPhase;
            float linkIdx = floor(vy);
            float ly = fract(vy);

            // Crisp 6x10 Minecraft pixel grid per chain link (ZERO GL_LINEAR blur!)
            int gx = int(floor(clamp(vUv.x, 0.0, 0.9999) * 6.0));
            int gy = int(floor(clamp(ly, 0.0, 0.9999) * 10.0));

            // Crossed interlocking link silhouette:
            // Plane shows full hollow iron oval (rows 0..7) + thin perpendicular connector bar (rows 6..9)
            bool onOuter = (gx == 1 || gx == 4) && (gy >= 1 && gy <= 6);
            bool onCap = (gx >= 2 && gx <= 3) && (gy == 0 || gy == 7);
            bool onConnector = (gx == 2 || gx == 3) && (gy == 8 || gy == 9);
            if (!onOuter && !onCap && !onConnector) discard;

            // Crisp Minecraft forged dark-iron pixel shading (subtle specular highlight on left/top edge)
            vec3 L = normalize(vec3(0.45, 0.82, 0.36));
            float diff = 0.42 + 0.58 * max(dot(NK, L), 0.0);
            float spec = pow(max(dot(NK, normalize(L + VK)), 0.0), 28.0) * 0.28;
            float nBit = ncKillHash21(vec2(float(gx) + linkIdx * 3.0, float(gy) + aux0 * 7.0));

            vec3 ironCol;
            if (onConnector) {
                ironCol = vec3(0.11, 0.125, 0.16);
            } else if (gx == 1 || gy == 0) {
                // Crisp 1-pixel forged steel highlight rim
                ironCol = mix(vec3(0.30, 0.34, 0.42), vec3(0.42, 0.47, 0.56), nBit);
            } else if (gx == 4 || gy == 7) {
                // Deep dark forged shadow edge
                ironCol = vec3(0.10, 0.115, 0.145);
            } else {
                ironCol = mix(vec3(0.19, 0.215, 0.27), vec3(0.25, 0.28, 0.35), nBit);
            }
            vec3 lit = ironCol * diff + vec3(spec) * 0.55;
            // Subtle dark abyssal glint only on top knuckle edge (zero cheap neon!)
            if (gy == 0 && gx == 2) {
                lit += colA * (0.16 * intensity);
            }
            OutColor = vec4(lit, clamp(opacity, 0.0, 1.0));
            return;
        }
    }

    if (base.a <= 0.004) discard;

    if (isUnlitSprite) {
        float opacity = clamp(ExtraParams.x, 0.0, 2.0);
        float glowGain = max(0.2, ExtraParams.y);
        float critFlash = clamp(ExtraParams.z, 0.0, 1.0);
        float gradAngle = ExtraParams.w;

        vec2 centered = vUv - vec2(0.5);
        float gradT = clamp(dot(centered, vec2(cos(gradAngle), sin(gradAngle))) * 1.45 + 0.5, 0.0, 1.0);
        vec3 gradCol = mix(AccentColor.rgb, LightTint.rgb, gradT);

        float hitT = clamp(LightTint.a, 0.0, 1.0);
        gradCol = mix(gradCol, HurtColor.rgb, hitT * 0.88);

        float coreHeat = smoothstep(0.64, 0.98, tex.r);
        vec3 hotCol = mix(gradCol, vec3(1.0, 0.99, 1.0), clamp(coreHeat * 0.82 + critFlash * 0.72, 0.0, 1.0));
        float alpha = clamp(base.a * opacity, 0.0, 1.0);
        if (alpha <= 0.002) discard;

        float intensity = (0.76 + coreHeat * 0.54 + critFlash * 0.65) * glowGain;
        if (HurtColor.a > 0.5) {
            vec3 rgb = hotCol * (alpha * intensity);
            OutColor = vec4(rgb, alpha);
        } else {
            vec3 rgb = hotCol * (0.86 + coreHeat * 0.24 + critFlash * 0.45);
            rgb = rgb / (vec3(1.0) + rgb * 0.18);
            OutColor = vec4(rgb, alpha);
        }
        return;
    }

    float nLenSq = dot(vNormal, vNormal);
    vec3 N = nLenSq > 1.0e-12 ? vNormal * inversesqrt(nLenSq) : vec3(0.0, 1.0, 0.0);
    if (!gl_FrontFacing) N = -N;
    float vLenSq = dot(vViewPos, vViewPos);
    vec3 V = vLenSq > 1.0e-12 ? -vViewPos * inversesqrt(vLenSq) : vec3(0.0, 0.0, 1.0);
    float NdotV = clamp(dot(N, V), 0.0, 1.0);

    if (isCrystalGlass) {
        float opacity = clamp(ExtraParams.x, 0.0, 1.5);
        float glowGain = max(0.2, ExtraParams.y);
        float critFlash = clamp(ExtraParams.z, 0.0, 1.0);
        float hitT = clamp(LightTint.a, 0.0, 1.0);

        float oneMinusNdotV = 1.0 - NdotV;
        float fresnel = pow(oneMinusNdotV, 2.05);
        float rimSharp = pow(oneMinusNdotV, 4.0);

        vec3 Lkey = normalize(vec3(0.42, 0.82, 0.39));
        vec3 Lfill = normalize(vec3(-0.65, 0.30, 0.69));
        vec3 Hkey = normalize(Lkey + V);
        vec3 Hfill = normalize(Lfill + V);
        float spec = pow(max(0.0, dot(N, Hkey)), 96.0) * 1.65 + pow(max(0.0, dot(N, Hfill)), 48.0) * 0.65;
        float facet = 0.48 + 0.52 * max(0.0, dot(N, Lkey));

        vec3 baseTint = mix(AccentColor.rgb, LightTint.rgb, clamp(N.y * 0.5 + 0.5, 0.0, 1.0));
        baseTint = mix(baseTint, HurtColor.rgb, hitT * 0.85);

        vec3 bodyCol = baseTint * (0.36 + 0.64 * facet) + baseTint * (fresnel * 1.15 * glowGain);
        bodyCol += mix(baseTint, vec3(1.0, 0.99, 1.0), 0.78) * (rimSharp * 1.25 * glowGain + spec * 1.1 + critFlash * 0.95);

        if (HurtColor.a > 0.5) {
            float auraA = clamp(base.a * (0.28 + 0.72 * fresnel) * opacity, 0.0, 0.95);
            if (auraA <= 0.002) discard;
            OutColor = vec4(bodyCol * (auraA * 0.72 * glowGain), auraA);
        } else {
            float glassA = clamp(base.a * mix(0.46, 0.96, fresnel * 0.85 + rimSharp * 0.45) * opacity, 0.0, 0.98);
            if (glassA <= 0.002) discard;
            bodyCol = bodyCol / (vec3(1.0) + bodyCol * 0.22);
            OutColor = vec4(bodyCol, glassA);
        }
        return;
    }

    float time = AccentColor.a;
    vec3 accent = AccentColor.rgb;
    float pulse = isPulseGlow ? (0.93 + 0.07 * sin(time * 9.5 + vViewPos.y * 14.0)) : 1.0;

    if (HurtColor.a > 0.5 || isFresnelAura) {
        float edgeFalloff = pow(NdotV, 1.55);
        vec3 glowCol = mix(base.rgb * max(vEmissive.rgb, vec3(0.25)), accent, tintMask);
        float strength = max(0.55, emissiveStr * 0.55) * pulse * ExtraParams.x;
        float alpha = clamp(base.a * edgeFalloff * 1.15, 0.0, 0.92);
        if (alpha <= 0.003) discard;
        vec3 outRgb = glowCol * (alpha * strength);
        OutColor = vec4(outRgb, alpha);
        return;
    }

    vec3 albedo = mix(base.rgb, base.rgb * accent, tintMask * (isPlasmaCore ? 0.45 : 0.85));

    vec3 Lkey = normalize(vec3(0.45, 0.78, 0.43));
    vec3 Lfill = normalize(vec3(-0.62, 0.28, 0.73));
    vec3 Lrim = normalize(vec3(0.10, 0.48, -0.87));

    float diffKey = max(0.0, dot(N, Lkey));
    float diffFill = max(0.0, dot(N, Lfill));
    float oneMinusNdotV = 1.0 - NdotV;
    float rimTerm = pow(oneMinusNdotV, 2.6);
    float hemi = 0.55 + 0.45 * N.y;

    vec3 Hkey = normalize(Lkey + V);
    vec3 Hfill = normalize(Lfill + V);
    float shininess = mix(140.0, 8.0, roughness * roughness);
    float specKey = pow(max(0.0, dot(N, Hkey)), shininess);
    float specFill = pow(max(0.0, dot(N, Hfill)), shininess * 0.6) * 0.45;

    vec3 F0 = mix(vec3(0.04), albedo, metallic);
    float fresnelTerm = oneMinusNdotV * oneMinusNdotV;
    fresnelTerm *= fresnelTerm;
    vec3 fresnel = F0 + (vec3(1.0) - F0) * fresnelTerm;

    vec3 worldLight = max(LightTint.rgb, vec3(0.14));
    vec3 diffuseLit = albedo * (1.0 - metallic * 0.62) * (0.34 * hemi + 0.72 * diffKey + 0.24 * diffFill);
    vec3 specEnv = mix(vec3(0.18, 0.22, 0.28), vec3(0.88, 0.92, 1.0), clamp(N.y * 0.5 + 0.5, 0.0, 1.0));
    vec3 specLit = (specKey * 1.35 + specFill) * fresnel * mix(1.0, 1.9, metallic)
        + fresnel * specEnv * metallic * (0.42 * (1.0 - roughness * 0.65));
    vec3 rimLit = (vec3(0.16, 0.20, 0.26) + accent * 0.14 * tintMask) * rimTerm * (0.35 + 0.45 * max(0.0, dot(N, Lrim)));

    vec3 lit = (diffuseLit + specLit + rimLit) * worldLight;

    if (emissiveStr > 0.01) {
        vec3 emCol = mix(vEmissive.rgb, accent, tintMask);
        if (isPlasmaCore) {
            vec3 hotCore = mix(accent, vec3(1.0, 0.99, 1.0), smoothstep(0.18, 0.72, NdotV));
            emCol = hotCore;
        }
        lit += emCol * (emissiveStr * 0.78 * pulse * ExtraParams.y);
    }

    if (LightTint.a > 0.001) {
        lit = mix(lit, HurtColor.rgb, clamp(LightTint.a, 0.0, 0.75));
    }

    lit = lit / (vec3(1.0) + lit * 0.22);
    OutColor = vec4(lit, base.a);
}
