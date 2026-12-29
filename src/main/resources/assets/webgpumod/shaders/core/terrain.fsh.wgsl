// Ported from core/terrain.fsh (GLSL 330, separate shader objects) to WGSL.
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
// calculateFinalColor inlined; ENVIRONMENTAL_BACKGROUND_BLEND_START = 0.9 inlined as literal.


struct Fog {
    FogColor: vec4<f32>,
    FogEnvironmentalStart: f32,
    FogEnvironmentalEnd: f32,
    FogRenderDistanceStart: f32,
    FogRenderDistanceEnd: f32,
    FogSkyEnd: f32,
    FogCloudsEnd: f32,
}
@group(0) @binding(2) var<uniform> fogU: Fog;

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

struct TerrainUniform {
    ModelViewMat: mat4x4<f32>,
    TextureSize: vec2<i32>,
}
@group(0) @binding(5) var<uniform> terrainU: TerrainUniform;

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

fn linear_fog_value(vertexDistance: f32, fogStart: f32, fogEnd: f32) -> f32 {
    if (vertexDistance <= fogStart) {
        return 0.0;
    } else if (vertexDistance >= fogEnd) {
        return 1.0;
    }
    return (vertexDistance - fogStart) / (fogEnd - fogStart);
}

fn total_fog_value(sphericalVertexDistance: f32, cylindricalVertexDistance: f32, environmentalStart: f32, environmentalEnd: f32, renderDistanceStart: f32, renderDistanceEnd: f32) -> f32 {
    return max(linear_fog_value(sphericalVertexDistance, environmentalStart, environmentalEnd), linear_fog_value(cylindricalVertexDistance, renderDistanceStart, renderDistanceEnd));
}

fn apply_fog(inColor: vec4<f32>, sphericalVertexDistance: f32, cylindricalVertexDistance: f32, environmentalStart: f32, environmentalEnd: f32, renderDistanceStart: f32, renderDistanceEnd: f32, fogColor: vec4<f32>) -> vec4<f32> {
    let fogValue = total_fog_value(sphericalVertexDistance, cylindricalVertexDistance, environmentalStart, environmentalEnd, renderDistanceStart, renderDistanceEnd);
    return vec4<f32>(mix(inColor.rgb, fogColor.rgb, fogValue * fogColor.a), inColor.a);
}

fn fog_spherical_distance(pos: vec3<f32>) -> f32 {
    return length(pos);
}

fn fog_cylindrical_distance(pos: vec3<f32>) -> f32 {
    let distXZ = length(pos.xz);
    let distY = abs(pos.y);
    return max(distXZ, distY);
}

@group(0) @binding(16) var Sampler0: texture_2d<f32>;
@group(0) @binding(17) var Sampler0Sampler: sampler;

struct FragIn {
    @location(0) sphericalVertexDistance: f32,
    @location(1) cylindricalVertexDistance: f32,
    @location(2) vertexColor: vec4<f32>,
    @location(3) texCoord0: vec2<f32>,
    @location(4) chunkVisibility: f32,
}

@fragment
fn fs_main(input: FragIn) -> @location(0) vec4<f32> {
    let sphericalVertexDistance = input.sphericalVertexDistance;
    let cylindricalVertexDistance = input.cylindricalVertexDistance;
    let vertexColor = input.vertexColor;
    let texCoord0 = input.texCoord0;
    let chunkVisibility = input.chunkVisibility;
    let pixelSize = 1.0 / vec2<f32>(terrainU.TextureSize);
    var color = select(
        sampleRGSS(Sampler0, Sampler0Sampler, texCoord0, pixelSize),
        sampleNearest3(Sampler0, Sampler0Sampler, texCoord0, pixelSize),
        globalsU.UseRgss != 1);
    color *= vertexColor;
    let environmentalValue = linear_fog_value(sphericalVertexDistance, fogU.FogEnvironmentalStart, fogU.FogEnvironmentalEnd);
    let renderDistanceValue = linear_fog_value(cylindricalVertexDistance, fogU.FogRenderDistanceStart, fogU.FogRenderDistanceEnd);
    let environmentalBackgroundValue = smoothstep(0.9, 1.0, environmentalValue);
    let fogValue = max(environmentalValue, renderDistanceValue);
    let backgroundFogValue = max(environmentalBackgroundValue, renderDistanceValue);
    if (backgroundFogValue > 0.0 || chunkVisibility < 1.0) {
        let backgroundColor = fogU.FogColor.rgb;
        let targetColor = backgroundColor;
        let foggedColor = mix(color.rgb, targetColor, fogValue);
        let foggedFadedColor = mix(backgroundColor, foggedColor, chunkVisibility);
        color = vec4<f32>(foggedFadedColor, color.a);
    } else {
        color = vec4<f32>(mix(color.rgb, fogU.FogColor.rgb, fogValue), color.a);
    }
    return color;
}
