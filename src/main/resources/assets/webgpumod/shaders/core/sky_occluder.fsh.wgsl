// Ported from core/sky_occluder.fsh (GLSL 330, separate shader objects) to WGSL.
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


struct DynamicTransforms {
    ModelViewMat: mat4x4<f32>,
    TextureMat: mat4x4<f32>,
    ColorModulator: vec4<f32>,
    ModelOffset: vec3<f32>,
}
@group(0) @binding(0) var<uniform> dt: DynamicTransforms;

struct SkyOccluderInfo {
    OcclusionStartAngle: f32,
    OcclusionEndAngle: f32,
}
@group(0) @binding(7) var<uniform> skyOccluderInfo: SkyOccluderInfo;

struct FragIn {
    @location(0) viewDirection: vec3<f32>,
}

@fragment
fn fs_main(input: FragIn) -> @location(0) vec4<f32> {
    let viewDirection = input.viewDirection;
    let modelViewMat3 = mat3x3<f32>(dt.ModelViewMat[0].xyz, dt.ModelViewMat[1].xyz, dt.ModelViewMat[2].xyz);
    let worldDirection = normalize(transpose(modelViewMat3) * viewDirection);
    let fragmentAngle = degrees(asin(clamp(worldDirection.y, -1.0, 1.0)));
    let alpha = smoothstep(skyOccluderInfo.OcclusionStartAngle, skyOccluderInfo.OcclusionEndAngle, fragmentAngle);
    return vec4<f32>(dt.ColorModulator.rgb, alpha);
}
