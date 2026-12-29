// Ported from core/animate_sprite_interpolate.fsh (GLSL 330, separate shader objects) to WGSL.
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


struct SpriteAnimationInfo {
    ProjectionMatrix: mat4x4<f32>,
    SpriteMatrix: mat4x4<f32>,
    UPadding: f32,
    VPadding: f32,
    MipMapLevel: i32,
}
@group(0) @binding(7) var<uniform> spriteAnim: SpriteAnimationInfo;

@group(0) @binding(16) var CurrentSprite: texture_2d<f32>;
@group(0) @binding(17) var CurrentSpriteSampler: sampler;
@group(0) @binding(18) var NextSprite: texture_2d<f32>;
@group(0) @binding(19) var NextSpriteSampler: sampler;

struct FragIn {
    @location(0) fAnimationProgress: f32,
    @location(1) texCoord0: vec2<f32>,
}

@fragment
fn fs_main(input: FragIn) -> @location(0) vec4<f32> {
    let fAnimationProgress = input.fAnimationProgress;
    let texCoord0 = input.texCoord0;
    let currentColor = textureSampleLevel(CurrentSprite, CurrentSpriteSampler, texCoord0, f32(spriteAnim.MipMapLevel));
    let nextColor = textureSampleLevel(NextSprite, NextSpriteSampler, texCoord0, f32(spriteAnim.MipMapLevel));
    return mix(currentColor, nextColor, fAnimationProgress);
}
