// Ported from post/rotscale.vsh (GLSL 330, separate shader objects) to WGSL.
// Entry point: vs_main.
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

struct RotScaleConfig {
    InScale: vec2<f32>,
    InOffset: vec2<f32>,
    InRotation: f32,
}
@group(0) @binding(8) var<uniform> rotScaleConfig: RotScaleConfig;

struct VertexOut {
    @builtin(position) position: vec4<f32>,
    @location(0) texCoord: vec2<f32>,
    @location(1) scaledCoord: vec2<f32>,
}

@vertex
fn vs_main(@builtin(vertex_index) vertexIndex: u32) -> VertexOut {
    var out: VertexOut;
    let uv = vec2<f32>(f32((vertexIndex << 1u) & 2u), f32(vertexIndex & 2u));
    let pos = vec4<f32>(uv * vec2<f32>(2.0, 2.0) + vec2<f32>(-1.0, -1.0), 0.0, 1.0);
    out.position = pos;
    out.texCoord = uv;
    let Deg2Rad = 0.0174532925;
    let InRadians = rotScaleConfig.InRotation * Deg2Rad;
    let Cosine = cos(InRadians);
    let Sine = sin(InRadians);
    let RotU = out.texCoord.x * Cosine - out.texCoord.y * Sine;
    let RotV = out.texCoord.y * Cosine + out.texCoord.x * Sine;
    out.scaledCoord = vec2<f32>(RotU, RotV) * rotScaleConfig.InScale + rotScaleConfig.InOffset;
    return out;
}
