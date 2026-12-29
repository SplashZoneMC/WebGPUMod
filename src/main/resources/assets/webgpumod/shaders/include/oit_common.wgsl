// Ported from include/oit_common.glsl (GLSL 330, separate shader objects) to WGSL.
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
// deviceToLinearDepth assumes zero-to-one depth (WebGPU NDC); the GLSL #ifndef branch is dropped.

struct Projection {
    ProjMat: mat4x4<f32>,
}
@group(0) @binding(1) var<uniform> proj: Projection;

const OIT_FULLY_OPAQUE_ALPHA: f32 = 0.99;
const OIT_FULLY_OPAQUE_TOTAL_TRANSMITTANCE: f32 = 0.02;

fn deviceToLinearDepth(deviceDepthIn: f32) -> f32 {
    let deviceDepth = deviceDepthIn;
    return proj.ProjMat[3][2] / (deviceDepth + proj.ProjMat[2][2]);
}

fn toAbsorbance(transmittance: f32) -> f32 {
    return clamp(-log(max(transmittance, 0.0001)), 0.0, 4.0);
}

fn toTransmittance(absorbance: f32) -> f32 {
    return clamp(exp(-absorbance), 0.0001, 1.0);
}
