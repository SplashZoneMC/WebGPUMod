// Ported from core/animate_sprite.vsh (GLSL 330, separate shader objects) to WGSL.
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


struct SpriteAnimationInfo {
    ProjectionMatrix: mat4x4<f32>,
    SpriteMatrix: mat4x4<f32>,
    UPadding: f32,
    VPadding: f32,
    MipMapLevel: i32,
}
@group(0) @binding(7) var<uniform> spriteAnim: SpriteAnimationInfo;

const positions: array<vec2<f32>, 6> = array<vec2<f32>, 6>(vec2<f32>(0.0, 0.0), vec2<f32>(1.0, 0.0), vec2<f32>(0.0, 1.0), vec2<f32>(0.0, 1.0), vec2<f32>(1.0, 0.0), vec2<f32>(1.0, 1.0));

struct VertexOut {
    @builtin(position) position: vec4<f32>,
    @location(0) fAnimationProgress: f32,
    @location(1) texCoord0: vec2<f32>,
}

@vertex
fn vs_main(@builtin(vertex_index) vertexIndex: u32) -> VertexOut {
    var out: VertexOut;
    let index = i32(vertexIndex & 7u);
    let frameProgress = f32(vertexIndex >> 3u) / 1000.0;
    let padding = vec2<f32>(spriteAnim.UPadding, spriteAnim.VPadding);
    let pos2 = positions[index];
    out.position = spriteAnim.ProjectionMatrix * spriteAnim.SpriteMatrix * vec4<f32>(pos2, 0.0, 1.0);
    let direction = pos2 * 2.0 - 1.0;
    out.texCoord0 = pos2 + (padding * direction);
    out.fAnimationProgress = frameProgress;
    return out;
}
