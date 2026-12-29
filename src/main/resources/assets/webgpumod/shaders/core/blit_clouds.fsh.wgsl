// Ported from core/blit_clouds.fsh (GLSL 330, separate shader objects) to WGSL.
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
// GLSL gl_FragDepth becomes the @builtin(frag_depth) output field.

@group(0) @binding(16) var InSampler: texture_2d<f32>;
@group(0) @binding(17) var InSamplerSampler: sampler;
@group(0) @binding(18) var InDepthSampler: texture_2d<f32>;
@group(0) @binding(19) var InDepthSamplerSampler: sampler;

struct FragIn {
    @location(0) texCoord: vec2<f32>,
    @builtin(position) fragCoord: vec4<f32>,
}

struct FragOut {
    @location(0) color: vec4<f32>,
    @builtin(frag_depth) fragDepth: f32,
}

@fragment
fn fs_main(input: FragIn) -> FragOut {
    let texCoord = input.texCoord;
    _ = texCoord;
    _ = InSamplerSampler;
    _ = InDepthSamplerSampler;
    let pixelCoords = vec2<i32>(input.fragCoord.xy);
    var color = textureLoad(InSampler, pixelCoords, 0);
    if (color.a <= 0.0) {
        discard;
    }
    color = vec4<f32>(color.rgb / color.a, color.a);
    let cloudDepth = textureLoad(InDepthSampler, pixelCoords, 0).r;
    var out: FragOut;
    out.color = color;
    out.fragDepth = cloudDepth;
    return out;
}
