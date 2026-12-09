float ncMbIgn(vec2 px, float phase) {
    vec2 p = px + vec2(phase * 37.0, phase * 17.0);
    return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

float ncMbHash3(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.x + p.y) * p.z);
}

float ncMbNoise3(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float n000 = ncMbHash3(i);
    float n100 = ncMbHash3(i + vec3(1.0, 0.0, 0.0));
    float n010 = ncMbHash3(i + vec3(0.0, 1.0, 0.0));
    float n110 = ncMbHash3(i + vec3(1.0, 1.0, 0.0));
    float n001 = ncMbHash3(i + vec3(0.0, 0.0, 1.0));
    float n101 = ncMbHash3(i + vec3(1.0, 0.0, 1.0));
    float n011 = ncMbHash3(i + vec3(0.0, 1.0, 1.0));
    float n111 = ncMbHash3(i + vec3(1.0, 1.0, 1.0));
    float nx00 = mix(n000, n100, f.x);
    float nx10 = mix(n010, n110, f.x);
    float nx01 = mix(n001, n101, f.x);
    float nx11 = mix(n011, n111, f.x);
    return mix(mix(nx00, nx10, f.y), mix(nx01, nx11, f.y), f.z);
}

float ncMbFbm3(vec3 p) {
    float v = 0.0;
    float a = 0.52;
    for (int i = 0; i < 3; i++) {
        v += a * ncMbNoise3(p);
        p = p * 2.07 + vec3(7.3, 3.1, 11.9);
        a *= 0.5;
    }
    return v;
}

vec3 ncMbSrgbToLinear(vec3 c) {
    vec3 cl = max(c, vec3(0.0));
    return cl * cl;
}

vec3 ncMbLinearToSrgb(vec3 c) {
    return sqrt(max(c, vec3(0.0)));
}

