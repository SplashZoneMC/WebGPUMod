// Ported from core/integrate_depth.fsh (GLSL 330, separate shader objects) to WGSL.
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
// GLSL gl_FragDepth becomes the @builtin(frag_depth) output; this shader writes no color attachment.

@group(0) @binding(16) var InSampler: texture_2d<f32>;
@group(0) @binding(17) var InSamplerSampler: sampler;

struct FragIn {
    @location(0) texCoord: vec2<f32>,
    @builtin(position) fragCoord: vec4<f32>,
}

struct FragOut {
    @builtin(frag_depth) fragDepth: f32,
}

@fragment
fn fs_main(input: FragIn) -> FragOut {
    let texCoord = input.texCoord;
    _ = texCoord;
    _ = InSamplerSampler;
    let depth = textureLoad(InSampler, vec2<i32>(input.fragCoord.xy), 0).r;
    if (depth == 0.0) {
        discard;
    }
    var out: FragOut;
    out.fragDepth = depth;
    return out;
}
