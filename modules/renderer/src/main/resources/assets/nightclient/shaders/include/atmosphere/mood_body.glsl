const int PARTICLE_CELLS=30;
const vec2 POISSON[8]=vec2[8](
vec2(-0.326,-0.406),vec2(-0.840,-0.074),vec2(-0.696,0.457),vec2(-0.203,0.621),
vec2(0.962,-0.195),vec2(0.473,-0.480),vec2(0.519,0.767),vec2(0.185,-0.893)
);
float saturate(float v) { return clamp(v,0.0,1.0);}
vec3 saturate3(vec3 v) { return clamp(v,vec3(0.0),vec3(1.0));}
vec2 groundPatternXZ(vec3 hit) { return mod(hit.xz,512.0); }
float luminance(vec3 c) { return dot(c,vec3(0.2126,0.7152,0.0722));}
float hash12(vec2 p) {
vec3 p3=fract(vec3(p.xyx)*0.1031);
p3 +=dot(p3,p3.yzx + vec3(33.33));
return fract((p3.x + p3.y)*p3.z);
}
float hash13(vec3 p3) {
p3=fract(p3*0.1031);
p3 +=dot(p3,p3.zyx + 31.32);
return fract((p3.x + p3.y)*p3.z);
}
vec3 hash33(vec3 p3) {
p3=fract(p3*vec3(0.1031,0.1030,0.0973));
p3 +=dot(p3,p3.yxz + 33.33);
return fract((p3.xxy + p3.yxx)*p3.zyx);
}
vec4 permute4(vec4 x) {
return mod(((x*34.0) + 1.0)*x,289.0);
}
vec4 taylorInvSqrt4(vec4 r) {
return 1.79284291400159 - 0.85373472095314*r;
}
float snoise(vec3 v) {
const vec2 C=vec2(1.0/6.0,1.0/3.0);
const vec4 D=vec4(0.0,0.5,1.0,2.0);
vec3 i=floor(v + dot(v,C.yyy));
vec3 x0=v - i + dot(i,C.xxx);
vec3 g=step(x0.yzx,x0.xyz);
vec3 l=1.0 - g;
vec3 i1=min(g.xyz,l.zxy);
vec3 i2=max(g.xyz,l.zxy);
vec3 x1=x0 - i1 + C.xxx;
vec3 x2=x0 - i2 + 2.0*C.xxx;
vec3 x3=x0 - 1.0 + 3.0*C.xxx;
i=mod(i,289.0);
vec4 p=permute4(permute4(permute4(
i.z + vec4(0.0,i1.z,i2.z,1.0))
+ i.y + vec4(0.0,i1.y,i2.y,1.0))
+ i.x + vec4(0.0,i1.x,i2.x,1.0));
float n_=1.0/7.0;
vec3 ns=n_*D.wyz - D.xzx;
vec4 j=p - 49.0*floor(p*ns.z*ns.z);
vec4 x_=floor(j*ns.z);
vec4 y_=floor(j - 7.0*x_);
vec4 x=x_*ns.x + ns.yyyy;
vec4 y=y_*ns.x + ns.yyyy;
vec4 h=1.0 - abs(x) - abs(y);
vec4 b0=vec4(x.xy,y.xy);
vec4 b1=vec4(x.zw,y.zw);
vec4 s0=floor(b0)*2.0 + 1.0;
vec4 s1=floor(b1)*2.0 + 1.0;
vec4 sh=-step(h,vec4(0.0));
vec4 a0=b0.xzyw + s0.xzyw*sh.xxyy;
vec4 a1=b1.xzyw + s1.xzyw*sh.zzww;
vec3 p0=vec3(a0.xy,h.x);
vec3 p1=vec3(a0.zw,h.y);
vec3 p2=vec3(a1.xy,h.z);
vec3 p3=vec3(a1.zw,h.w);
vec4 norm=taylorInvSqrt4(vec4(dot(p0,p0),dot(p1,p1),dot(p2,p2),dot(p3,p3)));
p0*=norm.x;
p1*=norm.y;
p2*=norm.z;
p3*=norm.w;
vec4 m=max(0.6 - vec4(dot(x0,x0),dot(x1,x1),dot(x2,x2),dot(x3,x3)),0.0);
m=m*m;
return 42.0*dot(m*m,vec4(dot(p0,x0),dot(p1,x1),dot(p2,x2),dot(p3,x3)));
}
float vnoise(vec2 p) {
vec2 i=floor(p);
vec2 f=p - i;
f=f*f*(3.0 - 2.0*f);
float a=hash12(i);
float b=hash12(i + vec2(1.0,0.0));
float c=hash12(i + vec2(0.0,1.0));
float d=hash12(i + vec2(1.0,1.0));
return mix(mix(a,b,f.x),mix(c,d,f.x),f.y)*2.0 - 1.0;
}
vec3 worldAt(vec2 uv) {
float depth=textureLod(Sampler1,uv,0.0).r;
if (depthIsFar(depth)) {
vec3 eye=atmosphereEyeOffset();
return CamPos + eye + atmosphereDirection(uv,eye)*4000.0;
}
return worldPosFromDepth(uv,depth);
}
float tangentScore(float center,float nearDepth,float farDepth) {
    if (depthIsFar(nearDepth)) return 1.0e6;
    float stepDepth=nearDepth - center;
    float error=depthIsFar(farDepth)?abs(stepDepth):abs(farDepth - nearDepth - stepDepth);
    return abs(stepDepth) + 4.0*error;
}
vec3 surfaceTangent(vec2 uv,vec2 stepUv,float depth,vec3 pos) {
    vec2 edge=0.5/Resolution;
    vec2 plusUv=clamp(uv + stepUv,edge,1.0 - edge);
    vec2 minusUv=clamp(uv - stepUv,edge,1.0 - edge);
    float plus=textureLod(Sampler1,plusUv,0.0).r;
    float minus=textureLod(Sampler1,minusUv,0.0).r;
    float stepSize=length(stepUv)*0.5;
    float plusScore=1.0e6;
    float minusScore=1.0e6;
    if (length(plusUv - uv) > stepSize)
        plusScore=tangentScore(depth,plus,textureLod(Sampler1,clamp(uv + 2.0*stepUv,edge,1.0 - edge),0.0).r);
    if (length(minusUv - uv) > stepSize)
        minusScore=tangentScore(depth,minus,textureLod(Sampler1,clamp(uv - 2.0*stepUv,edge,1.0 - edge),0.0).r);
    if (min(plusScore,minusScore) >= 1.0e6) return vec3(0.0);
    return plusScore <= minusScore?worldPosFromDepth(plusUv,plus) - pos:pos - worldPosFromDepth(minusUv,minus);
}
vec3 surfaceNormal(vec2 uv,vec3 pos,float depth,vec3 rd) {
    vec2 texel=1.0/Resolution;
    vec3 dx=surfaceTangent(uv,vec2(texel.x,0.0),depth,pos);
    vec3 dy=surfaceTangent(uv,vec2(0.0,texel.y),depth,pos);
    vec3 n=cross(dx,dy);
    float len=length(n);
    if (len <= max(0.000001,0.001*length(dx)*length(dy))) return -rd;
    n/=len;
    return dot(n,rd) > 0.0?-n:n;
}
float supportOcclusion(vec3 hit,float footprint,float planeWeight);
float ambientOcclusion(vec2 uv,vec3 pos,vec3 normal,float dist,float planeWeight) {
float radiusPx=clamp(0.55/(dist*PixelWorld),3.0,22.0);
vec2 px=vec2(radiusPx)/max(Resolution,vec2(1.0));
float occluded=0.0;
for (int i=0;i < 8;i++) {
vec2 s=clamp(uv + POISSON[i]*px,vec2(0.002),vec2(0.998));
vec3 toTap=worldAt(s) - pos;
float reach=length(toTap);
float minReach=smoothstep(0.035,0.12,reach);
float rise=dot(toTap,normal)/max(reach,0.0001);
occluded +=saturate((rise - 0.18)/0.52)*(1.0 - smoothstep(0.65,1.55,reach))*minReach;
}
float ssao=occluded/8.0;
if (planeWeight > 0.001) {
float stable=supportOcclusion(pos,dist*PixelWorld,planeWeight);
return mix(ssao,stable,planeWeight);
}
return ssao;
}
vec3 vnoiseD(vec2 p) {
vec2 i=floor(p);
vec2 f=p - i;
vec2 u=f*f*(3.0 - 2.0*f);
vec2 du=6.0*f*(1.0 - f);
float a=hash12(i);
float b=hash12(i + vec2(1.0,0.0));
float c=hash12(i + vec2(0.0,1.0));
float d=hash12(i + vec2(1.0,1.0));
float k=a - b - c + d;
float v=a + (b - a)*u.x + (c - a)*u.y + k*u.x*u.y;
return vec3(v*2.0 - 1.0,vec2(b - a + k*u.y,c - a + k*u.x)*du*2.0);
}
vec3 driftNoise(vec2 xz) {
vec2 p=xz*2.2;
vec3 a=vnoiseD(p);
vec3 b=vnoiseD(p*2.3 + 7.1);
return vec3(a.x*0.65 + b.x*0.35,(a.yz*0.65 + b.yz*0.45)*2.2);
}
float heightIntegral(vec3 ro,vec3 rd,float dist,float base,float thickness) {
return heightFogIntegral(ro.y,rd.y,dist,base,thickness);
}
float henyeyGreenstein(float mu,float g) {
float g2=g*g;
return (1.0 - g2)/pow(max(1.0 + g2 - 2.0*g*mu,0.0001),1.5);
}
float godRaysMask(vec2 uv, vec2 sunUv, float jitter) {
    vec2 toSun = sunUv - uv;
    float sunDist = length(toSun);
    vec2 dir = toSun / max(sunDist, 0.0001);
    float marchDist = min(sunDist, 0.72);
    vec2 stepUv = dir * (marchDist / 16.0);
    vec2 pos = uv + stepUv * jitter;
    float sum = 0.0;
    float weight = 1.0;
    float total = 0.0;
    for (int i = 0; i < 16; i++) {
        vec2 s = clamp(pos, vec2(0.001), vec2(0.999));
        sum += (depthIsFar(textureLod(Sampler1, s, 0.0).r) ? 1.0 : 0.0) * weight;
        total += weight;
        weight *= 0.925;
        pos += stepUv;
    }
    return sum / max(total, 0.0001);
}
vec3 sampleSceneSoft(vec2 uv,float radiusPx,float depth,float viewZ) {
vec3 center=textureLod(Sampler0,uv,0.0).rgb;
if (radiusPx <= 0.25) return center;
vec2 px=vec2(radiusPx)/max(Resolution,vec2(1.0));
vec3 acc=center*0.2;
float weightSum=0.2;
for (int i=0;i < 8;i++) {
vec2 s=clamp(uv + POISSON[i]*px,vec2(0.001),vec2(0.999));
float weight=0.1*depthMatch(s,depth,viewZ);
acc +=textureLod(Sampler0,s,0.0).rgb*weight;
weightSum+=weight;
}
return mix(center,acc/weightSum,smoothstep(0.25,1.0,radiusPx));
}
const vec3 MOON_DIR=vec3(0.0181,0.3873,0.9218);
const float FUJI_AZ=2.3;
const float FUJI_DIST=6000.0;
const float FUJI_R=3000.0;
const float FUJI_H=1000.0;
const float FUJI_BASE=-60.0;
float fujiHeight(vec2 p, out float groove) {
    float r = length(p) / FUJI_R;
    float cone = FUJI_H * pow(max(1.0 - r, 0.0), 1.82);
    cone = min(cone, FUJI_H * 0.945) - FUJI_H * 0.028 * (1.0 - smoothstep(0.0, 0.042, r));
    float flank = exp(-dot(p - vec2(1180.0, -520.0), p - vec2(1180.0, -520.0)) / (850.0 * 850.0));
    float h = cone + FUJI_H * 0.11 * flank;
    float ang = atan(p.y, p.x);
    float wave = vnoise(vec2(ang * 5.0, r * 7.0)) * 2.2;
    groove = (1.0 - smoothstep(0.0, 0.42, abs(sin(ang * 26.0 + wave))))
        * smoothstep(0.04, 0.22, r) * (1.0 - smoothstep(0.48, 0.88, r));
    h -= FUJI_H * 0.042 * groove;
    h += FUJI_H * 0.065 * (vnoise(p / 460.0) * 0.6 + vnoise(p / 170.0) * 0.4)
        * smoothstep(0.28, 0.78, r) * (1.0 - smoothstep(0.78, 1.0, r));
    return h + FUJI_BASE;
}

