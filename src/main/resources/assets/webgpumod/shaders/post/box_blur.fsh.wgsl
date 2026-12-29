// Ported from post/box_blur.fsh (GLSL 330, separate shader objects) to WGSL.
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
// Loop bound is a runtime value (Radius/MenuBlurRadius), as in the GLSL original.


struct SamplerInfo {
    OutSize: vec2<f32>,
    InSize: vec2<f32>,
}
@group(0) @binding(7) var<uniform> samplerInfo: SamplerInfo;

struct Globals {
    CameraBlockPos: vec3<i32>,
    GlintAlpha: f32,
    CameraOffset: vec3<f32>,
    GameTime: f32,
    ScreenSize: vec2<f32>,
    MenuBlurRadius: i32,
    UseRgss: i32,
}
@group(0) @binding(3) var<uniform> globalsU: Globals;

struct BlurConfig {
    BlurDir: vec2<f32>,
    Radius: f32,
}
@group(0) @binding(8) var<uniform> blurConfig: BlurConfig;
@group(0) @binding(16) var InSampler: texture_2d<f32>;
@group(0) @binding(17) var InSamplerSampler: sampler;

struct FragIn {
    @location(0) texCoord: vec2<f32>,
}

@fragment
fn fs_main(input: FragIn) -> @location(0) vec4<f32> {
    let texCoord = input.texCoord;
    let oneTexel = 1.0 / samplerInfo.InSize;
    let sampleStep = oneTexel * blurConfig.BlurDir;
    var blurred = vec4<f32>(0.0);
    let actualRadius = select(f32(globalsU.MenuBlurRadius), round(blurConfig.Radius), blurConfig.Radius >= 0.5);
    for (var a: f32 = -actualRadius + 0.5; a <= actualRadius; a += 2.0) {
        blurred += textureSample(InSampler, InSamplerSampler, texCoord + sampleStep * a);
    }
    blurred += textureSample(InSampler, InSamplerSampler, texCoord + sampleStep * actualRadius) / 2.0;
    return blurred / (actualRadius + 0.5);
}
