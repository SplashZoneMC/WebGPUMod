// Ported from include/oit.glsl (GLSL 330, separate shader objects) to WGSL.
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
// Default (non-OIT) variant: executeAlphaOnlyPhase is a no-op, exactly as in the GLSL
// source when none of OIT_DEPTH_BOUNDS / OIT_ADDITIVE / OIT_TRANSMITTANCE is defined.
// The OIT stage files (oit/*.wgsl) implement the variant-specific helpers directly.
fn executeAlphaOnlyPhase(deviceDepth: f32, alpha: f32) {
    _ = deviceDepth;
    _ = alpha;
}
