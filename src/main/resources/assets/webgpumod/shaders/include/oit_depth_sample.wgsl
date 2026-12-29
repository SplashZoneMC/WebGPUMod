// Ported from include/oit_depth_sample.glsl (GLSL 330, separate shader objects) to WGSL.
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
// WebGPU has no subpass inputs: DepthBoundsSampler is a texture read with textureLoad.

struct Projection {
    ProjMat: mat4x4<f32>,
}
@group(0) @binding(1) var<uniform> proj: Projection;

// HOST-DEFINED in the GLSL build (values are not present in the shader sources).
const OIT_NUMBER_OF_DEPTH_BINS: i32 = 16;
const OIT_TRANSMITTANCE_TARGET_COUNT: i32 = 4;
const OIT_LOW_PRECISION_DEPTH_BINS: i32 = 2;
const OIT_HIGH_PRECISION_DEPTH_THRESHOLD: f32 = 10.0;

fn deviceToLinearDepth(deviceDepth: f32) -> f32 {
    return proj.ProjMat[3][2] / (deviceDepth + proj.ProjMat[2][2]);
}

fn normalizeDepth(fragmentDeviceDepth: f32, depthBoundsSampler: texture_2d<f32>, fragCoord: vec2<i32>) -> f32 {
    let depthBoundsSample = textureLoad(depthBoundsSampler, fragCoord, 0);
    let closestBoundLinearDepth = -depthBoundsSample.r;
    let furthestBoundLinearDepth = depthBoundsSample.g;
    let fragmentLinearDepth = deviceToLinearDepth(fragmentDeviceDepth);
    let range = max(furthestBoundLinearDepth - closestBoundLinearDepth, 0.0001);
    let depthWithinBounds = clamp(fragmentLinearDepth - closestBoundLinearDepth, 0.0, range);
    let depthFractionWithHighPrecision = f32(OIT_NUMBER_OF_DEPTH_BINS - OIT_LOW_PRECISION_DEPTH_BINS) / f32(OIT_NUMBER_OF_DEPTH_BINS);
    let depthWithHighPrecision = depthFractionWithHighPrecision * range;
    if (depthWithHighPrecision <= OIT_HIGH_PRECISION_DEPTH_THRESHOLD) {
        return depthWithinBounds / range;
    } else if (depthWithinBounds <= OIT_HIGH_PRECISION_DEPTH_THRESHOLD) {
        return (depthWithinBounds / OIT_HIGH_PRECISION_DEPTH_THRESHOLD) * depthFractionWithHighPrecision;
    } else {
        return depthFractionWithHighPrecision + ((depthWithinBounds - OIT_HIGH_PRECISION_DEPTH_THRESHOLD) / (range - OIT_HIGH_PRECISION_DEPTH_THRESHOLD)) * (1.0 - depthFractionWithHighPrecision);
    }
}