vec4 fuji(vec3 rd) {
    float s = length(rd.xz);
    if (s < 0.001 || rd.y > 0.22 || rd.y < -0.14) return vec4(0.0);
    vec2 d2 = rd.xz / s;
    vec2 centre = vec2(cos(FUJI_AZ), sin(FUJI_AZ)) * FUJI_DIST;
    float b = dot(centre, d2);
    float disc = b * b - (dot(centre, centre) - FUJI_R * FUJI_R);
    if (disc <= 0.0) return vec4(0.0);
    float u = max(b - sqrt(disc), 0.0);
    float uEnd = b + sqrt(disc);
    float rise = rd.y / s;
    float envPrev = u;
    for (int i = 0; i < 64; ++i) {
        float r = length(d2 * u - centre) / FUJI_R;
        float bound = u * rise - (FUJI_H * min(pow(max(1.0 - r, 0.0), 1.82) + 0.11, 0.95) + 70.0 + FUJI_BASE);
        if (bound < 1.5 * u * PixelWorld) break;
        envPrev = u;
        u += max(bound * 0.45, 4.0 + u * 0.002);
        if (u > uEnd) return vec4(0.0);
    }
    u = envPrev;
    float groove;
    float best = 1.0e9;
    float bestU = u;
    float prevU = u;
    float prevGap = 1.0e9;
    bool hit = false;
    for (int i = 0; i < 64; ++i) {
        float gap = u * rise - fujiHeight(d2 * u - centre, groove);
        if (gap < 0.0) {
            hit = true;
            u = prevGap < 1.0e8 ? prevU + (u - prevU) * prevGap / max(prevGap - gap, 0.0001) : u;
            break;
        }
        float pixels = gap / max(u * PixelWorld, 0.0001);
        if (pixels < best) {
            best = pixels;
            bestU = u;
        }
        prevU = u;
        prevGap = gap;
        u += max(gap * 0.45, 4.0 + u * 0.002);
        if (u > uEnd) break;
    }
    float horizFade = smoothstep(-0.12, -0.005, rd.y);
    float alpha = (hit ? 1.0 : 1.0 - smoothstep(0.0, 1.5, best)) * horizFade;
    if (alpha <= 0.001) return vec4(0.0);
    if (!hit) u = bestU;
    vec2 p = d2 * u - centre;
    float h = fujiHeight(p, groove);
    float unused;
    const float e = 8.0;
    float hx = fujiHeight(p + vec2(e, 0.0), unused);
    float hz = fujiHeight(p + vec2(0.0, e), unused);
    vec3 n = normalize(vec3(h - hx, e, h - hz));
    float relH = saturate((h - FUJI_BASE) / FUJI_H);
    float line = 0.54 + 0.07 * vnoise(p / 145.0) - groove * 0.14;
    float snow = smoothstep(line, line + 0.045, relH) * smoothstep(0.32, 0.62, n.y);
    vec3 albedo = mix(vec3(0.16, 0.14, 0.22), vec3(0.92, 0.90, 0.98), snow);
    float lit = max(dot(n, MOON_DIR), 0.0);
    vec3 light = vec3(0.78, 0.80, 0.98) * lit * 0.95 + SkyTop * 1.15
        + vec3(0.34, 0.19, 0.28) * (0.6 - 0.4 * n.y);
    vec3 col = albedo * light;
    float alpineVeil = exp(-pow((relH - 0.28) / 0.12, 2.0)) * (0.35 + 0.35 * vnoise(p / 350.0 + vec2(Time * 0.02, 0.0)));
    col = mix(col, mix(SkyHorizon, vec3(0.74, 0.64, 0.82), 0.4), saturate(alpineVeil * 0.45));
    return vec4(mix(col, SkyHorizon * 0.88, 0.16 + 0.42 * (1.0 - relH)), alpha);
}

const float PAGODA_AZ = 2.68;
float nearHills(vec2 d) {
    return 0.002 + 0.026 * smoothstep(0.2, 0.85, 0.5 + 0.5 * (vnoise(d * 7.0 + 41.0) * 0.7 + vnoise(d * 19.0 + 7.0) * 0.3));
}

