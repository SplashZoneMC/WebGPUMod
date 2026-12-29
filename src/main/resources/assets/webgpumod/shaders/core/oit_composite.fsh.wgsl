// Ported from core/oit_composite.fsh (GLSL 330, separate shader objects) to WGSL.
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
// OIT stage shader: compiled (in GLSL) with OIT defined. WebGPU has no subpass inputs,

@group(0) @binding(16) var DepthBoundsSampler: texture_2d<f32>;
@group(0) @binding(17) var AccumulateSampler: texture_2d<f32>;
@group(0) @binding(18) var Bins0: texture_2d<f32>;
@group(0) @binding(19) var Bins1: texture_2d<f32>;
@group(0) @binding(20) var Bins2: texture_2d<f32>;
@group(0) @binding(21) var Bins3: texture_2d<f32>;

// HOST-DEFINED in the GLSL build (values are not present in the shader sources).
const OIT_NUMBER_OF_DEPTH_BINS: i32 = 16;
const OIT_TRANSMITTANCE_TARGET_COUNT: i32 = 4;
const OIT_FULLY_OPAQUE_TOTAL_TRANSMITTANCE: f32 = 0.02;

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

fn sampleTransmittance(depth: f32, currentTransmittance: f32, fragCoord: vec2<i32>) -> f32 {
    var binsSamples: array<vec4<f32>, 4>;
    binsSamples[0] = textureLoad(Bins0, fragCoord, 0);
    binsSamples[1] = textureLoad(Bins1, fragCoord, 0);
    binsSamples[2] = textureLoad(Bins2, fragCoord, 0);
    binsSamples[3] = textureLoad(Bins3, fragCoord, 0);
    return toTransmittance(sampleAbsorbance(binsSamples, depth, toAbsorbance(currentTransmittance)));
}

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
    let fragXY = vec2<i32>(input.fragCoord.xy);
    let accumulatedColor = textureLoad(AccumulateSampler, fragXY, 0);
    let sampledTransmittance = sampleTransmittance(100000.0, 1.0, fragXY);
    let coverage = 1.0 - select(sampledTransmittance, 0.0, sampledTransmittance < OIT_FULLY_OPAQUE_TOTAL_TRANSMITTANCE);
    if (coverage < 0.00001 && dot(accumulatedColor.rgb, vec3<f32>(1.0)) < 0.00001) {
        discard;
    }
    let normalization = select(1.0, coverage / accumulatedColor.a, accumulatedColor.a > 0.00001);
    var out: FragOut;
    out.color = vec4<f32>(accumulatedColor.rgb * normalization, coverage);
    out.fragDepth = textureLoad(DepthBoundsSampler, fragXY, 0).b;
    return out;
}
