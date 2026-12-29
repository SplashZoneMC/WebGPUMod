// Ported from core/rendertype_end_portal.fsh (GLSL 330, separate shader objects) to WGSL.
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
// GLSL mat4(scale*rotate) is reproduced via mat2; textureProj divides by w in WGSL.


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
@group(0) @binding(18) var Sampler1: texture_2d<f32>;
@group(0) @binding(19) var Sampler1Sampler: sampler;

const PORTAL_LAYERS: i32 = 16;

fn mat2_rotate_z(radians: f32) -> mat2x2<f32> {
    let c = cos(radians);
    let s = sin(radians);
    return mat2x2<f32>(vec2<f32>(c, -s), vec2<f32>(s, c));
}

const COLORS: array<vec3<f32>, 16> = array<vec3<f32>, 16>(
    vec3<f32>(0.022087, 0.098399, 0.110818),
    vec3<f32>(0.011892, 0.095924, 0.089485),
    vec3<f32>(0.027636, 0.101689, 0.100326),
    vec3<f32>(0.046564, 0.109883, 0.114838),
    vec3<f32>(0.064901, 0.117696, 0.097189),
    vec3<f32>(0.063761, 0.086895, 0.123646),
    vec3<f32>(0.084817, 0.111994, 0.166380),
    vec3<f32>(0.097489, 0.154120, 0.091064),
    vec3<f32>(0.106152, 0.131144, 0.195191),
    vec3<f32>(0.097721, 0.110188, 0.187229),
    vec3<f32>(0.133516, 0.138278, 0.148582),
    vec3<f32>(0.070006, 0.243332, 0.235792),
    vec3<f32>(0.196766, 0.142899, 0.214696),
    vec3<f32>(0.047281, 0.315338, 0.321970),
    vec3<f32>(0.204675, 0.390010, 0.302066),
    vec3<f32>(0.080955, 0.314821, 0.661491)
);

const SCALE_TRANSLATE: mat4x4<f32> = mat4x4<f32>(
    vec4<f32>(0.5, 0.0, 0.0, 0.25),
    vec4<f32>(0.0, 0.5, 0.0, 0.25),
    vec4<f32>(0.0, 0.0, 1.0, 0.0),
    vec4<f32>(0.0, 0.0, 0.0, 1.0)
);

fn end_portal_layer(layer: f32) -> mat4x4<f32> {
    let translate = mat4x4<f32>(
        vec4<f32>(1.0, 0.0, 0.0, 0.0),
        vec4<f32>(0.0, 1.0, 0.0, 0.0),
        vec4<f32>(0.0, 0.0, 1.0, 0.0),
        vec4<f32>(17.0 / layer, (2.0 + layer / 1.5) * (globalsU.GameTime * 1.5), 0.0, 1.0)
    );
    let rotate = mat2_rotate_z(radians((layer * layer * 4321.0 + layer * 9.0) * 2.0));
    let scaledRotate = ((4.5 - layer / 4.0) * 2.0) * rotate;
    // GLSL mat4(mat2) zero-pads the remaining rows/columns.
    let scaleMat = mat4x4<f32>(
        vec4<f32>(scaledRotate[0][0], scaledRotate[0][1], 0.0, 0.0),
        vec4<f32>(scaledRotate[1][0], scaledRotate[1][1], 0.0, 0.0),
        vec4<f32>(0.0, 0.0, 1.0, 0.0),
        vec4<f32>(0.0, 0.0, 0.0, 1.0)
    );
    return scaleMat * translate * SCALE_TRANSLATE;
}

struct FragIn {
    @location(0) texProj0: vec4<f32>,
    @location(1) sphericalVertexDistance: f32,
    @location(2) cylindricalVertexDistance: f32,
}

@fragment
fn fs_main(input: FragIn) -> @location(0) vec4<f32> {
    let texProj0 = input.texProj0;
    let sphericalVertexDistance = input.sphericalVertexDistance;
    let cylindricalVertexDistance = input.cylindricalVertexDistance;
    // HOST-DEFINED in the GLSL build; COLORS has 16 entries.
    var color = textureSample(Sampler0, Sampler0Sampler, texProj0.xy / texProj0.w).rgb * COLORS[0];
    for (var i: i32 = 0; i < PORTAL_LAYERS; i++) {
        let proj = texProj0 * end_portal_layer(f32(i + 1));
        color += textureSample(Sampler1, Sampler1Sampler, proj.xy / proj.w).rgb * COLORS[u32(i)];
    }
    return apply_fog(vec4<f32>(color, 1.0), sphericalVertexDistance, cylindricalVertexDistance, fogU.FogEnvironmentalStart, fogU.FogEnvironmentalEnd, fogU.FogRenderDistanceStart, fogU.FogRenderDistanceEnd, fogU.FogColor);
}