vec3 sakuraHorizon(vec3 rd, vec3 grad) {
    float s = length(rd.xz);
    float e = rd.y / max(s, 0.001);
    if (e > 0.095 || e < -0.15) return grad;
    vec2 d = rd.xz / max(s, 0.001);
    float pix = 1.5 * PixelWorld;
    float horizFade = smoothstep(-0.14, -0.005, e);

    float farR = 0.011 + 0.036 * pow(0.5 + 0.5 * (vnoise(d * 4.5 + 3.0) * 0.7 + vnoise(d * 11.0 + 11.0) * 0.3), 1.5);
    vec3 farCol = mix(SkyHorizon * 0.82, vec3(0.24, 0.17, 0.32), 0.38);
    grad = mix(grad, farCol, smoothstep(-pix, pix, farR - e) * horizFade * 0.88);

    float midR = 0.006 + 0.024 * pow(0.5 + 0.5 * (vnoise(d * 8.0 + 19.0) * 0.65 + vnoise(d * 21.0 + 2.0) * 0.35), 1.4);
    vec3 midCol = mix(SkyHorizon * 0.62, vec3(0.13, 0.10, 0.20), 0.52);
    grad = mix(grad, midCol, smoothstep(-pix, pix, midR - e) * horizFade * 0.94);

    float nearR = nearHills(d) + 0.0015 * (0.5 + 0.5 * vnoise(d * 150.0));
    vec3 nearCol = mix(SkyHorizon * 0.48, vec3(0.065, 0.048, 0.095), 0.66);
    grad = mix(grad, nearCol, smoothstep(-pix, pix, nearR - e) * horizFade);

    vec2 toward = vec2(cos(PAGODA_AZ), sin(PAGODA_AZ));
    const float H = 0.052;
    float qx = (toward.x * d.y - toward.y * d.x) / H;
    if (dot(d, toward) <= 0.0 || abs(qx) >= 0.62) return grad;

    vec2 gt = vec2(qx - 0.34, (e - nearHills(normalize(toward + vec2(-toward.y, toward.x) * 0.34 * H)) + 0.001) / H);
    if (abs(gt.x) < 0.20 && gt.y > -0.05 && gt.y < 0.32) {
        float ax = abs(gt.x);
        float pillar = step(0.036, ax) * step(ax, 0.052) * step(0.0, gt.y) * step(gt.y, 0.225);
        float archUp = 0.022 * pow(clamp(ax / 0.145, 0.0, 1.0), 2.2);
        float kasagi = step(ax, 0.145) * step(0.215 + archUp, gt.y) * step(gt.y, 0.242 + archUp * 1.15);
        float nuki   = step(ax, 0.105) * step(0.165, gt.y) * step(gt.y, 0.180);
        float gaku   = step(ax, 0.014) * step(0.180, gt.y) * step(gt.y, 0.218);
        float torii = clamp(max(max(pillar, kasagi), max(nuki, gaku)) * horizFade, 0.0, 1.0);
        vec3 toriiCol = mix(vec3(0.06, 0.035, 0.055), SkyHorizon * 0.42, 0.28);
        grad = mix(grad, toriiCol, torii);
    }

    if (abs(qx) < 0.32) {
        vec2 q = vec2(qx, (e - nearHills(toward) + 0.002) / H);
        if (q.y > -0.08 && q.y < 1.08) {
            float x = abs(q.x);
            float body = (x < 0.18 && q.y < 0.0 && q.y > -0.04) ? 1.0 : 0.0;
            float window = 0.0;
            for (int i = 0; i < 5; ++i) {
                float fi = float(i);
                float y0 = fi * 0.148;
                float wb = 0.108 * (1.0 - 0.095 * fi);
                float wr = 0.245 * (1.0 - 0.095 * fi);
                float ry = q.y - y0;
                if (ry >= 0.0 && ry < 0.165) {
                    if (x < wb && ry < 0.098) {
                        body = 1.0;
                        float lit = step(0.35, fract(fi * 0.618 + 0.25));
                        window = max(window, lit * step(x, 0.034) * step(0.022, ry) * step(ry, 0.072));
                    }
                    float t = x / wr;
                    if (t < 1.0) {
                        float soriCurl = 0.018 * t * t * t;
                        float under = 0.095 - 0.030 * t * t + soriCurl;
                        float over  = 0.152 - 0.046 * t + soriCurl * 1.1;
                        if (ry > under - 0.011 * (1.0 - t) && ry < over) body = 1.0;
                    }
                }
            }
            if (q.y > 0.745 && q.y < 1.02) {
                float ring = 0.014 + 0.013 * step(0.45, fract((q.y - 0.78) * 42.0)) * step(q.y, 0.94);
                float jewel = step(length(q - vec2(0.0, 0.99)), 0.018);
                if (x < ring || jewel > 0.5) body = 1.0;
            }
            vec3 tower = mix(vec3(0.045, 0.032, 0.058), SkyHorizon * 0.45, 0.32);
            tower = mix(tower, vec3(1.0, 0.66, 0.34) * (0.82 + 0.18 * sin(Time * 2.1 + q.y * 28.0)), window);
            grad = mix(grad, tower, body * horizFade);
        }
    }
    return grad;
}
vec3 nightStars(vec3 rd,vec3 grad);
vec3 sakuraSky(vec3 rd,vec3 grad,float up) {
grad +=vec3(1.0,0.42,0.62)*pow(1.0 - up,8.0)*0.14*smoothstep(-0.15,0.0,rd.y);
float stars=MoodDetail[0].z;
if (stars > 0.0) grad=mix(grad,nightStars(rd,grad),stars);
float clouds=MoodDetail[0].y;
float moonDot=dot(rd,MOON_DIR);
if (moonDot > 0.99) {
vec3 moonRight=normalize(cross(MOON_DIR,vec3(0.0,1.0,0.0)));
vec3 moonUp=cross(moonRight,MOON_DIR);
vec2 face=vec2(dot(rd,moonRight),dot(rd,moonUp))/0.032;
float r=length(face);
float apart=max(2.0*(1.0 - moonDot),0.0);
float ang=sqrt(apart);
float red=(ang - 0.05)/0.012,green=(ang - 0.085)/0.014;
vec3 corona=vec3(0.70,0.80,1.0)*exp(-ang/0.018)*0.16
+ vec3(1.0,0.55,0.45)*exp(-red*red)*0.08
+ vec3(0.55,0.95,0.70)*exp(-green*green)*0.04;
grad +=corona*(0.4 + 1.6*clouds);
grad +=vec3(1.0,0.82,0.90)*exp(-apart*260.0)*0.22;
if (r < 1.0) {
float disc=1.0 - smoothstep(0.93,1.0,r);
float maria=vnoise(face*2.5 + 3.0)*0.5 + vnoise(face*6.0 + 9.0)*0.25;
grad=mix(grad,vec3(1.0,0.95,0.90)*(0.86 + 0.14*maria),disc);
}
}
if (MoodDetail[0].w > 0.5) {
vec4 volcano=fuji(rd);
grad=mix(grad,volcano.rgb,volcano.a);
}
if (MoodDetail[1].w > 0.5) grad=sakuraHorizon(rd,grad);
if (rd.y > 0.02 && clouds > 0.0) {
vec2 p=rd.xz/(rd.y + 0.25)*0.7 + vec2(Time*0.008,Time*0.003);
float wisp=smoothstep(0.25,0.85,snoise(vec3(p,1.7)))*smoothstep(0.02,0.2,rd.y);
float rim=wisp*(1.0 - wisp)*4.0*pow(saturate(moonDot),60.0);
grad=mix(grad,mix(SkyTop,vec3(0.95,0.62,0.78),0.55),wisp*clouds);
grad +=vec3(0.85,0.88,1.0)*rim*0.5*min(clouds*2.5,1.0);
}
return grad;
}
vec3 nightStars(vec3 rd,vec3 grad) {
if (rd.y <=0.0) return grad;
vec3 sp=rd*220.0;
vec3 starCell=floor(sp);
float star=hash13(starCell);
if (star > 0.9975) {
vec3 at=starCell + 0.5 + (hash33(starCell) - 0.5)*0.6;
float twinkle=0.6 + 0.4*sin(Time*(1.5 + star*40.0) + star*90.0);
grad +=vec3(1.0,0.92,0.96)*(1.0 - smoothstep(0.0,0.35,length(sp - at)))
*twinkle*smoothstep(0.08,0.3,rd.y)*0.9;
}
return grad;
}
vec3 snowSky(vec3 rd,vec3 grad) {
if (rd.y <=0.0) return grad;
vec2 p=rd.xz/(rd.y + 0.18)*1.1 + vec2(Time*0.02,Time*0.007);
float c=snoise(vec3(p,Time*0.03))*0.6 + snoise(vec3(p*2.6,5.0 - Time*0.04))*0.4;
float cloud=smoothstep(-0.35,0.55,c)*smoothstep(0.0,0.12,rd.y);
return mix(grad,grad*vec3(0.80,0.82,0.86),cloud*0.55);
}
vec3 moodSky(vec3 rd,float mu) {
float up=saturate(rd.y);
float sunOn=saturate(luminance(SkySun)*4.0);
vec3 grad=mix(SkyHorizon,SkyTop,pow(up,0.5));
if (sunOn > 0.0) {
float band=pow(1.0 - up,3.0);
float sunNear=pow(saturate(mu*0.5 + 0.5),5.0);
grad=mix(grad,SkySun,sunOn*sunNear*band*0.5);
grad +=SkySun*henyeyGreenstein(mu,0.75)*0.012*sunOn;
float angSq=max(2.0*(1.0 - mu),0.0);
grad +=SkySun*exp(-angSq*3500.0)*1.3*sunOn;
}
grad=mix(grad,SkyHorizon*0.55,saturate(-rd.y)*0.85);
if (Kind==1) return snowSky(rd,grad);
if (Kind==3) return sakuraSky(rd,grad,up);
return grad;
}
vec3 hotaru(vec3 ro,vec3 rd,float sceneDist) {
const float cell=3.0;
const float reach=24.0;
float density=0.24*Amount*1.6;
vec3 gust=vec3(sin(Time*0.31)*1.6 + sin(Time*0.83)*0.5,sin(Time*0.47)*0.3,
cos(Time*0.27)*1.2)*0.15;
vec3 shift=vec3(0.04,0.0,0.03)*Time*Speed + gust*Speed;
float rdy=abs(rd.y) < 0.00001?0.00001:rd.y;
float t0=(GroundY - 2.5 - ro.y)/rdy;
float t1=(GroundY + 6.5 - ro.y)/rdy;
float tIn=max(min(t0,t1),0.0);
float limit=min(min(reach,sceneDist + cell),max(t0,t1));
if (tIn >=limit) return vec3(0.0);
vec3 start=ro + rd*tIn;
vec3 origin=(start - shift)/cell;
vec3 c=floor(origin);
vec3 safeRd=vec3(abs(rd.x) < 0.00001?0.00001:rd.x,rdy,abs(rd.z) < 0.00001?0.00001:rd.z);
vec3 stepDir=sign(safeRd);
vec3 tDelta=abs(cell/safeRd);
vec3 tMax=tIn + ((c + max(stepDir,vec3(0.0))) - origin)*cell/safeRd;
vec3 sum=vec3(0.0);
float t=tIn;
for (int i=0;i < PARTICLE_CELLS;++i) {
if (t > limit) break;
float h=hash13(c);
if (h < density) {
vec3 h3=hash33(c + 7.0);
vec3 center=(c + 0.5 + (h3 - 0.5)*0.3)*cell + shift
+ vec3(sin(Time*0.35 + h*7.0),sin(Time*0.5 + h*3.0)*0.5,
cos(Time*0.3 + h*5.0))*(0.1*cell);
float low=(1.0 - smoothstep(GroundY + 3.0,GroundY + 6.0,center.y))
*smoothstep(GroundY - 2.0,GroundY,center.y);
float along=dot(center - ro,rd);
float d=length(ro + rd*along - center);
float r=max(0.035,1.3*along*PixelWorld);
if (low > 0.001 && along > 0.05 && along < sceneDist && d < 6.0*r) {
float pixels=r/max(along*PixelWorld,0.000001);
float body=exp(-(d*d)/(r*r))*1.2 + exp(-(d*d)/(r*r*9.0))*0.25;
float fade=(1.0 - smoothstep(reach*0.3,reach,along)*0.85)
*smoothstep(0.7,1.6,along)*(1.0 - smoothstep(28.0,50.0,pixels));
float occluded=visibleBeforeSurface(along,sceneDist,0.25);
float pulse=smoothstep(0.2,0.9,sin(Time*(0.7 + 0.6*h3.x) + h*40.0));
vec3 shade=mix(vec3(0.75,1.0,0.45),vec3(1.0,0.95,0.45),h3.y*0.5);
sum +=shade*(body*pulse*(0.8 + 0.5*h3.z)*1.5*fade*occluded*low);
}
}
if (tMax.x < tMax.y && tMax.x < tMax.z) {
t=tMax.x;tMax.x +=tDelta.x;c.x +=stepDir.x;
} else if (tMax.y < tMax.z) {
t=tMax.y;tMax.y +=tDelta.y;c.y +=stepDir.y;
} else {
t=tMax.z;tMax.z +=tDelta.z;c.z +=stepDir.z;
}
}
return sum;
}
vec3 gradeColor(vec3 c) {
c=max(c*GradeParams.x,vec3(0.0));
float l=luminance(c);
c=mix(vec3(l),c,GradeParams.z);
float contrast=GradeParams.y;
if (contrast < 1.0) {
    c=mix(vec3(l),c,1.0);
    c=pow(max(c,vec3(0.0)),vec3(mix(0.96,1.0,contrast)));
} else {
    c=max((c - 0.5)*contrast + 0.5,0.0);
}
l=luminance(c);
vec3 normShadow=ShadowTint/max(luminance(ShadowTint),0.05);
vec3 normLight=LightTint/max(luminance(LightTint),0.05);
vec3 tint=mix(normShadow,normLight,smoothstep(0.04,0.92,l));
c*=mix(vec3(1.0),tint,smoothstep(0.0,0.06,l));
c +=ShadowTint*GradeParams.w*(1.0 - smoothstep(0.0,0.5,l));
return c;
}
vec4 mapAt(vec3 at) {
if (HasMap==0) return vec4(0.0);
ivec2 c=ivec2(floor(at.xz - CamPos.xz - MapOrigin.xz));
if (c.x < 0 || c.y < 0 || c.x >=64 || c.y >=64) return vec4(0.0);
return ncColumnAt(Sampler3,c);
}
vec3 renderedBlockProbe(vec3 hit) {
    vec3 eye=CamPos + atmosphereEyeOffset();
    vec3 boundary=round(hit);
    vec3 gap=abs(hit - boundary);
    int axis=gap.x < gap.y?(gap.x < gap.z?0:2):(gap.y < gap.z?1:2);
    float tolerance=clamp(length(hit - eye)*0.00007,0.0004,0.006);
    if (gap[axis] < tolerance) hit[axis]=boundary[axis] + sign(hit[axis] - eye[axis])*0.0015;
    return hit;
}
ivec2 columnCell(vec2 xz) {
    return ivec2(floor(xz - CamPos.xz - MapOrigin.xz));
}
bool mapCanopyContains(vec3 hit) {
    if (HasMap == 0) return false;
    vec3 probe=renderedBlockProbe(hit);
    ivec2 cell=columnCell(probe.xz);
    vec4 column=ncColumnAt(Sampler3,cell);
    int layer=int(column.r - 1.0 - floor(probe.y));
    return column.a > 0.5 && ncColumnHasLeaf(Sampler3,cell,layer);
}
bool mapHasColumn(vec3 hit) {
    return mapAt(renderedBlockProbe(hit)).a > 0.5;
}
float surfaceMapFade(vec3 hit) {
    vec2 distance=abs(hit.xz - CamPos.xz);
    return 1.0 - smoothstep(25.0,30.5,max(distance.x,distance.y));
}
float supportPlaneWeight(vec3 hit,ivec2 cell,vec4 column,float footprint) {
    if (HasMap == 0 || column.a < 0.5 || !ncGroundCoverAllowed(Sampler3,cell)
        || hit.y >= CamPos.y + atmosphereEyeOffset().y) return 0.0;
    float range=clamp(0.004 + footprint*0.24,0.004,0.038);
    return 1.0 - smoothstep(range*0.5,range,abs(hit.y - column.g));
}
vec3 exactSupportHit(vec3 hit,vec3 origin,vec3 ray,ivec2 cell,vec4 column) {
    if (ray.y >= -0.0001) return hit;
    vec2 xz=origin.xz + ray.xz*((column.g - origin.y)/ray.y);
    ivec2 exactCell=columnCell(xz);
    if (exactCell != cell) {
        vec4 neighbor=ncColumnAt(Sampler3,exactCell);
        if (neighbor.a < 0.5 || !ncGroundCoverAllowed(Sampler3,exactCell)
            || abs(neighbor.g - column.g) >= 1.0/64.0) return hit;
    }
    return vec3(xz.x,column.g,xz.y);
}
float supportEdgeWeight(ivec2 cell,float y,float distance,float width) {
    if (distance >= width) return 1.0;
    vec4 neighbor=ncColumnAt(Sampler3,cell);
    bool continuous=neighbor.a > 0.5 && ncGroundCoverAllowed(Sampler3,cell)
        && abs(neighbor.g - y) < 1.0/32.0;
    return continuous?1.0:smoothstep(0.0,width,distance);
}
float groundCoverSurface(vec3 hit,float footprint) {
    vec2 coord=hit.xz - CamPos.xz - MapOrigin.xz;
    ivec2 cell=ivec2(floor(coord));
    vec4 column=ncColumnAt(Sampler3,cell);
    float plane=supportPlaneWeight(hit,cell,column,footprint);
    if (plane <= 0.0) return 0.0;
    vec2 within=fract(coord);
    vec2 edge=min(within,1.0 - within);
    ivec2 side=ivec2(step(vec2(0.5),within))*2 - 1;
    float width=0.055;
    float perimeter=supportEdgeWeight(cell + ivec2(side.x,0),column.g,edge.x,width)
        * supportEdgeWeight(cell + ivec2(0,side.y),column.g,edge.y,width)
        * supportEdgeWeight(cell + side,column.g,max(edge.x,edge.y),width);
    return plane*perimeter*surfaceMapFade(hit);
}
float supportBlocker(ivec2 cell,float height,float distance) {
    if (distance >= 0.78) return 0.0;
    vec4 column=ncColumnAt(Sampler3,cell);
    if (column.a < 0.5 || column.b == 2.0) return 0.0;
    float top=column.b == 3.0?column.g:column.r;
    return smoothstep(0.06,0.65,top - height)*(1.0 - smoothstep(0.0,0.78,distance));
}
float supportOcclusion(vec3 hit,float footprint,float planeWeight) {
    vec2 coord=hit.xz - CamPos.xz - MapOrigin.xz;
    ivec2 cell=ivec2(floor(coord));
    vec4 column=ncColumnAt(Sampler3,cell);
    if (planeWeight <= 0.001) return 0.0;
    vec2 local=fract(coord) - 0.5;
    float sum=0.0;
    for (int z=-1;z<=1;++z) {
        for (int x=-1;x<=1;++x) {
            if (x==0 && z==0) continue;
            ivec2 neighbor=ivec2(x,z);
            float distance=length(max(abs(local - vec2(neighbor)) - 0.5,0.0));
            sum+=supportBlocker(cell + neighbor,column.g,distance);
        }
    }
    return min(0.4,sum*0.19)*surfaceMapFade(hit);
}
float foliageGreenScore(vec3 c, bool relaxCanopy) {
float peak = max(c.r, max(c.g, c.b));
float trough = min(c.r, min(c.g, c.b));
float sat = (peak - trough) / max(peak, 0.001);
vec3 hue = c / max(peak, 0.02);
float baseGreen = smoothstep(-0.008, 0.050, hue.g - max(hue.r * 0.96, hue.b * 0.92))
    * smoothstep(0.06, 0.20, sat)
    * smoothstep(0.002, 0.009, peak);
if (!relaxCanopy) return baseGreen;
float notBrownLog = 1.0 - smoothstep(1.10, 1.24, c.r / max(c.g, 0.005)) * smoothstep(1.15, 1.35, c.g / max(c.b, 0.005));
float notSnowOrStone = smoothstep(0.035, 0.12, sat) * (1.0 - smoothstep(0.55, 0.78, luminance(c)) * (1.0 - smoothstep(0.06, 0.14, sat)));
return max(baseGreen, notBrownLog * notSnowOrStone * step(c.b * 0.78, c.g) * step(c.r * 0.86, c.g));
}
float openSky(vec3 at,float y) {
vec4 column=mapAt(at);
if (column.a < 0.5 || y > column.r - 0.6) return 1.0;
bool canopy=abs(column.b - 3.0) < 0.5 && y > column.g - 0.6;
return canopy?0.35:0.0;
}
float greenness(vec3 c) {
return foliageGreenScore(c, false);
}
const vec3 BLOSSOM=vec3(0.965,0.765,0.835);
vec3 blossomTint() { return 1.0 + MoodDetail[1].xyz;}
float pinkness(vec3 c) {
float top=max(c.r,0.001);
return smoothstep(0.12,0.22,(c.r - c.g)/top)*smoothstep(0.03,0.09,(c.b - c.g)/top)
*step(c.b,c.r)*smoothstep(0.004,0.016,c.r);
}
float blossomLeaf(vec3 c, vec3 hit, out float pink) {
    pink = 0.0;
    if (!mapCanopyContains(hit)) return 0.0;
    pink = pinkness(c);
    float leaf = max(pink, foliageGreenScore(c, true));
    return leaf * surfaceMapFade(hit);
}
vec4 blossomFlower(vec2 q,float fill,float pixel,vec3 tint) {
    vec2 cell = floor(q);
    vec3 pattern = hash33(vec3(cell, 9.0));
    float present = smoothstep(pattern.x, pattern.x + 0.10, fill);
    if (present <= 0.0) return vec4(0.0);

    vec3 variation = hash33(vec3(cell, 17.0));
    bool whole = variation.y < 0.28;
    float size = mix(0.22, 0.32, variation.x) * (whole ? 1.0 : 0.90);
    vec2 local = (q - cell - 0.50 - (variation.yz - 0.5) * 0.16) / size;
    if (dot(local, local) > 1.44) return vec4(0.0);
    float angle = pattern.y * 6.2831853;
    vec2 turned = mat2(cos(angle), sin(angle), -sin(angle), cos(angle)) * local;
    vec4 art = whole ? cherryBlossom(turned, pattern.z, pixel / size, tint)
        : cherryPetal(turned, pattern.z, pixel / size, tint);
    art.a *= present;
    return art;
}

