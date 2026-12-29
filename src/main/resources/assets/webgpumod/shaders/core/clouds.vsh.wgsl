// Ported from core/clouds.vsh (GLSL 330, separate shader objects) to WGSL.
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
// GLSL texelFetch(CloudFaces, i).r == storage-array element i (R32I texel).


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

struct CloudInfo {
    CloudColor: vec4<f32>,
    CloudOffset: vec3<f32>,
    CellSize: vec3<f32>,
}
@group(0) @binding(7) var<uniform> cloudInfo: CloudInfo;
@group(0) @binding(24) var<storage, read> CloudFaces: array<u32>;

const FLAG_MASK_DIR: i32 = 7;
const FLAG_INSIDE_FACE: i32 = 1 << 4;
const FLAG_USE_TOP_COLOR: i32 = 1 << 5;
const FLAG_EXTRA_Z: i32 = 1 << 6;
const FLAG_EXTRA_X: i32 = 1 << 7;
const packedX: i32 = 0xF03CC3;
const packedY: i32 = 0x6666F0;
const packedZ: i32 = 0xC3F066;

fn read_u8(byteIdx: u32) -> u32 {
    let word = CloudFaces[byteIdx >> 2u];
    let shift = (byteIdx & 3u) * 8u;
    return (word >> shift) & 0xFFu;
}

fn read_i8(byteIdx: u32) -> i32 {
    let v = read_u8(byteIdx);
    return select(i32(v), i32(v) - 256, v >= 128u);
}

fn vertex(index: i32) -> vec3<f32> {
    var pos = vec3<f32>(0.0);
    pos.x = f32((packedX >> u32(index)) & 1);
    pos.y = f32((packedY >> u32(index)) & 1);
    pos.z = f32((packedZ >> u32(index)) & 1);
    return pos;
}

const faceColors: array<vec4<f32>, 6> = array<vec4<f32>, 6>(
    vec4<f32>(0.7, 0.7, 0.7, 1.0),
    vec4<f32>(1.0, 1.0, 1.0, 1.0),
    vec4<f32>(0.8, 0.8, 0.8, 1.0),
    vec4<f32>(0.8, 0.8, 0.8, 1.0),
    vec4<f32>(0.9, 0.9, 0.9, 1.0),
    vec4<f32>(0.9, 0.9, 0.9, 1.0)
);

struct VertexOut {
    @builtin(position) position: vec4<f32>,
    @location(0) vertexDistance: f32,
    @location(1) vertexColor: vec4<f32>,
}

@vertex
fn vs_main(@builtin(vertex_index) vertexIndex: u32) -> VertexOut {
    var out: VertexOut;
    let quadVertex = i32(vertexIndex % 4u);
    let base = (vertexIndex / 4u) * 3u;
    let cellXf = read_i8(base);
    let cellZf = read_i8(base + 1u);
    let dirAndFlags = i32(read_u8(base + 2u));
    let direction = dirAndFlags & FLAG_MASK_DIR;
    let isInsideFace = (dirAndFlags & FLAG_INSIDE_FACE) == FLAG_INSIDE_FACE;
    let useTopColor = (dirAndFlags & FLAG_USE_TOP_COLOR) == FLAG_USE_TOP_COLOR;
    var cellX = cellXf;
    var cellZ = cellZf;
    cellX = (cellX << 1u) | ((dirAndFlags & FLAG_EXTRA_X) >> 7u);
    cellZ = (cellZ << 1u) | ((dirAndFlags & FLAG_EXTRA_Z) >> 6u);
    let faceVertex = vertex(direction * 4 + select(quadVertex, 3 - quadVertex, isInsideFace));
    let pos = (faceVertex * cloudInfo.CellSize) + (vec3<f32>(f32(cellX), 0.0, f32(cellZ)) * cloudInfo.CellSize) + cloudInfo.CloudOffset;
    out.position = proj.ProjMat * dt.ModelViewMat * vec4<f32>(pos, 1.0);
    out.vertexDistance = fog_spherical_distance(pos);
    out.vertexColor = select(faceColors[direction], faceColors[1], useTopColor) * cloudInfo.CloudColor;
    return out;
}
