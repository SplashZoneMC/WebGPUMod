// Ported from core/rendertype_lines.vsh (GLSL 330, separate shader objects) to WGSL.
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

const VIEW_SHRINK: f32 = 1.0 - (1.0 / 256.0);
const VIEW_SCALE: mat4x4<f32> = mat4x4<f32>(
    vec4<f32>(VIEW_SHRINK, 0.0, 0.0, 0.0),
    vec4<f32>(0.0, VIEW_SHRINK, 0.0, 0.0),
    vec4<f32>(0.0, 0.0, VIEW_SHRINK, 0.0),
    vec4<f32>(0.0, 0.0, 0.0, 1.0)
);

struct VertexOut {
    @builtin(position) position: vec4<f32>,
    @location(0) sphericalVertexDistance: f32,
    @location(1) cylindricalVertexDistance: f32,
    @location(2) vertexColor: vec4<f32>,
}

@vertex
fn vs_main(@location(0) Position: vec3<f32>, @location(1) Color: vec4<f32>, @location(2) Normal: vec3<f32>, @location(3) LineWidth: f32, @builtin(vertex_index) vertexIndex: u32) -> VertexOut {
    var out: VertexOut;
    let linePosStart = proj.ProjMat * VIEW_SCALE * dt.ModelViewMat * vec4<f32>(Position, 1.0);
    let linePosEnd = proj.ProjMat * VIEW_SCALE * dt.ModelViewMat * vec4<f32>(Position + Normal, 1.0);
    let ndc1 = linePosStart.xyz / linePosStart.w;
    let ndc2 = linePosEnd.xyz / linePosEnd.w;
    let lineScreenDirection = normalize((ndc2.xy - ndc1.xy) * globalsU.ScreenSize);
    var lineOffset = vec2<f32>(-lineScreenDirection.y, lineScreenDirection.x) * LineWidth / globalsU.ScreenSize;
    if (lineOffset.x < 0.0) {
        lineOffset *= -1.0;
    }
    if (vertexIndex % 2u == 0u) {
        out.position = vec4<f32>((ndc1 + vec3<f32>(lineOffset, 0.0)) * linePosStart.w, linePosStart.w);
    } else {
        out.position = vec4<f32>((ndc1 - vec3<f32>(lineOffset, 0.0)) * linePosStart.w, linePosStart.w);
    }
    out.sphericalVertexDistance = fog_spherical_distance(Position);
    out.cylindricalVertexDistance = fog_cylindrical_distance(Position);
    out.vertexColor = Color;
    return out;
}
