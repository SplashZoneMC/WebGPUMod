// Ported from core/lightmap.fsh (GLSL 330, separate shader objects) to WGSL.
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


struct LightmapInfo {
    SkyFactor: f32,
    BlockFactor: f32,
    NightVisionFactor: f32,
    DarknessScale: f32,
    BossOverlayWorldDarkeningFactor: f32,
    BrightnessFactor: f32,
    BlockLightTint: vec3<f32>,
    SkyLightColor: vec3<f32>,
    AmbientColor: vec3<f32>,
    NightVisionColor: vec3<f32>,
}
@group(0) @binding(7) var<uniform> lightmapInfo: LightmapInfo;

fn get_brightness(level: f32) -> f32 {
    return level / (4.0 - 3.0 * level);
}

fn notGamma(color: vec3<f32>) -> vec3<f32> {
    let maxComponent = max(max(color.x, color.y), color.z);
    let maxInverted = 1.0 - maxComponent;
    let maxScaled = 1.0 - maxInverted * maxInverted * maxInverted * maxInverted;
    return color * (maxScaled / maxComponent);
}

fn parabolicMixFactor(level: f32) -> f32 {
    return (2.0 * level - 1.0) * (2.0 * level - 1.0);
}

struct FragIn {
    @location(0) texCoord: vec2<f32>,
}

@fragment
fn fs_main(input: FragIn) -> @location(0) vec4<f32> {
    let texCoord = input.texCoord;
    let block_level = floor(texCoord.x * 16.0) / 15.0;
    let sky_level = floor(texCoord.y * 16.0) / 15.0;
    let block_brightness = get_brightness(block_level) * lightmapInfo.BlockFactor;
    let sky_brightness = get_brightness(sky_level) * lightmapInfo.SkyFactor;
    let nightVisionColor = lightmapInfo.NightVisionColor * lightmapInfo.NightVisionFactor;
    var color = max(lightmapInfo.AmbientColor, nightVisionColor);
    color += lightmapInfo.SkyLightColor * sky_brightness;
    let BlockLightColor = mix(lightmapInfo.BlockLightTint, vec3<f32>(1.0), 0.9 * parabolicMixFactor(block_level));
    color += BlockLightColor * block_brightness;
    color = mix(color, color * vec3<f32>(0.7, 0.6, 0.6), lightmapInfo.BossOverlayWorldDarkeningFactor);
    color = color - vec3<f32>(lightmapInfo.DarknessScale);
    color = clamp(color, vec3<f32>(0.0), vec3<f32>(1.0));
    let notGammaColor = notGamma(color);
    color = mix(color, notGammaColor, lightmapInfo.BrightnessFactor);
    return vec4<f32>(color, 1.0);
}
