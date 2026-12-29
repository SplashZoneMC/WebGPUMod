// MULTIDRAW_TERRAIN variant of core/terrain.vsh.wgsl.
// Reads ChunkPosition, ChunkVisibility, and BufferStartOffsets from instanced vertex buffer slot 0
// (DefaultVertexFormat.CHUNK_DATA_INSTANCED) instead of a per-chunk ChunkSection uniform buffer.
// Entry point: vs_main.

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

struct Projection {
    ProjMat: mat4x4<f32>,
}
@group(0) @binding(1) var<uniform> proj: Projection;

struct TerrainUniform {
    ModelViewMat: mat4x4<f32>,
    TextureSize: vec2<i32>,
}
@group(0) @binding(5) var<uniform> terrainU: TerrainUniform;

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

const PER_FACE_INCREMENT: i32 = 2;
const PER_BAKED_FACE_INCREMENT: i32 = 8;
const PER_BAKED_FACE_VERTEX_INCREMENT: i32 = 2;

@group(0) @binding(24) var<storage, read> TerrainVertexBuffer: array<vec4<u32>>;

struct VertexData {
    position: vec3<f32>,
    color: vec4<f32>,
    UV0: vec2<f32>,
    UV2: vec2<f32>,
}

fn unpackPosition(packed: i32) -> vec3<f32> {
    return vec3<f32>(f32((packed & 0xFF) - 7), f32(((packed >> 8) & 0xFF) - 7), f32(((packed >> 16) & 0xFF) - 7)) / 15.0;
}

fn unpackUnorm(packed: u32) -> vec4<f32> {
    return vec4<f32>(f32(packed & 0xFFu), f32((packed >> 8u) & 0xFFu), f32((packed >> 16u) & 0xFFu), f32((packed >> 24u) & 0xFFu)) / 255.0;
}

fn decodeVertex(vertexBufferOffsets: vec2<i32>, vertexID: i32) -> VertexData {
    let faceID = vertexID >> 2;
    let cornerID = vertexID & 3;
    let startOffset = vertexBufferOffsets.x + faceID * PER_FACE_INCREMENT;
    let packedData1 = TerrainVertexBuffer[u32(startOffset)];
    let packedData2 = TerrainVertexBuffer[u32(startOffset + 1)];
    let posPacked = i32(packedData1.x);
    let colorPacked = packedData1.y;
    let bakedQuadIndex = i32(packedData2.y);
    let brightnessPacked = packedData1.z;
    let brightnessShiftVal = 8u * u32(cornerID);
    let brightnessUint = (brightnessPacked >> brightnessShiftVal) & 0xFFu;
    let brightness = f32(brightnessUint) / 255.0;
    let lightCoord01 = packedData1.w;
    let lightCoord23 = packedData2.x;
    let lightCoordUint = select(lightCoord01, lightCoord23, (cornerID >> 1) == 1);
    let shiftVal = 16u * (u32(cornerID) & 1u);
    let lightCoordShifted = (lightCoordUint >> shiftVal) & 0xFFFFu;
    let UV2 = unpackUnorm(lightCoordShifted).xy;
    let bakedQuadBufferIndex = vertexBufferOffsets.y + (bakedQuadIndex * PER_BAKED_FACE_INCREMENT) + cornerID * PER_BAKED_FACE_VERTEX_INCREMENT;
    let bakedPackedData1 = bitcast<vec4<f32>>(TerrainVertexBuffer[u32(bakedQuadBufferIndex)]);
    let uv0V = bitcast<f32>(TerrainVertexBuffer[u32(bakedQuadBufferIndex + 1)].x);
    let position = unpackPosition(posPacked) + vec3<f32>(bakedPackedData1.x, bakedPackedData1.y, bakedPackedData1.z);
    let unpackedColor = unpackUnorm(colorPacked);
    let color = vec4<f32>(unpackedColor.yzw * brightness, 1.0);
    let UV0 = vec2<f32>(bakedPackedData1.w, uv0V);
    return VertexData(position, color, UV0, UV2);
}

@group(0) @binding(20) var Sampler2: texture_2d<f32>;
@group(0) @binding(21) var Sampler2Sampler: sampler;

fn sample_lightmap_f32(lightMap: texture_2d<f32>, lightMapSampler: sampler, uv: vec2<f32>) -> vec4<f32> {
    return textureSampleLevel(lightMap, lightMapSampler, clamp(uv + vec2<f32>(0.5 / 16.0), vec2<f32>(0.5 / 16.0), vec2<f32>(15.5 / 16.0)), 0.0);
}

struct VertexIn {
    @builtin(vertex_index) vertexIndex: u32,
    @location(0) chunkPosition: vec3<i32>,
    @location(1) chunkVisibility: f32,
    @location(2) bufferStartOffsets: vec2<i32>,
}

struct VertexOut {
    @builtin(position) position: vec4<f32>,
    @location(0) sphericalVertexDistance: f32,
    @location(1) cylindricalVertexDistance: f32,
    @location(2) vertexColor: vec4<f32>,
    @location(3) texCoord0: vec2<f32>,
    @location(4) chunkVisibility: f32,
}

@vertex
fn vs_main(in: VertexIn) -> VertexOut {
    var out: VertexOut;
    let vertexData = decodeVertex(in.bufferStartOffsets, i32(in.vertexIndex));
    let pos = vertexData.position + (vec3<f32>(in.chunkPosition) - vec3<f32>(globalsU.CameraBlockPos)) + globalsU.CameraOffset;
    out.position = proj.ProjMat * terrainU.ModelViewMat * vec4<f32>(pos, 1.0);
    out.sphericalVertexDistance = fog_spherical_distance(pos);
    out.cylindricalVertexDistance = fog_cylindrical_distance(pos);
    out.vertexColor = vertexData.color * sample_lightmap_f32(Sampler2, Sampler2Sampler, vertexData.UV2);
    out.texCoord0 = vertexData.UV0;
    let chunkFullyVisibleRange = 16.0;
    let dist = length(pos);
    out.chunkVisibility = mix(1.0, in.chunkVisibility, clamp((dist - chunkFullyVisibleRange) / chunkFullyVisibleRange, 0.0, 1.0));
    return out;
}
