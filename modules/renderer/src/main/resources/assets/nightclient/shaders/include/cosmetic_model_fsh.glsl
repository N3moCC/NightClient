void main() {
    vec4 tex = texture(Sampler0, vUv);
    vec4 base = tex * vColor;
    if (base.a <= 0.004) discard;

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
