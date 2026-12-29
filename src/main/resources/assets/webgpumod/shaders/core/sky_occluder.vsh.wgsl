// Ported from core/sky_occluder.vsh (GLSL 330, separate shader objects) to WGSL.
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

const NEAR_PLANE_DEPTH: f32 = 1.0;
const FAR_PLANE_DEPTH: f32 = 0.0;

fn fullscreen_triangle_position(vertexIndex: u32) -> vec2<f32> {
    return vec2<f32>(f32((vertexIndex << 1u) & 2u), f32(vertexIndex & 2u)) * 2.0 - 1.0;
}

fn unproject(inverseProjection: mat4x4<f32>, position: vec4<f32>) -> vec3<f32> {
    let unprojected = inverseProjection * position;
    return unprojected.xyz / unprojected.w;
}

// WGSL has no matrix inverse builtin; Gauss-Jordan with partial pivoting.
fn inverse4x4(m: mat4x4<f32>) -> mat4x4<f32> {
    var aug: array<array<f32, 8>, 4>;
    for (var r: i32 = 0; r < 4; r++) {
        aug[r][0] = m[0][r];
        aug[r][1] = m[1][r];
        aug[r][2] = m[2][r];
        aug[r][3] = m[3][r];
        aug[r][4 + r] = 1.0;
    }
    for (var col: i32 = 0; col < 4; col++) {
        var pivotRow = col;
        var pivotAbs = abs(aug[u32(col)][u32(col)]);
        for (var r: i32 = col + 1; r < 4; r++) {
            let v = abs(aug[u32(r)][u32(col)]);
            if (v > pivotAbs) {
                pivotAbs = v;
                pivotRow = r;
            }
        }
        if (pivotRow != col) {
            let tmp = aug[u32(col)];
            aug[u32(col)] = aug[u32(pivotRow)];
            aug[u32(pivotRow)] = tmp;
        }
        let pivot = aug[u32(col)][u32(col)];
        for (var c: i32 = 0; c < 8; c++) {
            aug[u32(col)][u32(c)] /= pivot;
        }
        for (var r: i32 = 0; r < 4; r++) {
            if (r != col) {
                let factor = aug[u32(r)][u32(col)];
                if (factor != 0.0) {
                    for (var c: i32 = 0; c < 8; c++) {
                        aug[u32(r)][u32(c)] -= factor * aug[u32(col)][u32(c)];
                    }
                }
            }
        }
    }
    return mat4x4<f32>(
        vec4<f32>(aug[0][4], aug[1][4], aug[2][4], aug[3][4]),
        vec4<f32>(aug[0][5], aug[1][5], aug[2][5], aug[3][5]),
        vec4<f32>(aug[0][6], aug[1][6], aug[2][6], aug[3][6]),
        vec4<f32>(aug[0][7], aug[1][7], aug[2][7], aug[3][7])
    );
}

struct VertexOut {
    @builtin(position) position: vec4<f32>,
    @location(0) viewDirection: vec3<f32>,
}

@vertex
fn vs_main(@builtin(vertex_index) vertexIndex: u32) -> VertexOut {
    var out: VertexOut;
    let position2 = fullscreen_triangle_position(vertexIndex);
    out.position = vec4<f32>(position2, NEAR_PLANE_DEPTH, 1.0);
    let inverseProjection = inverse4x4(proj.ProjMat);
    out.viewDirection = unproject(inverseProjection, vec4<f32>(position2, FAR_PLANE_DEPTH, 1.0)) - unproject(inverseProjection, vec4<f32>(position2, NEAR_PLANE_DEPTH, 1.0));
    return out;
}
