// Ported from include/texture_sampling.glsl (GLSL 330, separate shader objects) to WGSL.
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
// GLSL overloads became sampleNearest (6 args) / sampleNearest3 (derivatives computed here, fragment-only).

fn sampleNearest(source: texture_2d<f32>, sourceSampler: sampler, uvIn: vec2<f32>, pixelSize: vec2<f32>, du: vec2<f32>, dv: vec2<f32>, texelScreenSize: vec2<f32>) -> vec4<f32> {
    var uv = uvIn;
    let uvTexelCoords = uv / pixelSize;
    let texelCenter = round(uvTexelCoords) - 0.5;
    var texelOffset = uvTexelCoords - texelCenter;
    texelOffset = (texelOffset - 0.5) * pixelSize / texelScreenSize + 0.5;
    texelOffset = clamp(texelOffset, vec2<f32>(0.0), vec2<f32>(1.0));
    uv = (texelCenter + texelOffset) * pixelSize;
    return textureSampleGrad(source, sourceSampler, uv, du, dv);
}

fn sampleNearest3(source: texture_2d<f32>, sourceSampler: sampler, uv: vec2<f32>, pixelSize: vec2<f32>) -> vec4<f32> {
    let du = dpdx(uv);
    let dv = dpdy(uv);
    let texelScreenSize = sqrt(du * du + dv * dv);
    return sampleNearest(source, sourceSampler, uv, pixelSize, du, dv, texelScreenSize);
}

fn sampleRGSS(source: texture_2d<f32>, sourceSampler: sampler, uv: vec2<f32>, pixelSize: vec2<f32>) -> vec4<f32> {
    let du = dpdx(uv);
    let dv = dpdy(uv);
    let texelScreenSize = sqrt(du * du + dv * dv);
    let maxTexelSize = max(texelScreenSize.x, texelScreenSize.y);
    let minPixelSize = min(pixelSize.x, pixelSize.y);
    let transitionStart = minPixelSize * 1.0;
    let transitionEnd = minPixelSize * 2.0;
    let blendFactor = smoothstep(transitionStart, transitionEnd, maxTexelSize);
    let duLength = length(du);
    let dvLength = length(dv);
    let minDerivative = min(duLength, dvLength);
    let maxDerivative = max(duLength, dvLength);
    let effectiveDerivative = sqrt(minDerivative * maxDerivative);
    let mipLevelExact = max(0.0, log2(effectiveDerivative / minPixelSize));
    let mipLevelLow = floor(mipLevelExact);
    let mipLevelHigh = mipLevelLow + 1.0;
    let mipBlend = fract(mipLevelExact);
    let offsets = array<vec2<f32>, 4>(
        vec2<f32>(0.125, 0.375),
        vec2<f32>(-0.125, -0.375),
        vec2<f32>(0.375, -0.125),
        vec2<f32>(-0.375, 0.125)
    );
    var rgssColorLow = vec4<f32>(0.0);
    var rgssColorHigh = vec4<f32>(0.0);
    for (var i: i32 = 0; i < 4; i++) {
        let sampleUV = uv + offsets[i] * pixelSize;
        rgssColorLow += textureSampleLevel(source, sourceSampler, sampleUV, mipLevelLow);
        rgssColorHigh += textureSampleLevel(source, sourceSampler, sampleUV, mipLevelHigh);
    }
    rgssColorLow *= 0.25;
    rgssColorHigh *= 0.25;
    let rgssColor = mix(rgssColorLow, rgssColorHigh, mipBlend);
    let nearestColor = sampleNearest(source, sourceSampler, uv, pixelSize, du, dv, texelScreenSize);
    return mix(nearestColor, rgssColor, blendFactor);
}
