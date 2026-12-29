// Ported from include/oit_sample.glsl (GLSL 330, separate shader objects) to WGSL.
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
// WebGPU has no subpass inputs: Bins0..Bins3 are textures read with textureLoad.

// HOST-DEFINED in the GLSL build (values are not present in the shader sources).
const OIT_NUMBER_OF_DEPTH_BINS: i32 = 16;
const OIT_TRANSMITTANCE_TARGET_COUNT: i32 = 4;

fn toAbsorbance(transmittance: f32) -> f32 {
    return clamp(-log(max(transmittance, 0.0001)), 0.0, 4.0);
}

fn toTransmittance(absorbance: f32) -> f32 {
    return clamp(exp(-absorbance), 0.0001, 1.0);
}

fn sampleAbsorbance(binsSamples: array<vec4<f32>, 4>, originalDepth: f32, currentAbsorbance: f32) -> f32 {
    var bins: array<f32, 16>;
    for (var i: i32 = 0; i < OIT_TRANSMITTANCE_TARGET_COUNT; i++) {
        for (var j: i32 = 0; j < 4; j++) {
            bins[i * 4 + j] = binsSamples[i][j];
        }
    }
    let totalAbsorbance = bins[OIT_NUMBER_OF_DEPTH_BINS - 1];
    if (totalAbsorbance == 0.0) {
        return 0.0;
    }
    let depthMeasuredInBins = originalDepth * f32(OIT_NUMBER_OF_DEPTH_BINS - 1);
    let depthWithinBin = fract(depthMeasuredInBins);
    let indexB = clamp(i32(floor(depthMeasuredInBins)), 0, OIT_NUMBER_OF_DEPTH_BINS - 1);
    let shouldSampleA = indexB >= 1;
    let indexA = select(indexB, indexB - 1, shouldSampleA);
    let sampleB = bins[indexB] - currentAbsorbance * (1.0 - depthWithinBin);
    let sampleA = select(0.0, bins[indexA], shouldSampleA);
    let lerpAlpha = select(depthWithinBin, 1.0, depthMeasuredInBins >= f32(OIT_NUMBER_OF_DEPTH_BINS));
    return mix(sampleA, sampleB, lerpAlpha);
}

fn sampleTransmittance(depth: f32, currentTransmittance: f32, bins0: texture_2d<f32>, bins1: texture_2d<f32>, bins2: texture_2d<f32>, bins3: texture_2d<f32>, fragCoord: vec2<i32>) -> f32 {
    var binsSamples: array<vec4<f32>, 4>;
    binsSamples[0] = textureLoad(bins0, fragCoord, 0);
    binsSamples[1] = textureLoad(bins1, fragCoord, 0);
    binsSamples[2] = textureLoad(bins2, fragCoord, 0);
    binsSamples[3] = textureLoad(bins3, fragCoord, 0);
    return toTransmittance(sampleAbsorbance(binsSamples, depth, toAbsorbance(currentTransmittance)));
}
