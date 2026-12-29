// Ported from core/rendertype_outline.fsh (GLSL 330, separate shader objects) to WGSL.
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


struct DynamicTransforms {
    ModelViewMat: mat4x4<f32>,
    TextureMat: mat4x4<f32>,
    ColorModulator: vec4<f32>,
    ModelOffset: vec3<f32>,
}
@group(0) @binding(0) var<uniform> dt: DynamicTransforms;

@group(0) @binding(16) var Sampler0: texture_2d<f32>;
@group(0) @binding(17) var Sampler0Sampler: sampler;

struct FragIn {
    @location(0) vertexColor: vec4<f32>,
    @location(1) texCoord0: vec2<f32>,
}

@fragment
fn fs_main(input: FragIn) -> @location(0) vec4<f32> {
    let vertexColor = input.vertexColor;
    let texCoord0 = input.texCoord0;
    let color = textureSample(Sampler0, Sampler0Sampler, texCoord0);
    if (color.a == 0.0) {
        discard;
    }
    return vec4<f32>(dt.ColorModulator.rgb * vertexColor.rgb, dt.ColorModulator.a);
}
