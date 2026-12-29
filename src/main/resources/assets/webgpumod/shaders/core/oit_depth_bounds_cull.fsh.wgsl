// Ported from core/oit_depth_bounds_cull.fsh (GLSL 330, separate shader objects) to WGSL.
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
// WebGPU has no subpass inputs: DepthBoundsSampler is a texture read with textureLoad.

struct Projection {
    ProjMat: mat4x4<f32>,
}
@group(0) @binding(1) var<uniform> proj: Projection;
@group(0) @binding(16) var DepthBoundsSampler: texture_2d<f32>;

fn deviceToLinearDepth(deviceDepth: f32) -> f32 {
    return proj.ProjMat[3][2] / (deviceDepth + proj.ProjMat[2][2]);
}

struct FragIn {
    @location(0) texCoord: vec2<f32>,
    @builtin(position) fragCoord: vec4<f32>,
}

struct FragOut {
    @location(0) color: vec4<f32>,
    @builtin(frag_depth) fragDepth: f32,
}

@fragment
fn fs_main(input: FragIn) -> FragOut {
    let texCoord = input.texCoord;
    _ = texCoord;
    let depthBounds = textureLoad(DepthBoundsSampler, vec2<i32>(input.fragCoord.xy), 0);
    let closestBoundLinearDepthNegated = depthBounds.r;
    let furthestBoundLinearDepth = depthBounds.g;
    let closestBoundDeviceDepth = depthBounds.b;
    let opaqueOitDeviceDepth = depthBounds.a;
    let opaqueOitLinearDepth = deviceToLinearDepth(opaqueOitDeviceDepth);
    var out: FragOut;
    out.color = vec4<f32>(closestBoundLinearDepthNegated, min(furthestBoundLinearDepth, opaqueOitLinearDepth), closestBoundDeviceDepth, opaqueOitDeviceDepth);
    out.fragDepth = opaqueOitDeviceDepth;
    return out;
}
