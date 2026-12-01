const float SNOW_TRAMPLE_INV_SPAN = 1.0 / 32.0;
const float SNOW_TRAMPLE_SIZE = 512.0;
const int SNOW_TRAMPLE_MASK = 511;

float fetchTrampleYMatchV(vec2 uv, float supportY) {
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

vec2 decodeTrampleAt(vec2 worldXZ, float worldY, float horizDist) {
    float rangeFade = 1.0 - smoothstep(13.0, 15.5, horizDist);
    if (rangeFade <= 0.001 || TrampleStrength <= 0.001) return vec2(0.0);
    vec2 uv = worldXZ * SNOW_TRAMPLE_INV_SPAN;
    vec2 rg = textureLod(TrampleTex, uv, 0.0).rg;
    if (max(rg.x, rg.y) <= 0.0) return vec2(0.0);
    float yMatch = fetchTrampleYMatchV(uv, worldY);
    if (yMatch <= 0.001) return vec2(0.0);
    return rg * (rangeFade * yMatch * TrampleStrength);
}

void main() {
    bool isEntityMesh = ChunkRelOrigin.w < -0.5;
    vec3 relPos = isEntityMesh ? Position : (ChunkRelOrigin.xyz + Position);
    vec2 worldModXZ = isEntityMesh ? Position.xz : (ChunkWorldMeta.xz + Position.xz);
    float worldY = Position.y;
    float horizDist = length(relPos.xz);

    float skyLight = Color.r;
    float blockLight = Color.g;
    float baseThick = Color.b;
    float supportY = worldY - baseThick;
    float trampleW = isEntityMesh ? 0.0 : Color.a;

    vec2 trample = (!isEntityMesh && trampleW > 0.01) ? decodeTrampleAt(worldModXZ, supportY, horizDist) : vec2(0.0);
    float sink = trample.x * min(baseThick * 0.55, 0.11) * trampleW;
    float rise = trample.y * min(baseThick * 0.10 + 0.018, 0.038) * trampleW;

    relPos.y += rise - sink;

    gl_Position = ViewProj * vec4(relPos, 1.0);

    vRelPos = relPos;
    vNormal = normalize(Normal);
    vWorldMod = vec3(worldModXZ.x, worldY + (rise - sink), worldModXZ.y);
    vLightThick = vec4(skyLight, blockLight, max(0.0, baseThick - sink), trampleW);
    vSurface = vec4(UV0, float(UV1.y) / 255.0, isEntityMesh ? 0.0 : float(UV2.x) / 255.0);
    vMeta = vec4(float(UV1.x), vec2(UV2) / 256.0, supportY);
}
