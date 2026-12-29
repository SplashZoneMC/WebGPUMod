// Ported from post/entity_sobel.fsh (GLSL 330, separate shader objects) to WGSL.
// Entry point: fs_main.
// Default variant only: GLSL preprocessor defines that the host selects per draw
// (OIT_*, GLINT, PER_FACE_LIGHTING, EMISSIVE, NO_OVERLAY, DISSOLVE, ALPHA_CUTOUT,
// IMPROVED_FOG, CHECK_WATER_MASK, MULTIDRAW_TERRAIN, AFFECTED_BY_FOG_AND_LIGHT,
// IS_GRAYSCALE) are NOT set here; WebGPU depth is zero-to-one so
// RENDERPEARL_DEPTH_IS_ZERO_TO_ONE is assumed throughout.
// @group(0) bindings: 0=DynamicTransforms 1=Projection 2=Fog 3=Globals 4=Lighting
//   5=TerrainUniform 6=ChunkSection 7/8=per-shader config uniforms (see below),
//   16+=texture/sampler pairs, 24=storage buffers. Host must pack uniform buffers
//   with WGSL layout rules.


struct SamplerInfo {
    OutSize: vec2<f32>,
    InSize: vec2<f32>,
}
@group(0) @binding(7) var<uniform> samplerInfo: SamplerInfo;
@group(0) @binding(16) var InSampler: texture_2d<f32>;
@group(0) @binding(17) var InSamplerSampler: sampler;

struct FragIn {
    @location(0) texCoord: vec2<f32>,
}

@fragment
fn fs_main(input: FragIn) -> @location(0) vec4<f32> {
    let texCoord = input.texCoord;
    let oneTexel = 1.0 / samplerInfo.InSize;
    let center = textureSample(InSampler, InSamplerSampler, texCoord);
    let left = textureSample(InSampler, InSamplerSampler, texCoord - vec2<f32>(oneTexel.x, 0.0));
    let right = textureSample(InSampler, InSamplerSampler, texCoord + vec2<f32>(oneTexel.x, 0.0));
    let up = textureSample(InSampler, InSamplerSampler, texCoord - vec2<f32>(0.0, oneTexel.y));
    let down = textureSample(InSampler, InSamplerSampler, texCoord + vec2<f32>(0.0, oneTexel.y));
    let leftDiff = abs(center.a - left.a);
    let rightDiff = abs(center.a - right.a);
    let upDiff = abs(center.a - up.a);
    let downDiff = abs(center.a - down.a);
    let total = clamp(leftDiff + rightDiff + upDiff + downDiff, 0.0, 1.0);
    let outColor = center.rgb * center.a + left.rgb * left.a + right.rgb * right.a + up.rgb * up.a + down.rgb * down.a;
    return vec4<f32>(outColor * 0.2, total);
}
