// Ported from post/color_convolve.fsh (GLSL 330, separate shader objects) to WGSL.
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

struct ColorConfig {
    RedMatrix: vec3<f32>,
    GreenMatrix: vec3<f32>,
    BlueMatrix: vec3<f32>,
}
@group(0) @binding(8) var<uniform> colorConfig: ColorConfig;

const Gray: vec3<f32> = vec3<f32>(0.3, 0.59, 0.11);
const SaturationConst: f32 = 1.8;
@group(0) @binding(16) var InSampler: texture_2d<f32>;
@group(0) @binding(17) var InSamplerSampler: sampler;

struct FragIn {
    @location(0) texCoord: vec2<f32>,
}

@fragment
fn fs_main(input: FragIn) -> @location(0) vec4<f32> {
    let texCoord = input.texCoord;
    let oneTexel = 1.0 / samplerInfo.InSize;
    _ = oneTexel;
    let InTexel = textureSample(InSampler, InSamplerSampler, texCoord);
    let RedValue = dot(InTexel.rgb, colorConfig.RedMatrix);
    let GreenValue = dot(InTexel.rgb, colorConfig.GreenMatrix);
    let BlueValue = dot(InTexel.rgb, colorConfig.BlueMatrix);
    var OutColor = vec3<f32>(RedValue, GreenValue, BlueValue);
    let Luma = dot(OutColor, Gray);
    let Chroma = OutColor - Luma;
    OutColor = (Chroma * SaturationConst) + Luma;
    return vec4<f32>(OutColor, 1.0);
}
