#!/usr/bin/env python3
"""Generate the same bounded Dual-Kawase filter in native shader dialects."""
import argparse
from pathlib import Path

ROOT=Path(__file__).resolve().parents[2]
FUNCTION=r'''vec4 ncKawaseSample(sampler2D image, vec2 uv, vec2 step, float up) {
    if(up < 0.5) {
        vec4 value=texture(image,uv)*4.0;
        value+=texture(image,uv+vec2(-step.x,-step.y));
        value+=texture(image,uv+vec2( step.x,-step.y));
        value+=texture(image,uv+vec2(-step.x, step.y));
        value+=texture(image,uv+vec2( step.x, step.y));
        return value/8.0;
    }
    vec4 value=texture(image,uv+vec2(-2.0*step.x,0.0));
    value+=texture(image,uv+vec2( 2.0*step.x,0.0));
    value+=texture(image,uv+vec2(0.0,-2.0*step.y));
    value+=texture(image,uv+vec2(0.0, 2.0*step.y));
    value+=texture(image,uv+vec2(-step.x,-step.y))*2.0;
    value+=texture(image,uv+vec2( step.x,-step.y))*2.0;
    value+=texture(image,uv+vec2(-step.x, step.y))*2.0;
    value+=texture(image,uv+vec2( step.x, step.y))*2.0;
    return value/12.0;
}
vec4 ncKawase(sampler2D image, vec2 uv, vec2 step, float up, float samples) {
    if(samples < 2.0) return ncKawaseSample(image,uv,step,up);
    if(up < 0.5) {
        // 13-tap Jimenez dual-box downsample: suppresses shimmer/fireflies without 4x/9x redundant bilinear loops.
        vec2 halfStep=step*0.5;
        vec4 inner=texture(image,uv+vec2(-halfStep.x,-halfStep.y))
                  +texture(image,uv+vec2( halfStep.x,-halfStep.y))
                  +texture(image,uv+vec2(-halfStep.x, halfStep.y))
                  +texture(image,uv+vec2( halfStep.x, halfStep.y));
        vec4 center=texture(image,uv);
        vec4 edges=texture(image,uv+vec2(-step.x,0.0))
                  +texture(image,uv+vec2( step.x,0.0))
                  +texture(image,uv+vec2(0.0,-step.y))
                  +texture(image,uv+vec2(0.0, step.y));
        vec4 corners=texture(image,uv+vec2(-step.x,-step.y))
                    +texture(image,uv+vec2( step.x,-step.y))
                    +texture(image,uv+vec2(-step.x, step.y))
                    +texture(image,uv+vec2( step.x, step.y));
        return inner*0.125 + center*0.125 + edges*0.0625 + corners*0.03125;
    }
    // 9-tap tent (quality 5) or 13-tap dual-ring tent (quality 6): smooth reconstruction up to 5.5x fewer fetches.
    vec4 center=texture(image,uv);
    vec4 card=texture(image,uv+vec2(-step.x,0.0))
             +texture(image,uv+vec2( step.x,0.0))
             +texture(image,uv+vec2(0.0,-step.y))
             +texture(image,uv+vec2(0.0, step.y));
    vec4 diag=texture(image,uv+vec2(-step.x,-step.y))
             +texture(image,uv+vec2( step.x,-step.y))
             +texture(image,uv+vec2(-step.x, step.y))
             +texture(image,uv+vec2( step.x, step.y));
    if(samples < 5.0) {
        return (center*4.0 + card*2.0 + diag)/16.0;
    }
    vec4 outer=texture(image,uv+vec2(-2.0*step.x,0.0))
              +texture(image,uv+vec2( 2.0*step.x,0.0))
              +texture(image,uv+vec2(0.0,-2.0*step.y))
              +texture(image,uv+vec2(0.0, 2.0*step.y));
    return (center*4.0 + card*2.0 + diag*2.0 + outer)/24.0;
}
float ncBlurDither(vec2 px) {
    return (fract(52.9829189 * fract(dot(px, vec2(0.06711056, 0.00583715)))) - 0.5) / 255.0;
}
vec3 ncSaturateBackdrop(vec3 rgb, bool lightMode) {
    float luma = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
    if (lightMode) {
        // 1:1 with HTML Light backdrop-filter: blur(32px) saturate(190%) brightness(1.05)
        // Damp deep-shadow chroma + cool porcelain screen lift so dark grass never turns muddy olive
        float sat = mix(1.32, 1.90, smoothstep(0.08, 0.45, luma));
        vec3 boosted = mix(vec3(luma), rgb, sat) * 1.05;
        float shadowWeight = (1.0 - luma) * (1.0 - luma);
        boosted += (vec3(1.0) - clamp(boosted, vec3(0.0), vec3(1.0))) * vec3(0.145, 0.158, 0.185) * shadowWeight;
        vec3 hi = max(boosted - vec3(0.90), vec3(0.0));
        boosted = min(boosted, vec3(0.90)) + hi / (vec3(1.0) + hi * 5.5);
        return clamp(boosted, vec3(0.0), vec3(1.0));
    }
    // 1:1 with HTML Dark backdrop-filter: blur(32px) saturate(170%) — Rec.709 luma-preserving chroma boost
    vec3 boosted = mix(vec3(luma), rgb, 1.70);
    // Soft highlight roll-off above 0.88 prevents harsh channel clipping on bright skies/lava
    vec3 hi = max(boosted - vec3(0.88), vec3(0.0));
    boosted = min(boosted, vec3(0.88)) + hi / (vec3(1.0) + hi * 6.5);
    return clamp(boosted, vec3(0.0), vec3(1.0));
}
'''


def generate_backdrop_assets(output: Path):
    base = Path(output) / 'assets/nightclient/shaders'
    (base / 'core').mkdir(parents=True, exist_ok=True)
    (base / 'include').mkdir(parents=True, exist_ok=True)
    (base / 'include/backdrop.glsl').write_text(FUNCTION, encoding='utf-8')
    for dialect in ['ubo', 'vulkan', 'pearl']:
        version = '330' if dialect in ('vulkan', 'pearl') else '150'
        explicit = 'layout(location = 0) ' if dialect == 'pearl' else ''
        extension = '#extension GL_ARB_separate_shader_objects : enable\n' if dialect == 'pearl' else ''
        shader = f'''#version {version}
{extension}uniform sampler2D InSampler;
layout(std140) uniform NightBlurConfig {{ vec2 BlurStep; float Upsample; float KernelSamples; }};
{explicit}in vec2 texCoord;
{explicit}out vec4 fragColor;
{FUNCTION}
// The sampled scene is RGB; per-surface opacity is supplied by GUI vertices.
void main() {{
    vec3 rgb=ncKawase(InSampler,texCoord,BlurStep,Upsample,KernelSamples).rgb;
    if(Upsample >= 1.5 || Upsample <= -0.5) {{
        bool lightMode = (Upsample >= 2.5 || Upsample <= -1.5);
        rgb=ncSaturateBackdrop(rgb, lightMode);
        rgb=clamp(rgb + vec3(ncBlurDither(gl_FragCoord.xy)), vec3(0.0), vec3(1.0));
    }}
    fragColor=vec4(rgb,1.0);
}}
'''
        (base / f'core/backdrop_{dialect}.fsh').write_text(shader, encoding='utf-8')
    print('Generated bounded integrated Dual-Kawase kernel and three native blur dialects')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, default=ROOT / 'modules/renderer/build/generated/resources')
    args = parser.parse_args()
    generate_backdrop_assets(args.output)


if __name__=='__main__':main()
