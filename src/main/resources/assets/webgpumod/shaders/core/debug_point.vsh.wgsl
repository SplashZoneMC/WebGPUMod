// Ported from core/debug_point.vsh (GLSL 330, separate shader objects) to WGSL.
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
// NOTE(latency): gl_PointSize dropped, WebGPU has no point size.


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

struct DynamicTransforms {
    ModelViewMat: mat4x4<f32>,
    TextureMat: mat4x4<f32>,
    ColorModulator: vec4<f32>,
    ModelOffset: vec3<f32>,
}
@group(0) @binding(0) var<uniform> dt: DynamicTransforms;

struct Projection {
    ProjMat: mat4x4<f32>,
}
@group(0) @binding(1) var<uniform> proj: Projection;

struct VertexOut {
    @builtin(position) position: vec4<f32>,
    @location(0) vertexColor: vec4<f32>,
}

@vertex
fn vs_main(@location(0) Position: vec3<f32>, @location(1) Color: vec4<f32>, @location(2) LineWidth: f32, @builtin(vertex_index) _vertexIndex: u32) -> VertexOut {
    var out: VertexOut;
    out.position = proj.ProjMat * dt.ModelViewMat * vec4<f32>(Position, 1.0);
    out.vertexColor = Color;
    // GLSL gl_PointSize = LineWidth has no WebGPU equivalent (points are not
    // rasterized with a size in core WebGPU); dropped.
    return out;
}
