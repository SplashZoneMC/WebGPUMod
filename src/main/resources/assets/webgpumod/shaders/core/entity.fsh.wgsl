// Ported from core/entity.fsh (GLSL 330, separate shader objects) to WGSL.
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
// calculateFinalColor inlined; default variant (no GLINT/PER_FACE_LIGHTING/EMISSIVE/NO_OVERLAY/DISSOLVE).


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

struct DynamicTransforms {
    ModelViewMat: mat4x4<f32>,
    TextureMat: mat4x4<f32>,
    ColorModulator: vec4<f32>,
    ModelOffset: vec3<f32>,
}
@group(0) @binding(0) var<uniform> dt: DynamicTransforms;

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
    @location(4) lightMapColor: vec4<f32>,
    @location(5) overlayColor: vec4<f32>,
    @location(6) texCoord0: vec2<f32>,
}

@fragment
fn fs_main(input: FragIn) -> @location(0) vec4<f32> {
    let sphericalVertexDistance = input.sphericalVertexDistance;
    let cylindricalVertexDistance = input.cylindricalVertexDistance;
    let vertexColor = input.vertexColor;
    let lightMapColor = input.lightMapColor;
    let overlayColor = input.overlayColor;
    let texCoord0 = input.texCoord0;
    var color = textureSample(Sampler0, Sampler0Sampler, texCoord0);
    color = vec4<f32>(mix(overlayColor.rgb, color.rgb, overlayColor.a), color.a);
    color *= lightMapColor;
    color *= vertexColor * dt.ColorModulator;
    color = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, fogU.FogEnvironmentalStart, fogU.FogEnvironmentalEnd, fogU.FogRenderDistanceStart, fogU.FogRenderDistanceEnd, fogU.FogColor);
    return color;
}