vec3 voxelFaceNormal(vec3 hit,vec3 normal,vec3 rd) {
    vec3 gap=abs(hit - round(hit));
    vec3 score=gap + 0.001*(1.0 - abs(normal));
    int axis=score.x < score.y?(score.x < score.z?0:2):(score.y < score.z?1:2);
    if (gap[axis] > 0.006) return normal;
    vec3 face=vec3(0.0);
    face[axis]=rd[axis] > 0.0?-1.0:1.0;
    return face;
}
vec3 sakuraFoliage(vec3 c,vec3 material,vec3 hit,vec3 normal,vec3 rd,float dist) {
    float pink;
    float leaf = blossomLeaf(material,hit,pink);
    if (leaf <= 0.0) return c;

    float bloom = MoodDetail[0].x;
    vec3 tint = blossomTint();
    float light = luminance(c);
    vec3 leafyRose = mix(vec3(0.61, 0.33, 0.45), vec3(0.94, 0.70, 0.76), smoothstep(0.025, 0.50, light)) * tint;
    leafyRose *= light * 1.19 / max(luminance(leafyRose), 0.05);
    vec3 canopy = mix(c, leafyRose, mix(0.79, 0.26, pink) * leaf);
    if (bloom <= 0.0) return canopy;

    normal=voxelFaceNormal(hit,normal,rd);
    vec3 face = abs(normal);
    bool horizontal = face.y >= max(face.x, face.z);
    vec2 surface = horizontal ? hit.xz : (face.x >= face.z ? hit.zy : hit.xy);
    vec3 block = mod(floor(renderedBlockProbe(hit)),256.0);
    float cluster = smoothstep(0.27, 0.78, 0.5 + 0.5 * vnoise(mod(surface,256.0) * 2.1 + block.y * 0.7));
    float fill = bloom * mix(0.18, 0.78, cluster);
    float pixel = dist * PixelWorld / max(abs(dot(normal, rd)), 0.22);
    float detail = 1.0 - smoothstep(0.012, 0.026, pixel);
    float petalLight = clamp(0.10 + light * 1.65, 0.10, 1.10);
    vec3 petal = BLOSSOM * tint * petalLight;
    vec3 soft = mix(canopy, petal, fill * 0.15 * leaf);
    if (detail <= 0.0) return soft;

    float layer = horizontal ? block.y : (face.x >= face.z ? block.x : block.z);
    vec2 q = mod(surface, 256.0) * 8.0 + vec2(layer * 0.41, layer * 0.63);
    vec4 art = blossomFlower(q, fill, pixel * 8.0, tint);
    vec3 close = mix(canopy, art.rgb * petalLight, 0.73 * leaf * art.a);
    return mix(soft, close, detail);
}
vec3 screenBlend(vec3 base,vec3 light) {
return 1.0 - (1.0 - saturate3(base))*(1.0 - saturate3(light));
}
float hazeThickness() {
if (Kind==3) return 16.0;
return 26.0;
}
float sakuraMist(vec3 ro,vec3 rd,float dist) {
float thick=MoodDetail[2].w;
if (thick <=0.0) return 0.0;
float integ=heightIntegral(ro,rd,min(dist,160.0),GroundY - 1.2,3.0);
vec3 probe=ro + rd*clamp(dist*0.5,2.0,40.0);
float banks=0.5 + 0.5*vnoise(probe.xz*0.09 + vec2(Time*0.025,Time*0.01));
return 1.0 - exp(-0.05*thick*banks*integ);
}
float waterAt(vec3 hit,vec3 normal,vec3 material,float dist,float groundPlane) {
    if (SnowCover <= 0.0 || normal.y <= 0.9 || groundPlane >= 0.5) return 0.0;
    vec4 column=mapAt(hit);
    if (column.b == 6.0 || (column.b == 3.0 && mapCanopyContains(hit))) return 0.0;
    float still=(1.0 - smoothstep(0.003,0.006,abs(fract(hit.y) - 0.88789)))
        *(1.0 - smoothstep(40.0,56.0,dist));
    float blue=0.0;
    if (column.b == 2.0 || column.a < 0.5)
        blue=smoothstep(0.06,0.16,material.b - max(material.r,material.g*0.92));
    return max(still,blue);
}
vec4 lyingPetal(vec2 p,float cells,float fill,float px,vec3 tint) {
    vec2 q = p * cells;
    vec2 first = floor(q - 0.5);
    vec4 laid = vec4(0.0);
    for (int y = 0; y < 2; ++y) {
        for (int x = 0; x < 2; ++x) {
            vec2 cell = first + vec2(x, y);
            vec3 h = hash33(vec3(mod(cell, 256.0 * cells), 31.0));
            float present = smoothstep(h.x, h.x + 0.09, fill);
            if (present <= 0.0) continue;
            float size = mix(0.27, 0.40, h.z);
            vec2 center = cell + 0.5 + (fract(h.yz * 7.31) - 0.5) * 0.23;
            vec2 local = (q - center) / size;
            if (dot(local, local) > 1.44) continue;
            float angle = h.y * 6.2831853;
            vec2 turned = mat2(cos(angle), sin(angle), -sin(angle), cos(angle)) * local;
            vec4 petal = cherryPetal(turned, h.z, px * cells / size, tint);
            petal.a *= present * 0.92;
            petal.rgb = mix(petal.rgb, petal.rgb * vec3(0.76, 0.73, 0.62), smoothstep(0.83, 1.0, h.z));
            laid.rgb = mix(laid.rgb, petal.rgb, petal.a);
            laid.a = petal.a + laid.a * (1.0 - petal.a);
        }
    }
    return vec4(laid.rgb / max(laid.a, 0.001), laid.a);
}
void sakuraSurface(inout vec3 scene,inout float sceneLum,vec3 material,vec3 hit,vec3 normal,vec3 rd,
vec3 sun,float dist,float water,float groundPixel) {
scene=sakuraFoliage(scene,material,hit,normal,rd,dist);
if (water <=0.0) return;
float mirror=MoodDetail[2].z;
if (mirror > 0.0) {
vec2 rip=vec2(vnoise(hit.xz*1.3 + vec2(Time*0.3,0.0)),
vnoise(hit.xz*1.3 + vec2(5.0,-Time*0.25)))*0.05;
vec3 surface=normalize(vec3(rip.x,1.0,rip.y));
vec3 refl=reflect(rd,surface);
refl.y=abs(refl.y);
float fresnel=0.04 + 0.96*pow(1.0 - saturate(dot(-rd,surface)),5.0);
vec3 evening=moodSky(refl,dot(refl,sun))*0.9;
float path=MoodDetail[2].y;
if (path > 0.0) {
float off=2.0*(1.0 - dot(refl,MOON_DIR));
float along=exp(-off/0.03);
if (along > 0.003) {
vec2 g=hit.xz*14.0 + vec2(Time*0.6,Time*0.2);
vec2 cell=floor(g);
float pick=hash12(cell);
vec2 off=(g - cell - 0.3 - 0.4*vec2(hash12(cell + 5.3),hash12(cell + 9.1)))*vec2(0.6,1.4);
float glint=step(0.8,pick)*pow(0.5 + 0.5*sin(Time*(3.0 + pick*6.0) + pick*50.0),8.0)
*(1.0 - smoothstep(0.08,0.28,length(off)));
evening +=vec3(0.95,0.93,1.0)*along*(0.3 + 3.5*glint)*path;
}
}
scene=mix(scene,evening,saturate(fresnel + 0.15)*water*mirror);
sceneLum=luminance(scene);
}
float afloat=MoodDetail[2].x*Ground;
if (afloat > 0.0 && dist < 48.0) {
float eddy=vnoise(hit.xz*0.15 + 3.0)*0.8;
vec2 at=hit.xz + vec2(-0.5,0.85)*eddy + vec2(Time*0.04,Time*0.025);
float raft=smoothstep(0.1,0.7,vnoise(vec2(at.x*0.12 + at.y*0.07,at.y*0.45 - at.x*0.2)));
float fill=saturate((0.07 + 0.9*raft)*afloat);
float detail=1.0 - smoothstep(0.012,0.034,groundPixel);
vec3 tint=blossomTint();
float light=max(sceneLum*1.6,0.1);
vec3 average=BLOSSOM*vec3(0.98,0.84,0.91)*tint*light;
vec3 under=mix(scene,average*0.85,saturate(raft*raft*0.7*afloat));
vec3 laid=mix(under,average,fill*0.34);
if (detail > 0.0) {
vec4 petal=lyingPetal(at,9.0,fill,max(2.0*groundPixel,0.001),tint);
laid=mix(laid,mix(under,petal.rgb*light,petal.a),detail);
}
scene=mix(scene,laid,0.88*water*(1.0 - smoothstep(ViewDistance*0.55,ViewDistance*0.95,dist)));
sceneLum=luminance(scene);
}
}
const vec2 SNOW_WIND=vec2(0.8944272,0.4472136);
const vec3 SNOW_LIGHT=vec3(0.4506,0.8211,0.3505);
void snowIce(inout vec3 scene,vec3 hit,vec3 rd,float dist,float water,float level) {
float k=MoodDetail[2].x;
if (k <=0.0) return;
vec3 snowWhite=mix(vec3(0.22,0.25,0.33),vec3(0.93,0.95,1.0),level);
float frozen=1.0;
if (k < 0.999) {
float sheet=vnoise(hit.xz*0.09)*0.5 + 0.5 + 0.12*vnoise(hit.xz*0.6);
frozen=smoothstep(1.0 - 1.15*k,1.12 - 1.15*k,sheet);
if (frozen <=0.0) return;
}
vec3 ice=mix(scene*vec3(0.5,0.72,0.9),vec3(0.6,0.74,0.84)*mix(0.22,1.0,level),0.72);
vec3 refl=reflect(rd,vec3(0.0,1.0,0.0));
vec3 sky=mix(SkyHorizon,SkyTop,sqrt(saturate(refl.y)))*mix(0.3,1.0,level);
float fresnel=0.03 + 0.97*pow(1.0 - saturate(-rd.y),5.0);
ice=mix(ice,sky,fresnel*0.75);
if (dist < 40.0) {
vec2 p=hit.xz*0.45;
p +=vec2(vnoise(p*1.7),vnoise(p*1.7 + 3.1))*0.3;
vec2 n=floor(p);
vec2 f=p - n;
float d1=8.0;
float d2=8.0;
for (int j=-1;j <=1;++j) {
for (int i=-1;i <=1;++i) {
vec2 cell=vec2(float(i),float(j));
vec2 at=cell + vec2(hash12(n + cell),hash12(n + cell + 17.3)) - f;
float d=dot(at,at);
if (d < d1) {
d2=d1;
d1=d;
} else if (d < d2) {
d2=d;
}
}
}
float edge=sqrt(d2) - sqrt(d1);
float width=max(0.02,1.2*dist*PixelWorld*0.45);
float crack=(1.0 - smoothstep(0.0,width,edge))*smoothstep(0.15,0.45,vnoise(p*0.6 + 4.0))
*(1.0 - smoothstep(24.0,40.0,dist));
ice=mix(ice,snowWhite*0.9,crack*0.5);
}
float powder=vnoise(hit.xz*0.35)*0.6 + vnoise(hit.xz*1.4 + 5.0)*0.4;
ice=mix(ice,snowWhite,smoothstep(0.1,0.55,powder)*0.9);
scene=mix(scene,ice,frozen*water);
}
float snowClouds(vec3 hit) {
float k=MoodDetail[2].z;
if (k <=0.0) return 1.0;
vec2 p=hit.xz/48.0 - SNOW_WIND*(Time*Speed*0.05*max(1.0 + MoodDetail[2].w,0.3));
return 1.0 + k*(0.06 - 0.2*smoothstep(-0.35,0.55,vnoise(p)));
}
void snowFoliageTransform(inout vec3 scene,vec3 material,vec3 hit,vec3 normal,float dist,float dayLevel) {
float k=MoodDetail[1].w;
if (k <=0.01) return;
float matLum=luminance(material);
float leaf=foliageGreenScore(material,true);
if (leaf <=0.02) return;

float foliageWeight=0.0;
if (HasMap != 0 && dist < 44.0 && mapCanopyContains(hit)) {
    foliageWeight=surfaceMapFade(hit) * leaf;
} else if (dist > 26.0) {
    float farFade=smoothstep(26.0,38.0,dist)*(1.0 - smoothstep(ViewDistance*0.72,ViewDistance*0.98,dist));
    float aboveGround=smoothstep(GroundY + 0.8,GroundY + 2.8,hit.y);
    foliageWeight=farFade*aboveGround*leaf;
}
if (foliageWeight <=0.01) return;

float needleVar=smoothstep(0.02,0.26,matLum);
float blockTop=smoothstep(0.04,0.85,fract(hit.y));
float upBias=smoothstep(-0.35,0.65,normal.y);
float boughClump=0.5 + 0.5*vnoise(mod(hit.xz*2.8 + hit.y*2.4,256.0));
float fineRime=0.5 + 0.5*vnoise(mod(hit.xz*7.5 - hit.y*6.2,256.0));

float leafLit=mix(smoothstep(0.008,0.22,luminance(scene)),dayLevel,0.74);
vec3 snowBright=mix(vec3(0.22,0.27,0.38),vec3(0.95,0.98,1.00),leafLit);
vec3 snowShadow=mix(vec3(0.14,0.19,0.29),vec3(0.70,0.80,0.94),leafLit);
vec3 frostedNeedle=mix(scene*vec3(0.74,0.84,0.96),snowShadow,0.58);

float snowLoad=saturate(0.08 + 0.29*upBias + 0.18*blockTop + 0.34*boughClump + 0.13*fineRime);
float finalBlend=saturate(snowLoad*k*(0.68 + 0.32*needleVar))*foliageWeight;
vec3 snowTone=mix(snowShadow,snowBright,saturate(0.32 + 0.42*upBias + 0.26*needleVar + 0.14*boughClump));
vec3 winterLeaf=mix(frostedNeedle,snowTone,saturate(0.45 + 0.55*snowLoad));
scene=mix(scene,winterLeaf,min(finalBlend,0.84));
}
void snowPlantFrost(inout vec3 scene,vec3 material,vec3 hit,float dist,float water,float dayLevel) {
if (HasMap == 0 || Ground <=0.01 || water > 0.5 || dist > 44.0) return;
float green=foliageGreenScore(material,false);
if (green <=0.12) return;
ivec2 cell=columnCell(hit.xz);
float plantHeight=ncSnowPlantHeight(Sampler3,cell);
if (plantHeight < 0.5) return;
vec4 column=ncColumnAt(Sampler3,cell);
float height=hit.y - ceil(column.g - 0.001);
if (height < 0.025 || height > plantHeight || mapCanopyContains(hit)) return;

float tipFrac=smoothstep(0.10,0.72,height / plantHeight);
float frostPatch=0.5 + 0.5*vnoise(mod(hit.xz*4.5 + hit.y*3.2,256.0));
float distFade=surfaceMapFade(hit);
float coverAmt=saturate(Ground)*SnowCover;

float plantLit=mix(smoothstep(0.012,0.28,luminance(scene)),dayLevel,0.68);
vec3 winterSage=mix(vec3(0.16,0.21,0.26),vec3(0.56,0.67,0.73),plantLit);
vec3 frostWhite=mix(vec3(0.22,0.27,0.38),vec3(0.93,0.97,1.00),plantLit);

float tipSnow=smoothstep(0.22,0.88,tipFrac*0.72 + frostPatch*0.42);
vec3 targetCol=mix(winterSage,frostWhite,0.34 + 0.62*tipSnow);
float blend=green*coverAmt*distFade*(0.52 + 0.36*tipSnow);
scene=mix(scene,targetCol,min(blend,0.86));
}
void snowDistantHorizon(inout vec3 scene,vec3 hit,vec3 normal,float horizDist,float water,float dayLevel) {
if (Ground <=0.01 || water > 0.5) return;
float height=0.5 + 0.5*MoodDetail[1].x;
float farBlend=smoothstep(48.0,64.0,horizDist)*smoothstep(0.0,0.12,height);
if (farBlend <=0.001) return;
float upFace=smoothstep(0.62,0.88,normal.y);
if (upFace <=0.001) return;
float thaw=Ground < 0.9?smoothstep(1.0 - 1.15*Ground,1.15 - 1.15*Ground,0.5 + 0.5*vnoise(hit.xz*0.10)):1.0;
vec3 snowWhite=mix(vec3(0.20,0.24,0.34),vec3(0.93,0.96,1.0),dayLevel);
vec3 drift=driftNoise(hit.xz*0.5);
float lit=0.78 + 0.22*saturate(0.5 + 0.5*drift.x);
scene=mix(scene,snowWhite*lit,farBlend*upFace*thaw*SnowCover*0.92);
}
void snowPostSurface(inout vec3 scene,inout float sceneLum,vec2 uv,vec3 hit,vec3 relHit,
vec3 materialColor,vec3 normal,vec3 rd,float depth,float viewZ,float dist,float water) {
float level=smoothstep(0.02,0.5,sceneLum);
float dayLevel=saturate(max(level,luminance(HazeColor)*1.30));
if (water > 0.0) snowIce(scene,hit,rd,dist,water,level);
snowFoliageTransform(scene,materialColor,hit,normal,dist,dayLevel);
snowPlantFrost(scene,materialColor,hit,dist,water,dayLevel);
snowDistantHorizon(scene,hit,normal,length(relHit.xz),water,dayLevel);
scene*=snowClouds(hit);
sceneLum=luminance(scene);
}
const float SNOW_SHELL[3]=float[3](14.0,21.0,31.0);
const float SNOW_SHELL_CELL[3]=float[3](0.9,1.2,1.6);
vec3 snowCurtain(vec3 color,vec3 ro,vec3 rd,float dist,float sigma,float thickness) {
float amount=MoodDetail[2].y;
float across=length(rd.xz);
if (amount <=0.0 || across < 0.05) return color;
float wind=1.0 + MoodDetail[2].w;
vec3 shift=vec3(0.4*wind,-1.3,0.2*wind)*(Time*Speed);
float lit=max(min(luminance(HazeColor)*1.1,1.0),0.15 + 0.85*luminance(color));
for (int i=0;i < 3;++i) {
float t=SNOW_SHELL[i]/across;
if (t > dist || t > 120.0) break;
float cell=SNOW_SHELL_CELL[i];
vec3 c=floor((ro + rd*t - shift)/cell);
if (hash13(c + float(i)*31.0) >=0.45*amount) continue;
vec3 h3=hash33(c + 5.0);
vec3 centre=(c + 0.5 + (h3 - 0.5)*0.7)*cell + shift;
float along=dot(centre - ro,rd);
if (along >=dist) continue;
float r=max(0.03,1.3*along*PixelWorld);
float body=1.0 - smoothstep(r*0.35,r,length(ro + rd*along - centre));
if (body <=0.0) continue;
float air=exp(-sigma*heightIntegral(ro,rd,along,GroundY - 2.0,thickness));
color=mix(color,ParticleColor*lit,body*air*(0.55 + 0.35*h3.x));
}
return color;
}
vec3 snowAir(vec3 color,vec3 ro,vec3 rd,float dist,float sigma,float thickness,float fog) {
return snowCurtain(color,ro,rd,dist,sigma,thickness);
}
float groundSpecks(vec3 hit,vec3 normal,float dist,float water,float fine,float share,
out float face,out float tint) {
tint=0.0;
face=smoothstep(0.75,0.92,normal.y)*(1.0 - water)
*(1.0 - smoothstep(fine*1.25,fine*2.1,dist));
if (face <=0.0) return 0.0;
vec2 speck=floor(hit.xz*fine);
float pick=hash12(speck + floor(hit.y)*17.0);
float heap=smoothstep(-0.2,0.6,vnoise(hit.xz*0.18));
tint=hash12(speck + 3.1);
return step(1.0 - (0.03 + 0.09*heap)*share,pick)*face;
}
void sakuraSettle(inout vec3 scene,inout float sceneLum,vec3 hit,
float dist,float water,float groundPixel) {
float face=(1.0 - water)*groundCoverSurface(hit,dist*PixelWorld)
*(1.0 - smoothstep(ViewDistance*0.65,ViewDistance,dist));
if (face <=0.0) return;
vec2 pattern=groundPatternXZ(hit);
float heap=smoothstep(-0.2,0.6,vnoise(pattern*0.18));
float fill=saturate(Ground*(0.15 + 0.55*heap));
vec3 tint=blossomTint();
float light=max(sceneLum*1.5,0.08);
float cover=fill*0.34;
vec3 average=BLOSSOM*vec3(0.98,0.84,0.91)*tint*light;
float detail=1.0 - smoothstep(0.012,0.034,groundPixel);
vec3 laid=mix(scene,average,cover);
if (detail > 0.0) {
vec4 petal=lyingPetal(pattern,10.0,fill,max(2.0*groundPixel,0.001),tint);
laid=mix(laid,mix(scene,petal.rgb*light,petal.a),detail);
}
float carpet=saturate(Ground - 1.0)*0.35*(0.4 + 0.6*heap);
laid=mix(laid,average,carpet);
scene=mix(scene,laid,face*min(SnowCover*1.3,1.0));
sceneLum=luminance(scene);
}
vec3 autumnTone(float pick) {
if (pick < 0.20) return vec3(0.78,0.16,0.07);
if (pick < 0.46) return vec3(0.90,0.42,0.08);
if (pick < 0.74) return vec3(0.95,0.70,0.15);
if (pick < 0.88) return vec3(0.70,0.68,0.18);
return vec3(0.50,0.30,0.12);
}
vec2 autumnTree(vec2 xz) {
vec2 p=xz/4.5;
vec2 base=floor(p - 0.5);
vec2 best=base;
float bestD=1.0e9;
for (int j=0;j < 2;++j) {
for (int i=0;i < 2;++i) {
vec2 c=mod(base + vec2(float(i),float(j)),256.0);
vec2 d=p - (base + vec2(float(i),float(j)) + 0.2 + 0.6*hash33(vec3(c,0.37)).xy);
float dd=dot(d,d);
if (dd < bestD) { bestD=dd;best=c;}
}
}
return best;
}
vec3 autumnCanopy(vec3 c,vec3 hit,vec3 block,float pick,float pixel) {
    vec3 tone = mix(vec3(0.86,0.32,0.06), vec3(0.96,0.66,0.12), pick);
    tone = mix(tone, vec3(0.72,0.14,0.06), smoothstep(0.74,0.84,pick));
    float fine = 1.0 - smoothstep(0.008,0.034,pixel);
    float shade = 1.20;
    if (MoodDetail[0].x > 0.0 || MoodDetail[0].z > 0.0) {
        vec2 tree = autumnTree(block.xz + 0.5);
        vec3 byTree = autumnTone(hash12(tree + 0.71));
        tone = mix(tone, byTree, MoodDetail[0].x);
        if (hash12(tree + 5.3) < MoodDetail[0].z) {
            vec3 dry = mix(tone, vec3(0.52,0.30,0.13), 0.60);
            float spread = fine > 0.0 ? vnoise(mod(hit.xz*4.2 + hit.y*2.7,256.0)) : 0.0;
            float leafy = mix(0.5, smoothstep(-0.36,0.36,spread), fine);
            tone = mix(vec3(0.30,0.25,0.21), dry, leafy);
            shade = mix(0.90, 1.20, leafy);
        }
    }
    if (fine > 0.0) {
        vec3 grain = mod(hit*5.5,256.0);
        shade += 0.07*fine*vnoise(grain.xz + grain.y*1.7);
    }
    return tone*(luminance(c)*shade/max(luminance(tone),0.05));
}
vec4 autumnLawn(vec3 c,vec3 hit,float pick,float pixel) {
    float dry = MoodDetail[1].y;
    if (dry <= 0.0) return vec4(c,0.0);
    float patchy = smoothstep(-0.45,0.45,vnoise(mod(hit.xz,256.0)*0.07) + (pick - 0.5)*0.3);
    float amount = saturate(dry*(0.45 + 1.4*patchy));
    float fine = 1.0 - smoothstep(0.010,0.036,pixel);
    float shade = 1.12;
    if (fine > 0.0) shade += 0.09*fine*vnoise(mod(hit.xz*4.5 + hit.y*1.3,256.0) + 9.1);
    vec3 straw = mix(vec3(0.80,0.68,0.24), vec3(0.85,0.78,0.48), smoothstep(0.55,0.95,patchy));
    straw = mix(straw, vec3(0.55,0.42,0.20), smoothstep(0.75,0.97,pick)*0.6);
    straw *= luminance(c)*shade/max(luminance(straw),0.05);
    return vec4(straw,amount);
}
vec2 autumnPuddle(vec2 xz,float lawn,float footprint) {
    vec3 broad = vnoiseD(xz*0.31 + 3.7);
    vec3 fine = vnoiseD(xz*1.07 + 9.1);
    float n = 0.7*broad.x + 0.3*fine.x;
    vec2 gradient = 0.217*broad.yz + 0.321*fine.yz;
    float aa = clamp(footprint*length(gradient),0.008,0.07);
    float edge = 0.6 - 0.55*MoodDetail[1].z + 0.3*lawn;
    return vec2(smoothstep(edge - aa,edge + 0.03 + aa,n),
        smoothstep(edge - 0.05 - aa,edge + aa,n));
}
vec4 overLayer(vec4 under,vec4 over) {
float a=over.a + under.a*(1.0 - over.a);
return vec4((over.rgb*over.a + under.rgb*under.a*(1.0 - over.a))/max(a,0.0001),a);
}
vec4 autumnRidge(vec3 rd) {
if (MoodDetail[2].z < 0.5 || rd.y > 0.06 || rd.y < -0.10) return vec4(0.0);
vec2 d=normalize(rd.xz + vec2(0.0001, 0.0));
float aa=PixelWorld;
float hFade=smoothstep(-0.09, -0.005, rd.y);
float far=0.020 + 0.011*vnoise(d*2.8 + 1.4) + 0.005*vnoise(d*9.5 + 4.0);
float mid=0.012 + 0.008*vnoise(d*4.6 + 6.2) + 0.003*vnoise(d*24.0 + 1.1);
float near=0.0065 + 0.0045*vnoise(d*7.5 + 8.3) + 0.0024*abs(sin(atan(d.y, d.x)*220.0 + vnoise(d*40.0)*3.0))*(0.5 + 0.5*vnoise(d*90.0));
float inFar=1.0 - smoothstep(far - aa,far + aa,rd.y);
float inMid=1.0 - smoothstep(mid - aa,mid + aa,rd.y);
float inNear=1.0 - smoothstep(near - aa,near + aa,rd.y);
if (inFar <=0.0 && inMid <=0.0 && inNear <=0.0) return vec4(0.0);
vec3 farCol=mix(SkyHorizon,vec3(0.46,0.49,0.64),0.48);
vec3 midCol=mix(SkyHorizon,vec3(0.42,0.28,0.26),0.55);
float m=vnoise(d*55.0 + 3.3)*0.5 + 0.5;
vec3 forest=mix(vec3(0.46,0.16,0.06),vec3(0.64,0.44,0.12),m);
forest*=0.82 + 0.28*saturate(dot(d,normalize(SunDir.xz + vec2(0.0001,0.0))));
forest=mix(forest,SkyHorizon,0.18);
vec3 res=mix(farCol, midCol, inMid);
res=mix(res, forest, inNear);
return vec4(res, max(inFar, max(inMid, inNear)) * hFade);
}
vec4 autumnCirrus(vec3 rd,float mu) {
float amount=MoodDetail[2].x;
if (amount <=0.0 || rd.y <=0.0) return vec4(0.0);
vec2 p=rd.xz/(rd.y + 0.12);
vec2 q=vec2(p.x*0.8 + p.y*0.45,p.y*0.22 - p.x*0.12)*1.4 + vec2(Time*0.010,Time*0.003);
float n=vnoise(q)*0.65 + vnoise(vec2(q.x*6.0,q.y*1.6) + 5.3)*0.35;
float t=mix(0.55,-0.15,amount);
float c=smoothstep(t,t + 0.5,n)*smoothstep(0.03,0.25,rd.y);
if (c <=0.0) return vec4(0.0);
float sunOn=saturate(luminance(SkySun)*4.0);
float toSun=pow(saturate(mu*0.5 + 0.5),6.0)*sunOn;
vec3 col=mix(vec3(0.94,0.93,0.95),vec3(1.0,0.86,0.62),toSun);
col +=SkySun*(c*(1.0 - c)*4.0*henyeyGreenstein(mu,0.8)*0.03*sunOn);
return vec4(col,c*0.75);
}
float segmentDistance(vec2 p,vec2 a,vec2 b) {
vec2 ab=b - a;
float t=saturate(dot(p - a,ab)/max(dot(ab,ab),1.0e-10));
return length(p - a - ab*t);
}
vec4 autumnBirds(vec3 rd) {
float often=MoodDetail[2].y;
if (often <=0.0 || rd.y < 0.05) return vec4(0.0);
float period=mix(150.0,45.0,often);
float cycle=floor(Time/period);
float u=(Time - cycle*period)/40.0;
if (u >=1.0 || hash12(vec2(cycle,3.7)) > 0.4 + 0.6*often) return vec4(0.0);
vec3 h=hash33(vec3(cycle,1.3,7.1));
float way=h.x < 0.5?-1.0:1.0;
float az=h.y*6.2831853 + way*1.4*(u - 0.5);
float el=0.25 + 0.35*h.z;
vec3 flock=vec3(cos(el)*cos(az),sin(el),cos(el)*sin(az));
float facing=dot(rd,flock);
if (facing < 0.99) return vec4(0.0);
vec3 ahead=vec3(-sin(az),0.0,cos(az))*way;
vec3 skyUp=normalize(vec3(0.0,1.0,0.0) - flock*flock.y);
vec2 lp=vec2(dot(rd,ahead),dot(rd,skyUp))/facing;
float span=0.011 + 0.004*h.x;
float level=sin(el),upright=cos(el);
const float AWAY=1.2;
vec2 heading=vec2(cos(AWAY),-sin(AWAY)*level);
vec2 wing=vec2(-sin(AWAY),-cos(AWAY)*level);
float aa=PixelWorld;
int count=9 + int(h.y*6.0);
float cover=0.0;
for (int i=0;i < 15;++i) {
if (i >=count) break;
float k=float((i + 1)/2);
float side=(i - 2*(i/2))==0?1.0:-1.0;
vec2 at=(-heading*1.25 + wing*side*0.9)*(k*span);
at +=vec2(sin(Time*0.7 + float(i)*1.9),cos(Time*0.5 + float(i)*2.3))*span*0.15;
vec2 b=lp - at;
if (dot(b,b) > span*span) continue;
float beat=sin(Time*6.2 + float(i)*0.85 + h.z*20.0);
vec2 raise=vec2(0.0,beat*upright*span);
vec2 elbow=wing*(0.24*span) + vec2(0.0, 0.06*span);
vec2 tip=wing*(0.52*span) - heading*(0.14*span);
float bodyW=segmentDistance(b,heading*(-0.32*span),heading*(0.30*span));
float wingR=min(segmentDistance(b,vec2(0.0),elbow + raise*0.14),
segmentDistance(b,elbow + raise*0.14,tip + raise*0.32));
float wingL=min(segmentDistance(b,vec2(0.0),-vec2(wing.x,-wing.y)*(0.24*span) + vec2(0.0,0.06*span) + raise*0.14),
segmentDistance(b,-vec2(wing.x,-wing.y)*(0.24*span) + vec2(0.0,0.06*span) + raise*0.14,-wing*(0.52*span) - heading*(0.14*span) + raise*0.32));
float d=min(bodyW,min(wingR,wingL));
float w=max(0.05*span,0.6*aa);
cover=max(cover,(1.0 - smoothstep(w - 0.5*aa,w + 0.5*aa,d))*min(1.0,0.05*span/w + 0.35));
}
return vec4(mix(vec3(0.10,0.09,0.09),SkyHorizon,0.25),cover*0.9);
}
vec4 autumnSkyOver(vec3 rd,float mu) {
vec4 over=autumnRidge(rd);
vec4 cirrus=autumnCirrus(rd,mu);
if (cirrus.a > 0.0) over=overLayer(over,cirrus);
vec4 birds=autumnBirds(rd);
if (birds.a > 0.0) over=overLayer(over,birds);
return over;
}
vec3 autumnDew(vec3 hit,vec3 rd,vec3 sun,float groundPixel) {
    const float radius = 0.12;
    float pixel = groundPixel*20.0;
    float resolved = 1.0 - smoothstep(0.28,0.62,pixel);
    if (resolved <= 0.0) return vec3(0.0);
    float size = sqrt(radius*radius + pixel*pixel);
    float coverage = resolved*radius*radius/(size*size);
    vec2 q = hit.xz*20.0;
    vec2 first = floor(q - 0.5);
    float light = 0.0;
    for (int y = 0; y < 2; ++y) {
        for (int x = 0; x < 2; ++x) {
            vec2 cell = first + vec2(x,y);
            if (hash12(cell + 0.5) < 1.0 - 0.15*MoodDetail[1].w) continue;
            vec2 at = cell + 0.3 + 0.4*vec2(hash12(cell + 1.3),hash12(cell + 2.9));
            float drop = 1.0 - smoothstep(0.16,1.0,length(q - at)/size);
            if (drop <= 0.0) continue;
            vec3 facet = normalize(vec3(hash12(cell + 4.1) - 0.5,0.5,hash12(cell + 6.7) - 0.5));
            float glint = pow(saturate(dot(reflect(rd,facet),sun)),24.0);
            light += (0.12 + 2.6*glint)*drop;
        }
    }
    return SkySun*light*coverage;
}
vec3 autumnMirror(vec3 hit,vec3 refl,vec3 sky) {
mat4 viewProj=mat4(MoodDetail[4],MoodDetail[5],MoodDetail[6],MoodDetail[7]);
vec3 reflected=sky;
float remaining=1.0;
float t=0.25;
for (int i=0;i < 9;++i) {
vec3 p=hit + refl*t;
vec4 clip=viewProj*vec4(p - CamPos,1.0);
if (clip.w <=0.0) break;
vec2 at=clip.xy/clip.w*0.5 + 0.5;
if (at.x < 0.0 || at.y < 0.0 || at.x > 1.0 || at.y > 1.0) break;
float depth=textureLod(Sampler1,at,0.0).r;
if (!depthIsFar(depth)) {
vec3 there=worldPosFromDepth(at,depth);
float scene=length(there - CamPos);
float ray=length(p - CamPos);
float gap=ray - scene;
vec2 edge=min(at,1.0 - at);
float confidence=smoothstep(0.035,0.16,gap)
    *(1.0 - smoothstep(0.42 + 0.25*t,0.62 + 0.35*t,gap))
    *smoothstep(0.05,0.20,there.y - hit.y)
    *smoothstep(0.0,0.075,min(edge.x,edge.y));
if (confidence > 0.0) {
    float weight=0.52*confidence*remaining;
    reflected += (textureLod(Sampler0,at,0.0).rgb - sky)*weight;
    remaining -=weight;
}
}
t*=1.55;
}
return reflected;
}
void autumnSurface(inout vec3 scene,inout float sceneLum,vec3 materialColor,vec3 hit,vec3 normal,
vec3 rd,vec3 sun,float dist,float water,float groundPixel) {
vec3 c=scene;
vec3 block=mod(floor(renderedBlockProbe(hit)),256.0);
float pick=hash13(block);
float pixel=dist*PixelWorld;
float support=groundCoverSurface(hit,pixel);
float verified=mapHasColumn(hit)?surfaceMapFade(hit):0.0;
float green=greenness(materialColor);
float upward=smoothstep(0.32,0.88,normal.y);
float flank=1.0 - smoothstep(0.25,0.78,abs(normal.y));
float below=1.0 - smoothstep(-0.78,-0.32,normal.y);
float high=smoothstep(GroundY + 0.4,GroundY + 3.2,hit.y);
float crown=max(below,max(flank*(0.38 + 0.35*high),upward*high*0.24));
bool inCanopy=verified > 0.0 && mapCanopyContains(hit);
float exact=inCanopy?foliageGreenScore(materialColor,true):0.0;
float leaf=mix(green*crown,exact,verified)*(1.0 - water);
float lawn=green*saturate(support + upward*(1.0 - crown)*(1.0 - verified))*(1.0 - water);
if (leaf > 0.0) {
float evergreen=MoodDetail[0].y*smoothstep(0.7,0.9,materialColor.b/max(materialColor.r,0.001));
float turned=leaf*0.90*(1.0 - evergreen);
vec3 canopy=autumnCanopy(c,hit,block,pick,pixel/max(abs(dot(normal,rd)),0.36));
float against=pow(saturate(dot(rd,sun)),3.0)*saturate(0.3 - dot(normal,sun));
scene += (canopy - c)*turned + canopy*SkySun*(0.28*against*turned);
}
if (lawn > 0.0) {
vec4 straw=autumnLawn(c,hit,pick,pixel/max(abs(rd.y),0.36));
scene += (straw.rgb - c)*lawn*straw.a;
}
float level=support*(1.0 - water);
if (MoodDetail[1].z > 0.0 && level > 0.0 && dist < 64.0) {
vec2 pud=autumnPuddle(hit.xz,lawn,groundPixel)*level*step(0.3,openSky(hit,hit.y))
*(1.0 - smoothstep(48.0,64.0,dist));
if (pud.y > 0.0) {
scene*=1.0 - 0.2*pud.y;
if (pud.x > 0.0) {
vec2 rip=vec2(sin(dot(hit.xz,vec2(5.3,2.1)) + Time*1.9),
sin(dot(hit.xz,vec2(-1.7,6.1)) - Time*1.6))*0.025;
vec3 surface=normalize(vec3(rip.x,1.0,rip.y));
vec3 refl=reflect(rd,surface);
refl.y=abs(refl.y);
float rmu=dot(refl,sun);
vec3 sky=moodSky(refl,rmu) + SkySun*pow(saturate(rmu),320.0)*3.0;
sky=autumnMirror(hit,refl,sky);
float fresnel=0.03 + 0.97*pow(1.0 - saturate(dot(-rd,surface)),5.0);
vec3 under=mix(scene*0.4,vec3(0.20,0.15,0.10)*luminance(scene)*2.0,0.6);
scene=mix(scene,mix(under,sky,saturate(fresnel*1.4 + 0.25)),pud.x);
}
}
}
if (MoodDetail[1].w > 0.0 && lawn > 0.22 && level > 0.0 && dist < 26.0)
scene +=autumnDew(hit,rd,sun,groundPixel)*lawn*level*smoothstep(0.22,0.42,lawn)
    *smoothstep(0.05,0.3,luminance(c))*(1.0 - smoothstep(18.0,26.0,dist));
sceneLum=luminance(scene);
}
float autumnWall(vec3 hit) {
    vec2 grid = hit.xz - CamPos.xz - MapOrigin.xz;
    ivec2 cell = ivec2(floor(grid));
    vec2 local = fract(grid) - 0.5;
    float wall = 0.0;
    for (int z = -1; z <= 1; ++z) {
        for (int x = -1; x <= 1; ++x) {
            if (x == 0 && z == 0) continue;
            ivec2 neighbor = ivec2(x,z);
            float distance = length(max(abs(local - vec2(neighbor)) - 0.5,0.0));
            wall = max(wall,supportBlocker(cell + neighbor,hit.y,distance));
        }
    }
    return wall;
}
float autumnLeafTopped(vec2 xz) {
vec4 column=mapAt(vec3(xz.x,0.0,xz.y));
return column.a > 0.5 && abs(column.b - 3.0) < 0.5?1.0:0.0;
}
float autumnUnderTrees(vec3 hit) {
vec2 p=hit.xz*0.5 - 0.5;
vec2 i=floor(p);
vec2 f=smoothstep(0.0,1.0,p - i);
vec2 at=i*2.0 + 1.0;
return mix(mix(autumnLeafTopped(at),autumnLeafTopped(at + vec2(2.0,0.0)),f.x),
mix(autumnLeafTopped(at + vec2(0.0,2.0)),autumnLeafTopped(at + vec2(2.0)),f.x),f.y);
}
struct GroundFootprint {
    float radius;
    float sampleWidth;
    vec2 sampleOffset;
};
vec4 autumnFloatingLeaves(vec2 pattern,float cover,GroundFootprint groundSamples,out float shadow) {
    const float cells = 2.6;
    const vec2 offset = vec2(0.37,0.61);
    vec2 q = pattern*cells + offset;
    vec2 base = floor(q - 0.5);
    vec4 found = vec4(0.0);
    float pigmentWeight = 0.0;
    shadow = 0.0;
    for (int j = 0; j < 2; ++j) {
        for (int i = 0; i < 2; ++i) {
            vec2 cell = base + vec2(i, j);
            vec3 h = hash33(vec3(cell,5.9));
            float presence = 1.0 - smoothstep(cover - 0.08, cover, h.x);
            if (presence <= 0.0) continue;
            vec3 k = fract(h*vec3(7.31,13.7,5.3) + h.yzx);
            float size = 0.39 + 0.14*h.z;
            vec2 center = cell + 0.5 + 0.28*(vec2(h.z,k.z) - 0.5);
            vec2 delta = q - center;
            float reach = size + max(0.80*groundSamples.sampleWidth*cells,0.12)
                + length(groundSamples.sampleOffset)*cells;
            if (dot(delta,delta) > reach*reach) continue;
            vec2 turn = normalize(k.xy - 0.5 + 0.001);
            mat2 rotation=mat2(turn.x,turn.y,-turn.y,turn.x);
            vec2 local=rotation*delta/size;
            float species = fract(h.x*13.7 + h.z);
            float footprint=groundSamples.sampleWidth*cells/size;
            vec2 stepUv=rotation*groundSamples.sampleOffset*cells/size;
            vec2 a=local - stepUv;
            float blade=botanicalLeafBlade(a,species);
            float stem=botanicalLeafStem(a);
            float coverage=botanicalGroundCoverage(blade,stem,footprint);
            if (dot(stepUv,stepUv) > 0.000001) {
                vec2 b=local + stepUv;
                float otherBlade=botanicalLeafBlade(b,species);
                float otherStem=botanicalLeafStem(b);
                coverage=0.5*(coverage + botanicalGroundCoverage(otherBlade,otherStem,footprint));
                blade=0.5*(blade + otherBlade);
                stem=0.5*(stem + otherStem);
            }
            float distance = min(blade, stem - 0.026);
            float contact = (1.0 - smoothstep(0.0,0.16,distance))*(1.0 - coverage);
            shadow = max(shadow,contact*presence);
            float alpha = coverage*presence;
            if (alpha <= 0.0) continue;

            float seed = fract(h.z*11.3 + h.y);
            float shade = botanicalLeafShade(local, species, distance, h.y, footprint);
            vec2 leafBlock = floor((center - offset)/cells) + 0.5;
            vec3 treeTone = autumnTone(hash12(autumnTree(leafBlock) + 0.71));
            vec3 color = mix(autumnTone(seed),treeTone,0.5)*(0.85 + 0.3*fract(seed*7.7));
            float depth = fract(h.y*3.17 + h.z*5.3);
            float weight = alpha*(0.8 + 0.4*depth);
            shade *= 0.88 + 0.22*depth;
            found.rgb += color*shade*weight;
            pigmentWeight += weight;
            found.a += alpha*(1.0 - found.a);
        }
    }
    return vec4(found.rgb/max(pigmentWeight,0.0001), found.a);
}
float autumnLitterPresence(float cover) {
    const float fade = 0.08;
    float t = saturate(cover/fade);
    return max(0.0,cover - fade) + fade*t*t*t*(1.0 - 0.5*t);
}
void autumnSettle(inout vec3 scene,inout float sceneLum,vec3 hit,vec3 normal,float dist,
float water,float materialLum,GroundFootprint groundSamples) {
    bool afloat = water > 0.5;
    float surface = afloat ? smoothstep(0.90,0.99,normal.y) : groundCoverSurface(hit,dist*PixelWorld);
    if (surface <= 0.0) return;
    float opacity = surface*saturate(SnowCover*1.5);
    if (!afloat && ncBroadGroundCover(Sampler3,columnCell(hit.xz))) {
        opacity *= 1.0 - ncAutumnGroundDetail(hit - CamPos,PixelWorld);
    }
    if (opacity <= 0.0) return;

    float mapWeight = mapHasColumn(hit) ? surfaceMapFade(hit) : 0.0;
    vec2 pattern = groundPatternXZ(hit);
    float heap = smoothstep(-0.2,0.6,vnoise(pattern*0.18));
    float trees = mapWeight > 0.0 ? autumnUnderTrees(hit)*mapWeight : 0.0;
    float piles = !afloat && MoodDetail[1].x*mapWeight > 0.0
        ? MoodDetail[1].x*autumnWall(hit)*mapWeight : 0.0;
    float base = 0.18*Ground*(0.4 + 1.2*heap);
    float under = afloat ? 0.0 : min(base*(2.2 + 4.0*piles) + 0.9*trees*Ground,0.97);
    float over = min((base*(0.8 + 2.0*piles) + 0.4*trees*Ground)*(afloat ? 0.5 : 1.0),0.9);
    float light = afloat ? max(sceneLum*1.5,0.3) : max(materialLum*1.65,0.08);
    float presenceUnder = autumnLitterPresence(under);
    float presenceOver = autumnLitterPresence(over);
    float meanLow = 0.114*presenceUnder;
    float meanHigh = 0.237*presenceOver;
    vec4 low = vec4(vec3(0.42,0.27,0.13)*meanLow,meanLow);
    vec3 treeTone = autumnTone(hash12(autumnTree(pattern) + 0.71));
    vec4 high = vec4(mix(vec3(0.814,0.468,0.116),treeTone,0.5)*meanHigh,meanHigh);
    float shadow = 0.08*presenceOver;
    if (afloat) {
        float detail = 1.0 - smoothstep(0.011,0.036,groundSamples.radius);
        if (detail > 0.0) {
            vec2 drift = vec2(Time*0.04,Time*0.025);
            float coverShadow;
            vec4 art = autumnFloatingLeaves(pattern + drift,over,groundSamples,coverShadow);
            high = mix(high,vec4(art.rgb*art.a,art.a),detail);
            shadow = mix(shadow,coverShadow,detail);
        }
        high.rgb *= vec3(0.8,0.72,0.7);
    }
    scene = scene*(1.0 - opacity*low.a) + low.rgb*light*opacity;
    scene *= 1.0 - 0.35*shadow*opacity;
    scene = scene*(1.0 - opacity*high.a) + high.rgb*light*opacity;
    sceneLum = luminance(scene);
}
float autumnMistDepth(vec3 ro,vec3 rd,float dist) {
    float amount = MoodDetail[2].w;
    if (amount <= 0.0) return 0.0;
    float integ = heightIntegral(ro,rd,min(dist,220.0),GroundY - 1.0,4.0);
    vec3 probe = ro + rd*clamp(dist*0.5,2.0,48.0);
    float banks = 0.45 + 0.55*smoothstep(-0.5,0.5,vnoise(probe.xz*0.05 + vec2(Time*0.02,Time*0.008)));
    return 0.031*amount*banks*integ;
}
float snowFrostCover(vec2 frameUv,float knob,out float crystal) {
    crystal=0.0;
    if (knob <= 0.001) return 0.0;
    float r=length(frameUv);
    float reach=saturate(knob*1.35)*(0.94 + 0.06*sin(Time*0.21));
    float startR=mix(1.06,0.76,saturate(knob));
    float edge=pow(smoothstep(startR,1.42,r),1.25)*reach;
    if (edge <= 0.002) return 0.0;
    vec2 angDir=normalize(frameUv + vec2(0.0001));
    float fern=abs(snoise(vec3(frameUv*5.8 + angDir*1.1,3.7)));
    float facet=1.0 - abs(snoise(vec3(frameUv*17.5,9.1)));
    crystal=(1.0 - fern)*0.58 + facet*0.42 - 0.48;
    return smoothstep(0.06,0.88,saturate(edge*(0.88 + crystal*0.62)));
}
vec3 snowFrost(vec3 color,vec2 frameUv) {
    float knob=MoodDetail[0].x;
    if (SnowCover <=0.0 || knob <=0.001) return color;
    float crystal;
    float frost=snowFrostCover(frameUv,knob,crystal);
    if (frost <=0.001) return color;
    float air=luminance(HazeColor);
    vec3 frosted=mix(color,HazeColor*1.06,0.58) + vec3(crystal*0.09*air);
    return mix(color,frosted,frost*0.85);
}
GroundFootprint groundFootprint(vec3 rd,vec3 rayDx,vec3 rayDy,float dist) {
float ry=rd.y < 0.0?min(rd.y,-0.015):max(rd.y,0.015);
vec2 planeDx=rayDx.xz - rd.xz*(rayDx.y/ry);
vec2 planeDy=rayDy.xz - rd.xz*(rayDy.y/ry);
float x=dot(vec2(planeDx.x,planeDy.x),vec2(planeDx.x,planeDy.x));
float y=dot(vec2(planeDx.y,planeDy.y),vec2(planeDx.y,planeDy.y));
float xy=planeDx.x*planeDx.y + planeDy.x*planeDy.y;
float gap=sqrt((x - y)*(x - y) + 4.0*xy*xy);
float major=0.5*(x + y + gap);
float minor=0.5*max(x + y - gap,0.0);
float width=dist*sqrt(major);
float thin=dist*sqrt(minor);
float split=smoothstep(1.30,2.40,width/max(thin,0.0001))*smoothstep(0.004,0.012,width);
vec2 axis=x >= y?vec2(major - y,xy):vec2(xy,major - x);
axis/=max(length(axis),0.0000001);
return GroundFootprint(0.5*width,max(0.001,max(thin,width*(1.0 - 0.50*split))),axis*(0.24*width*split));
}
void main() {
vec2 uv=texCoord;
float aspect=Resolution.x/max(Resolution.y,1.0);
float depth=textureLod(Sampler1,uv,0.0).r;
bool isSky=depthIsFar(depth);
vec3 eyeOffset=atmosphereEyeOffset();
vec3 ro=CamPos + eyeOffset;
vec3 rd=atmosphereDirection(uv,eyeOffset);
vec3 offset=isSky?rd*4000.0:relativePosFromDepth(uv,depth) - eyeOffset;
vec3 hit=ro + offset;
float skyMask=isSky?1.0:0.0;
float dist=length(offset);
float viewZ=1.0/max(unprojectAtmosphere(uv,depth).w,0.000001);
float up=saturate(rd.y);
GroundFootprint footprint=GroundFootprint(0.0,0.001,vec2(0.0));
if (Kind==3 || Kind==4) {
footprint=groundFootprint(rd,dFdx(rd),dFdy(rd),dist);
}
float groundPixel=footprint.radius;
vec3 sun=normalize(SunDir);
float mu=dot(rd,sun);
float sunOn=saturate(luminance(SkySun)*4.0);
float thickness=hazeThickness();
float integ=heightIntegral(ro,rd,min(dist,400.0),GroundY - 2.0,thickness);
float sigma=Haze*0.012;
float farHaze=smoothstep(ViewDistance*0.55,ViewDistance*0.98,dist)*(1.0 - skyMask);
float optical=sigma*integ*(1.0 + 0.6*farHaze);
if (Kind==4) optical=optical*0.72 + autumnMistDepth(ro,rd,dist);
float fogAmount=saturate(1.0 - exp(-optical));
fogAmount*=mix(1.0,1.0 - 0.85*pow(up,0.6),skyMask);
float softPx=3.5*saturate(fogAmount*1.4)*(1.0 - skyMask);
vec3 scene=sampleSceneSoft(uv,Kind==1?softPx*0.6:softPx,depth,viewZ);
float sceneLum=luminance(scene);
float near=1.0 - smoothstep(ViewDistance*0.65,ViewDistance*1.0,dist);
if (!isSky && (Relight > 0.0 || Occlusion > 0.0 || SnowCover > 0.0)) {
ivec2 groundCell=columnCell(hit.xz);
vec4 groundColumn=ncColumnAt(Sampler3,groundCell);
vec3 rawNormal=surfaceNormal(uv,hit,depth,rd);
float horizMask=smoothstep(0.55,0.85,rawNormal.y);
float groundPlane=(Kind == 1)
    ? 0.0
    : supportPlaneWeight(hit,groundCell,groundColumn,dist*PixelWorld)*horizMask;
vec3 groundNormal=vec3(0.0,1.0,0.0);
vec3 normal=groundPlane > 0.999?groundNormal:normalize(mix(rawNormal,groundNormal,groundPlane));
if (groundPlane > 0.999) hit=exactSupportHit(hit,ro,rd,groundCell,groundColumn);
vec3 materialColor=textureLod(Sampler0,uv,0.0).rgb;
float water=waterAt(hit,normal,materialColor,dist,groundPlane);
if (Kind==3) sakuraSurface(scene,sceneLum,materialColor,hit,normal,rd,sun,dist,water,groundPixel);
else if (Kind==4) autumnSurface(scene,sceneLum,materialColor,hit,normal,rd,sun,dist,water,groundPixel);
float closeFade=(Kind == 1) ? smoothstep(0.25,0.90,dist) : smoothstep(0.18,0.65,dist);
float facing=max(dot(normal,normalize(LightDir)),0.0);
vec3 light=(Kind == 1)
    ? (1.0 + Relight*near*closeFade*(LightGain*facing))
    : (1.0 + Relight*near*closeFade*(LightGain*facing - 0.30*(1.0 - facing)));
scene*=light;
float occluded=0.0;
if (Occlusion > 0.0 && near > 0.0 && closeFade > 0.001) {
occluded=ambientOcclusion(uv,hit,normal,dist,groundPlane);
scene*=1.0 - Occlusion*near*closeFade*occluded*0.75;
}
if (SnowCover > 0.0) {
if (Kind==1) snowPostSurface(scene,sceneLum,uv,hit,hit - CamPos,materialColor,normal,rd,depth,viewZ,dist,water);
else if (Ground > 0.0) {
if (Kind==3) sakuraSettle(scene,sceneLum,hit,dist,water,groundPixel);
else if (Kind==4) autumnSettle(scene,sceneLum,hit,normal,dist,water,luminance(materialColor),footprint);
}
}
}
vec3 skyCol=isSky?moodSky(rd,mu):vec3(0.0);
vec4 skyOver=Kind==4 && isSky?autumnSkyOver(rd,mu):vec4(0.0);
vec3 color=mix(scene,skyCol,skyMask*SkyMix);
if (skyOver.a > 0.0) color=mix(color,skyOver.rgb,skyOver.a*skyMask);
vec3 glow=vec3(0.0);
if (Lights > 0.001) {
vec4 bokeh=textureLod(Sampler2,uv,0.0);
float sourceDist=BokehFocus*bokeh.a/max(1.0 - bokeh.a,0.0001);
float seen=isSky?1.0:1.0 - smoothstep(max(0.20,dist*0.025),max(0.55,dist*0.07),sourceDist - dist);
glow=bokeh.rgb*Lights*seen;
}
vec3 hazeTint=HazeColor*(0.85 + 0.15*saturate(rd.y + 0.5));
float hazeSun=sunOn > 0.0?henyeyGreenstein(mu,0.7)*0.035*sunOn:0.0;
hazeTint +=SkySun*hazeSun;
hazeTint +=glow*1.5;
color=mix(color,hazeTint,fogAmount);
if (Kind==1) color=snowAir(color,ro,rd,dist,sigma,thickness,fogAmount);
else if (Kind==3) color=mix(color,mix(hazeTint,vec3(0.62,0.64,0.80),0.4),sakuraMist(ro,rd,dist));
float sunRad=length(SunScreen.xy - vec2(0.5));
float sunOnScreen=SunScreen.z*(1.0 - smoothstep(1.1,2.6,sunRad));
if (sunOnScreen > 0.001 && Rays > 0.001) {
sunOnScreen*=skySourceVisibility(SunScreen.xy,3.0/Resolution);
}
if (Rays > 0.001 && sunOnScreen > 0.001 && sunOn > 0.0) {
float jitter=hash12(gl_FragCoord.yx + vec2(17.0,59.0));
float mask=godRaysMask(uv,SunScreen.xy,jitter);
float angular=pow(saturate(mu*0.5 + 0.5),3.0);
float texture3=0.75 + 0.25*snoise(vec3(rd*6.0 + vec3(0.0,Time*0.1,0.0)));
float rays=mask*angular*sunOnScreen*Rays*texture3;
rays*=mix(fogAmount,1.0,skyMask);
float dy=rd.y - sun.y;
float angSq=max(2.0*(1.0 - mu),0.0);
float disc=exp(-angSq*2600.0);
float dx2=max(angSq - dy*dy,0.0);
float streak=exp(-(dy*dy*850.0 + dx2*34.0));
vec3 sunGlow=SkySun*(disc + streak*0.35)*skyMask;
sunGlow*=sunOnScreen*Rays;
color=screenBlend(color,SkySun*rays*0.8 + sunGlow);
}
color=mix(color,gradeColor(color),Grade);
if (Lights > 0.001) color=screenBlend(color,glow);
if (Kind==3 && Amount > 0.001) {
color +=hotaru(ro,rd,dist);
}
vec2 frameUv=(uv - 0.5)*2.0;
if (Kind==1) color=snowFrost(color,frameUv);
float edge2=dot(frameUv,frameUv)*0.5;
float vigCurve=edge2*edge2;
color*=1.0 - Vignette*0.48*vigCurve;
float d1=hash12(floor(gl_FragCoord.xy) + vec2(17.0,74.0));
float d2=hash12(floor(gl_FragCoord.xy) + vec2(59.0,113.0));
color +=(d1 + d2 - 1.0)*(1.0/255.0);
float outLum=luminance(color);
color/=1.0 + max(outLum - 0.985,0.0)*1.6;
OutColor=vec4(saturate3(color),1.0);
}
