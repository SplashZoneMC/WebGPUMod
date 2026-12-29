// Ported from include/oit_depth_bounds.glsl (GLSL 330, separate shader objects) to WGSL.
// Entry point: (shared module, no entry point).
// Default variant only: GLSL preprocessor defines that the host selects per draw
// (OIT_*, GLINT, PER_FACE_LIGHTING, EMISSIVE, NO_OVERLAY, DISSOLVE, ALPHA_CUTOUT,
// IMPROVED_FOG, CHECK_WATER_MASK, MULTIDRAW_TERRAIN, AFFECTED_BY_FOG_AND_LIGHT,
// IS_GRAYSCALE) are NOT set here; WebGPU depth is zero-to-one so
// RENDERPEARL_DEPTH_IS_ZERO_TO_ONE is assumed throughout.
// @group(0) bindings: 0=DynamicTransforms 1=Projection 2=Fog 3=Globals 4=Lighting
//   5=TerrainUniform 6=ChunkSection 7/8=per-shader config uniforms (see below),
//   16+=texture/sampler pairs, 24=storage buffers. Host must pack uniform buffers
//   with WGSL layout rules.
// GLSL wrote to an `out` attachment; WGSL returns the vec4 instead.

struct Projection {
    ProjMat: mat4x4<f32>,
}
@group(0) @binding(1) var<uniform> proj: Projection;

const OIT_FULLY_OPAQUE_ALPHA: f32 = 0.99;

fn deviceToLinearDepth(deviceDepth: f32) -> f32 {
    return proj.ProjMat[3][2] / (deviceDepth + proj.ProjMat[2][2]);
}

fn calculateDepthBounds(fragmentDeviceDepth: f32, alpha: f32) -> vec4<f32> {
    let fragmentLinearDepth = deviceToLinearDepth(fragmentDeviceDepth);
    let opaqueFragmentDeviceDepth = select(0.0, fragmentDeviceDepth, alpha > OIT_FULLY_OPAQUE_ALPHA);
    return vec4<f32>(-fragmentLinearDepth, fragmentLinearDepth, fragmentDeviceDepth, opaqueFragmentDeviceDepth);
}
