// Ported from core/entity.vsh (GLSL 330, separate shader objects) to WGSL.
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


struct Lighting {
    Light0_Direction: vec3<f32>,
    Light1_Direction: vec3<f32>,
}
@group(0) @binding(4) var<uniform> lightingU: Lighting;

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

struct Projection {
    ProjMat: mat4x4<f32>,
}
@group(0) @binding(1) var<uniform> proj: Projection;

const MINECRAFT_LIGHT_POWER: f32 = 0.6;
const MINECRAFT_AMBIENT_LIGHT: f32 = 0.4;

fn minecraft_compute_light(lightDir0: vec3<f32>, lightDir1: vec3<f32>, normal: vec3<f32>) -> vec2<f32> {
    return vec2<f32>(dot(lightDir0, normal), dot(lightDir1, normal));
}

fn minecraft_mix_light_separate(light: vec2<f32>, color: vec4<f32>) -> vec4<f32> {
    let lightValue = max(vec2<f32>(0.0), light);
    let lightAccum = min(1.0, (lightValue.x + lightValue.y) * MINECRAFT_LIGHT_POWER + MINECRAFT_AMBIENT_LIGHT);
    return vec4<f32>(color.rgb * lightAccum, color.a);
}

fn minecraft_mix_light(lightDir0: vec3<f32>, lightDir1: vec3<f32>, normal: vec3<f32>, color: vec4<f32>) -> vec4<f32> {
    let light = minecraft_compute_light(lightDir0, lightDir1, normal);
    return minecraft_mix_light_separate(light, color);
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

@group(0) @binding(18) var Sampler1: texture_2d<f32>;
@group(0) @binding(19) var Sampler1Sampler: sampler;
@group(0) @binding(20) var Sampler2: texture_2d<f32>;
@group(0) @binding(21) var Sampler2Sampler: sampler;
// GLSL had two overloads; WGSL has no overloading, hence the _f32/_i32 suffixes.
fn sample_lightmap_f32(lightMap: texture_2d<f32>, lightMapSampler: sampler, uv: vec2<f32>) -> vec4<f32> {
    return textureSampleLevel(lightMap, lightMapSampler, clamp(uv + vec2<f32>(0.5 / 16.0), vec2<f32>(0.5 / 16.0), vec2<f32>(15.5 / 16.0)), 0.0);
}

fn sample_lightmap_i32(lightMap: texture_2d<f32>, lightMapSampler: sampler, uv: vec2<i32>) -> vec4<f32> {
    return sample_lightmap_f32(lightMap, lightMapSampler, vec2<f32>(uv) / 255.0);
}

struct VertexOut {
    @builtin(position) position: vec4<f32>,
    @location(0) sphericalVertexDistance: f32,
    @location(1) cylindricalVertexDistance: f32,
    @location(2) vertexColor: vec4<f32>,
    @location(4) lightMapColor: vec4<f32>,
    @location(5) overlayColor: vec4<f32>,
    @location(6) texCoord0: vec2<f32>,
}

@vertex
fn vs_main(@location(0) Position: vec3<f32>, @location(1) Color: vec4<f32>, @location(2) UV0: vec2<f32>, @location(3) UV1: vec2<i32>, @location(4) UV2: vec2<i32>, @location(5) Normal: vec3<f32>, @builtin(vertex_index) _vertexIndex: u32) -> VertexOut {
    var out: VertexOut;
    out.position = proj.ProjMat * dt.ModelViewMat * vec4<f32>(Position, 1.0);
    out.sphericalVertexDistance = fog_spherical_distance(Position);
    out.cylindricalVertexDistance = fog_cylindrical_distance(Position);
    out.vertexColor = minecraft_mix_light(lightingU.Light0_Direction, lightingU.Light1_Direction, Normal, Color);
    out.lightMapColor = sample_lightmap_i32(Sampler2, Sampler2Sampler, UV2);
    out.overlayColor = textureLoad(Sampler1, UV1, 0);
    out.texCoord0 = UV0;
    return out;
}