void main() {
    vec4 centerSample = textureLod(Sampler0, texCoord, 0.0);
    float rawDepth = textureLod(Sampler1, texCoord, 0.0).r;
    bool isSky = depthIsFar(rawDepth);
    vec3 outRgb = centerSample.rgb;

    // 1. Optional camera motion blur
    if (BlurScale > 0.0001 && (!isSky || BlurSky >= 0.5)) {
        float clipZ = ndcDepth(rawDepth);
        vec4 curClip = vec4(texCoord * 2.0 - 1.0, clipZ, 1.0);
        vec4 prevClip = ReprojMat * curClip;
        if (prevClip.w > 0.0001) {
            vec2 prevUv = (prevClip.xy / prevClip.w) * 0.5 + 0.5;
            vec2 velocity = (prevUv - texCoord) * BlurScale;
            float speed = length(velocity);
            if (speed >= 0.00045) {
                float limited = (speed * MaxSpan) / (speed + MaxSpan);
                vec2 span = velocity * (limited / speed);

                int tapCount = clamp(int(SampleCount + 0.5), 4, 16);
                float jitter = ncMbIgn(gl_FragCoord.xy, FramePhase) - 0.5;
                bool revZ = depthIsReversed();
                float centerProx = revZ ? rawDepth : (1.0 - rawDepth);

                vec3 accum = vec3(0.0);
                float totalWeight = 0.0;
                for (int i = 0; i < 16; ++i) {
                    if (i >= tapCount) break;
                    float frac = ((float(i) + 0.5 + jitter) / float(tapCount)) - 0.5;
                    vec2 sampleUv = clamp(texCoord + span * frac, vec2(0.0005), vec2(0.9995));
                    vec3 sRgb = textureLod(Sampler0, sampleUv, 0.0).rgb;
                    vec3 sLin = ncMbSrgbToLinear(sRgb);

                    float distNorm = abs(frac) * 2.0;
                    float w = 1.0 - 0.25 * distNorm * distNorm;
                    if (!isSky) {
                        float sampleDepth = textureLod(Sampler1, sampleUv, 0.0).r;
                        if (depthIsFar(sampleDepth)) {
                            w *= 0.45;
                        } else {
                            float sampleProx = revZ ? sampleDepth : (1.0 - sampleDepth);
                            float relDiff = abs(sampleProx - centerProx) / max(max(sampleProx, centerProx), 0.0002);
                            w *= 1.0 - 0.65 * smoothstep(0.45, 0.85, relDiff);
                        }
                    }
                    accum += sLin * w;
                    totalWeight += w;
                }
                if (totalWeight > 0.0001) {
                    outRgb = ncMbLinearToSrgb(accum / totalWeight);
                }
            }
        }
    }

    int dCount = clamp(int(KillCounts.x + 0.5), 0, 4);
    int sCount = clamp(int(KillCounts.y + 0.5), 0, 4);
    float killTime = KillCounts.w;

    // Reconstruct exact camera-relative 3D position once (double-precision aligned with KillScan0[i].xyz)
    bool needWorldPos = !isSky && (dCount > 0 || sCount > 0);
    vec3 relPos = needWorldPos ? relativePosFromDepth(texCoord, rawDepth) : vec3(0.0);
    float pixelDist = needWorldPos ? length(relPos) : 1.0e5;

    // 2. Multi-slot pure optical gravitational lensing (up to 4 Singularities) & subtle blast shimmer
    if (dCount > 0) {
        float aspect = max(KillCam.w, 0.1);
        vec2 totalOffset = vec2(0.0);
        vec2 totalChroma = vec2(0.0);
        float maxMix = 0.0;

        for (int i = 0; i < 4; i++) {
            if (i >= dCount) break;
            vec4 kd0 = KillDistort0[i];
            vec4 kd1 = KillDistort1[i];
            float str = kd0.w;
            if (str <= 0.0002) continue;

            vec2 d = texCoord - kd0.xy;
            d.x *= aspect;
            float dist = length(d);
            float originDist = kd0.z;
            float depthAllow = isSky ? 1.0 : smoothstep(originDist - 1.4, originDist - 0.15, pixelDist);
            if (depthAllow <= 0.01) continue;

            if (kd1.y < 0.0) {
                // Smooth Schwarzschild gravitational lensing bend (gradual ramp-in, zero abrupt snap)
                float lensR = max(abs(kd1.y), 0.008);
                if (dist < lensR * 3.4) {
                    vec2 dir = dist > 1.0e-5 ? d / dist : vec2(0.0);
                    vec2 tangent = vec2(-dir.y, dir.x);
                    float falloff = exp(-pow(max(dist - lensR * 0.40, 0.0) / max(lensR * 1.15, 0.02), 2.0));
                    float bend = (str * depthAllow * falloff * lensR) / max(dist + lensR * 0.48, 0.045);
                    vec2 off = (-dir * bend * 1.30 + tangent * bend * 0.22);
                    off.x /= aspect;
                    totalOffset += off;

                    float chromaAmt = kd1.w * falloff * depthAllow * smoothstep(0.0, 0.014, str);
                    vec2 ch = dir * (chromaAmt * 0.0022);
                    ch.x /= aspect;
                    totalChroma += ch;

                    float m = smoothstep(0.0, 0.008, str) * depthAllow * falloff;
                    maxMix = max(maxMix, m);
                }
            } else {
                // Subtle localized blast air-shimmer pulse right around impact (zero drawn ring!)
                float blobR = max(kd1.x, 0.04);
                float pulse = exp(-pow(dist / blobR, 2.0));
                if (pulse > 0.01) {
                    vec2 dir = dist > 1.0e-5 ? d / dist : vec2(0.0);
                    vec2 off = dir * (pulse * (dist / blobR) * str * depthAllow * 0.45);
                    off.x /= aspect;
                    totalOffset += off;
                    maxMix = max(maxMix, smoothstep(0.0, 0.004, str) * depthAllow * pulse);
                }
            }
        }

        if (maxMix > 0.002) {
            totalOffset = clamp(totalOffset, vec2(-0.18), vec2(0.18));
            totalChroma = clamp(totalChroma, vec2(-0.01), vec2(0.01));
            vec2 uvR = clamp(texCoord + totalOffset + totalChroma, vec2(0.001), vec2(0.999));
            vec2 uvG = clamp(texCoord + totalOffset, vec2(0.001), vec2(0.999));
            vec2 uvB = clamp(texCoord + totalOffset - totalChroma, vec2(0.001), vec2(0.999));
            vec3 refracted = vec3(
                textureLod(Sampler0, uvR, 0.0).r,
                textureLod(Sampler0, uvG, 0.0).g,
                textureLod(Sampler0, uvB, 0.0).b
            );
            outRgb = mix(outRgb, refracted, clamp(maxMix, 0.0, 1.0));
        }
    }

    // 3. Optional 3D world-space sonar scan wave (ground craters/ash/rifts now render via
    //    hardware depth-tested 3D terrain tiles so they NEVER paint onto entities walking over them!)
    if (!isSky && sCount > 0) {
        for (int i = 0; i < 4; i++) {
            if (i >= sCount) break;
            vec4 ks0 = KillScan0[i];
            vec4 ks1 = KillScan1[i];
            vec3 kCol = KillScanColor[i].rgb;
            float alpha = ks1.y;
            if (alpha <= 0.001 || ks1.x < 0.0) continue;

            vec3 delta = relPos - ks0.xyz;
            float r3d = length(delta);
            float scanR = ks0.w;
            float scanW = max(ks1.x, 0.25);
            float edgeDist = scanR - r3d;
            if (edgeDist >= -0.35 && edgeDist <= scanW) {
                float lead = exp(-pow(edgeDist / 0.22, 2.0));
                float trail = (1.0 - smoothstep(0.0, scanW, max(edgeDist, 0.0))) * step(0.0, edgeDist);
                vec3 f = abs(fract(delta * 2.0 + vec3(0.5)) - vec3(0.5));
                float fineLines = 1.0 - smoothstep(0.0, 0.045, min(min(abs(f.x - 0.5), abs(f.y - 0.5)), abs(f.z - 0.5)));
                float pulse = (lead * 0.85 + trail * (0.14 + 0.42 * fineLines)) * alpha;
                outRgb = outRgb + kCol * (pulse * 0.52);
            }
        }
    }

    // 4. Subtle clean blast exposure kick (ZERO neon edge vignette)
    float flash = KillCounts.z;
    if (flash > 0.001) {
        outRgb = outRgb * (1.0 + flash * 0.14) + vec3(flash * 0.028);
    }

    OutColor = vec4(outRgb, centerSample.a);
}
