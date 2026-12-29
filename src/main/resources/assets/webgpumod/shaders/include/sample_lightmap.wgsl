// Ported from include/sample_lightmap.glsl (GLSL 330, separate shader objects) to WGSL.
// Entry point: (shared module, no entry point).
// Default variant only: GLSL preprocessor defines that the host selects per draw
// (OIT_*, GLINT, PER_FACE_LIGHTING, EMISSIVE, NO_OVERLAY, DISSOLVE, ALPHA_CUTOUT,
// IMPROVED_FOG, CHECK_WATER_MASK, MULTIDRAW_TERRAIN, AFFECTED_BY_FOG_AND_LIGHT,
// IS_GRAYSCALE) are NOT set here; WebGPU depth is zero-to-one so
// RENDERPEARL_DEPTH_IS_ZERO_TO_ONE is assumed throughout.
// @group(0) bindings: 0=DynamicTransforms 1=Projection 2=Fog 3=Globals 4=Lighting
//   5=TerrainUniform 6=ChunkSection 7/8=per-shader config uniforms (see below),
//   16+=texture/sampler pairs, 24=storage buffers. Host must pack uniform buffers
//   with WGSL layout rules.
// GLSL overloads (vec2 / ivec2) became sample_lightmap_f32 / sample_lightmap_i32.

// GLSL had two overloads; WGSL has no overloading, hence the _f32/_i32 suffixes.
fn sample_lightmap_f32(lightMap: texture_2d<f32>, lightMapSampler: sampler, uv: vec2<f32>) -> vec4<f32> {
    return textureSampleLevel(lightMap, lightMapSampler, clamp(uv + vec2<f32>(0.5 / 16.0), vec2<f32>(0.5 / 16.0), vec2<f32>(15.5 / 16.0)), 0.0);
}

fn sample_lightmap_i32(lightMap: texture_2d<f32>, lightMapSampler: sampler, uv: vec2<i32>) -> vec4<f32> {
    return sample_lightmap_f32(lightMap, lightMapSampler, vec2<f32>(uv) / 255.0);
}
