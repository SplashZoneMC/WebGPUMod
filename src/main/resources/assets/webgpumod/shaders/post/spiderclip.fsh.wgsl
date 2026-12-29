// Ported from post/spiderclip.fsh (GLSL 330, separate shader objects) to WGSL.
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
// GLSL clamp(scaledCoord, 0.0, 1.0); result was unused there and is dropped here too.


struct SamplerInfo {
    OutSize: vec2<f32>,
    InSize: vec2<f32>,
}
@group(0) @binding(7) var<uniform> samplerInfo: SamplerInfo;

struct SpiderConfig {
    Scissor: vec4<f32>,
    Vignette: vec4<f32>,
}
@group(0) @binding(8) var<uniform> spiderConfig: SpiderConfig;
@group(0) @binding(16) var InSampler: texture_2d<f32>;
@group(0) @binding(17) var InSamplerSampler: sampler;
@group(0) @binding(18) var BlurSampler: texture_2d<f32>;
@group(0) @binding(19) var BlurSamplerSampler: sampler;

struct FragIn {
    @location(0) texCoord: vec2<f32>,
    @location(1) scaledCoord: vec2<f32>,
}

@fragment
fn fs_main(input: FragIn) -> @location(0) vec4<f32> {
    let texCoord = input.texCoord;
    let scaledCoord = input.scaledCoord;
    let ScaledTexel = textureSample(InSampler, InSamplerSampler, scaledCoord);
    let BlurTexel = textureSample(BlurSampler, BlurSamplerSampler, texCoord);
    var OutTexel = ScaledTexel;
    if (scaledCoord.x < spiderConfig.Scissor.x) { OutTexel = BlurTexel; }
    if (scaledCoord.y < spiderConfig.Scissor.y) { OutTexel = BlurTexel; }
    if (scaledCoord.x > spiderConfig.Scissor.z) { OutTexel = BlurTexel; }
    if (scaledCoord.y > spiderConfig.Scissor.w) { OutTexel = BlurTexel; }
    if (scaledCoord.x < spiderConfig.Vignette.x) { OutTexel = mix(BlurTexel, OutTexel, (spiderConfig.Scissor.x - scaledCoord.x) / (spiderConfig.Scissor.x - spiderConfig.Vignette.x)); }
    if (scaledCoord.y < spiderConfig.Vignette.y) { OutTexel = mix(BlurTexel, OutTexel, (spiderConfig.Scissor.y - scaledCoord.y) / (spiderConfig.Scissor.y - spiderConfig.Vignette.y)); }
    if (scaledCoord.x > spiderConfig.Vignette.z) { OutTexel = mix(BlurTexel, OutTexel, (spiderConfig.Scissor.z - scaledCoord.x) / (spiderConfig.Scissor.z - spiderConfig.Vignette.z)); }
    if (scaledCoord.y > spiderConfig.Vignette.w) { OutTexel = mix(BlurTexel, OutTexel, (spiderConfig.Scissor.w - scaledCoord.y) / (spiderConfig.Scissor.w - spiderConfig.Vignette.w)); }
    return vec4<f32>(OutTexel.rgb, 1.0);
}
