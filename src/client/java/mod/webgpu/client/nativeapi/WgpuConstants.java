package mod.webgpu.client.nativeapi;

/**
 * WebGPU C API (webgpu.h / wgpu-native v24-v29) constants.
 */
public final class WgpuConstants {
    private WgpuConstants() {
    }

    // WGPUSType (webgpu.h / wgpu-native v24+)
    public static final int STYPE_INVALID = 0x00000000;
    public static final int STYPE_SHADER_SOURCE_SPIRV = 0x00000001;
    public static final int STYPE_SHADER_SOURCE_WGSL = 0x00000002;
    public static final int STYPE_SURFACE_SOURCE_METAL_LAYER = 0x00000004;
    public static final int STYPE_SURFACE_SOURCE_WINDOWS_HWND = 0x00000005;
    public static final int STYPE_SURFACE_SOURCE_XLIB_WINDOW = 0x00000006;
    public static final int STYPE_SURFACE_SOURCE_WAYLAND_SURFACE = 0x00000007;

    // WGPUPowerPreference
    public static final int POWER_PREFERENCE_UNDEFINED = 0x00000000;
    public static final int POWER_PREFERENCE_LOW_POWER = 0x00000001;
    public static final int POWER_PREFERENCE_HIGH_PERFORMANCE = 0x00000002;

    // WGPUFeatureLevel
    public static final int FEATURE_LEVEL_UNDEFINED = 0x00000000;
    public static final int FEATURE_LEVEL_COMPATIBILITY = 0x00000001;
    public static final int FEATURE_LEVEL_CORE = 0x00000002;

    // WGPUBackendType
    public static final int BACKEND_TYPE_UNDEFINED = 0x00000000;
    public static final int BACKEND_TYPE_NULL = 0x00000001;
    public static final int BACKEND_TYPE_WEBGPU = 0x00000002;
    public static final int BACKEND_TYPE_D3D11 = 0x00000003;
    public static final int BACKEND_TYPE_D3D12 = 0x00000004;
    public static final int BACKEND_TYPE_METAL = 0x00000005;
    public static final int BACKEND_TYPE_VULKAN = 0x00000006;
    public static final int BACKEND_TYPE_OPENGL = 0x00000007;
    public static final int BACKEND_TYPE_OPENGLES = 0x00000008;

    // WGPUAdapterType
    public static final int ADAPTER_TYPE_DISCRETE_GPU = 0x00000001;
    public static final int ADAPTER_TYPE_INTEGRATED_GPU = 0x00000002;
    public static final int ADAPTER_TYPE_CPU = 0x00000003;
    public static final int ADAPTER_TYPE_UNKNOWN = 0x00000004;

    // WGPUCallbackMode
    public static final int CALLBACK_MODE_WAIT_ANY_ONLY = 0x00000001;
    public static final int CALLBACK_MODE_ALLOW_PROCESS_EVENTS = 0x00000002;
    public static final int CALLBACK_MODE_ALLOW_SPONTANEOUS = 0x00000003;

    // WGPURequestAdapterStatus / WGPURequestDeviceStatus / WGPUMapAsyncStatus
    public static final int STATUS_SUCCESS = 0x00000001;

    // WGPUSurfaceGetCurrentTextureStatus
    public static final int SURFACE_TEXTURE_STATUS_SUCCESS_OPTIMAL = 0x00000001;
    public static final int SURFACE_TEXTURE_STATUS_SUCCESS_SUBOPTIMAL = 0x00000002;

    // WGPUBufferUsage flags (64-bit bitmask in WebGPU C API v24+)
    public static final long BUFFER_USAGE_NONE = 0x00000000L;
    public static final long BUFFER_USAGE_MAP_READ = 0x00000001L;
    public static final long BUFFER_USAGE_MAP_WRITE = 0x00000002L;
    public static final long BUFFER_USAGE_COPY_SRC = 0x00000004L;
    public static final long BUFFER_USAGE_COPY_DST = 0x00000008L;
    public static final long BUFFER_USAGE_INDEX = 0x00000010L;
    public static final long BUFFER_USAGE_VERTEX = 0x00000020L;
    public static final long BUFFER_USAGE_UNIFORM = 0x00000040L;
    public static final long BUFFER_USAGE_STORAGE = 0x00000080L;
    public static final long BUFFER_USAGE_INDIRECT = 0x00000100L;
    public static final long BUFFER_USAGE_QUERY_RESOLVE = 0x00000200L;

    // WGPUMapMode flags
    public static final long MAP_MODE_NONE = 0x00000000L;
    public static final long MAP_MODE_READ = 0x00000001L;
    public static final long MAP_MODE_WRITE = 0x00000002L;

    // WGPUTextureUsage flags
    public static final long TEXTURE_USAGE_NONE = 0x00000000L;
    public static final long TEXTURE_USAGE_COPY_SRC = 0x00000001L;
    public static final long TEXTURE_USAGE_COPY_DST = 0x00000002L;
    public static final long TEXTURE_USAGE_TEXTURE_BINDING = 0x00000004L;
    public static final long TEXTURE_USAGE_STORAGE_BINDING = 0x00000008L;
    public static final long TEXTURE_USAGE_RENDER_ATTACHMENT = 0x00000010L;

    // WGPUTextureDimension
    public static final int TEXTURE_DIMENSION_1D = 0x00000001;
    public static final int TEXTURE_DIMENSION_2D = 0x00000002;
    public static final int TEXTURE_DIMENSION_3D = 0x00000003;

    // WGPUTextureViewDimension
    public static final int TEXTURE_VIEW_DIMENSION_UNDEFINED = 0x00000000;
    public static final int TEXTURE_VIEW_DIMENSION_1D = 0x00000001;
    public static final int TEXTURE_VIEW_DIMENSION_2D = 0x00000002;
    public static final int TEXTURE_VIEW_DIMENSION_2D_ARRAY = 0x00000003;
    public static final int TEXTURE_VIEW_DIMENSION_CUBE = 0x00000004;
    public static final int TEXTURE_VIEW_DIMENSION_CUBE_ARRAY = 0x00000005;
    public static final int TEXTURE_VIEW_DIMENSION_3D = 0x00000006;

    // WGPUTextureAspect
    public static final int TEXTURE_ASPECT_ALL = 0x00000001;
    public static final int TEXTURE_ASPECT_STENCIL_ONLY = 0x00000002;
    public static final int TEXTURE_ASPECT_DEPTH_ONLY = 0x00000003;

    // WGPUTextureFormat (webgpu-native / webgpu.h v24-v29)
    public static final int TEXTURE_FORMAT_UNDEFINED = 0x00000000;
    public static final int TEXTURE_FORMAT_R8_UNORM = 0x00000001;
    public static final int TEXTURE_FORMAT_R8_SNORM = 0x00000002;
    public static final int TEXTURE_FORMAT_R8_UINT = 0x00000003;
    public static final int TEXTURE_FORMAT_R8_SINT = 0x00000004;
    public static final int TEXTURE_FORMAT_R16_UNORM = 0x00000005;
    public static final int TEXTURE_FORMAT_R16_SNORM = 0x00000006;
    public static final int TEXTURE_FORMAT_R16_UINT = 0x00000007;
    public static final int TEXTURE_FORMAT_R16_SINT = 0x00000008;
    public static final int TEXTURE_FORMAT_R16_FLOAT = 0x00000009;
    public static final int TEXTURE_FORMAT_RG8_UNORM = 0x0000000A;
    public static final int TEXTURE_FORMAT_RG8_SNORM = 0x0000000B;
    public static final int TEXTURE_FORMAT_RG8_UINT = 0x0000000C;
    public static final int TEXTURE_FORMAT_RG8_SINT = 0x0000000D;
    public static final int TEXTURE_FORMAT_R32_FLOAT = 0x0000000E;
    public static final int TEXTURE_FORMAT_R32_UINT = 0x0000000F;
    public static final int TEXTURE_FORMAT_R32_SINT = 0x00000010;
    public static final int TEXTURE_FORMAT_RG16_UNORM = 0x00000011;
    public static final int TEXTURE_FORMAT_RG16_SNORM = 0x00000012;
    public static final int TEXTURE_FORMAT_RG16_UINT = 0x00000013;
    public static final int TEXTURE_FORMAT_RG16_SINT = 0x00000014;
    public static final int TEXTURE_FORMAT_RG16_FLOAT = 0x00000015;
    public static final int TEXTURE_FORMAT_RGBA8_UNORM = 0x00000016;
    public static final int TEXTURE_FORMAT_RGBA8_UNORM_SRGB = 0x00000017;
    public static final int TEXTURE_FORMAT_RGBA8_SNORM = 0x00000018;
    public static final int TEXTURE_FORMAT_RGBA8_UINT = 0x00000019;
    public static final int TEXTURE_FORMAT_RGBA8_SINT = 0x0000001A;
    public static final int TEXTURE_FORMAT_BGRA8_UNORM = 0x0000001B;
    public static final int TEXTURE_FORMAT_BGRA8_UNORM_SRGB = 0x0000001C;
    public static final int TEXTURE_FORMAT_RGB10A2_UINT = 0x0000001D;
    public static final int TEXTURE_FORMAT_RGB10A2_UNORM = 0x0000001E;
    public static final int TEXTURE_FORMAT_RG11B10_UFLOAT = 0x0000001F;
    public static final int TEXTURE_FORMAT_RGB9E5_UFLOAT = 0x00000020;
    public static final int TEXTURE_FORMAT_RG32_FLOAT = 0x00000021;
    public static final int TEXTURE_FORMAT_RG32_UINT = 0x00000022;
    public static final int TEXTURE_FORMAT_RG32_SINT = 0x00000023;
    public static final int TEXTURE_FORMAT_RGBA16_UNORM = 0x00000024;
    public static final int TEXTURE_FORMAT_RGBA16_SNORM = 0x00000025;
    public static final int TEXTURE_FORMAT_RGBA16_UINT = 0x00000026;
    public static final int TEXTURE_FORMAT_RGBA16_SINT = 0x00000027;
    public static final int TEXTURE_FORMAT_RGBA16_FLOAT = 0x00000028;
    public static final int TEXTURE_FORMAT_RGBA32_FLOAT = 0x00000029;
    public static final int TEXTURE_FORMAT_RGBA32_UINT = 0x0000002A;
    public static final int TEXTURE_FORMAT_RGBA32_SINT = 0x0000002B;
    public static final int TEXTURE_FORMAT_STENCIL8 = 0x0000002C;
    public static final int TEXTURE_FORMAT_DEPTH16_UNORM = 0x0000002D;
    public static final int TEXTURE_FORMAT_DEPTH24_PLUS = 0x0000002E;
    public static final int TEXTURE_FORMAT_DEPTH24_PLUS_STENCIL8 = 0x0000002F;
    public static final int TEXTURE_FORMAT_DEPTH32_FLOAT = 0x00000030;
    public static final int TEXTURE_FORMAT_DEPTH32_FLOAT_STENCIL8 = 0x00000031;

    // WGPUAddressMode
    public static final int ADDRESS_MODE_CLAMP_TO_EDGE = 0x00000001;
    public static final int ADDRESS_MODE_REPEAT = 0x00000002;
    public static final int ADDRESS_MODE_MIRROR_REPEAT = 0x00000003;

    // WGPUFilterMode
    public static final int FILTER_MODE_NEAREST = 0x00000001;
    public static final int FILTER_MODE_LINEAR = 0x00000002;

    // WGPUCompareFunction
    public static final int COMPARE_UNDEFINED = 0x00000000;
    public static final int COMPARE_NEVER = 0x00000001;
    public static final int COMPARE_LESS = 0x00000002;
    public static final int COMPARE_EQUAL = 0x00000003;
    public static final int COMPARE_LESS_EQUAL = 0x00000004;
    public static final int COMPARE_GREATER = 0x00000005;
    public static final int COMPARE_NOT_EQUAL = 0x00000006;
    public static final int COMPARE_GREATER_EQUAL = 0x00000007;
    public static final int COMPARE_ALWAYS = 0x00000008;

    // WGPUBlendFactor
    public static final int BLEND_FACTOR_ZERO = 0x00000001;
    public static final int BLEND_FACTOR_ONE = 0x00000002;
    public static final int BLEND_FACTOR_SRC = 0x00000003;
    public static final int BLEND_FACTOR_ONE_MINUS_SRC = 0x00000004;
    public static final int BLEND_FACTOR_SRC_ALPHA = 0x00000005;
    public static final int BLEND_FACTOR_ONE_MINUS_SRC_ALPHA = 0x00000006;
    public static final int BLEND_FACTOR_DST = 0x00000007;
    public static final int BLEND_FACTOR_ONE_MINUS_DST = 0x00000008;
    public static final int BLEND_FACTOR_DST_ALPHA = 0x00000009;
    public static final int BLEND_FACTOR_ONE_MINUS_DST_ALPHA = 0x0000000A;
    public static final int BLEND_FACTOR_SRC_ALPHA_SATURATED = 0x0000000B;
    public static final int BLEND_FACTOR_CONSTANT = 0x0000000C;
    public static final int BLEND_FACTOR_ONE_MINUS_CONSTANT = 0x0000000D;

    // WGPUBlendOperation
    public static final int BLEND_OP_ADD = 0x00000001;
    public static final int BLEND_OP_SUBTRACT = 0x00000002;
    public static final int BLEND_OP_REVERSE_SUBTRACT = 0x00000003;
    public static final int BLEND_OP_MIN = 0x00000004;
    public static final int BLEND_OP_MAX = 0x00000005;

    // WGPUPrimitiveTopology
    public static final int PRIMITIVE_POINT_LIST = 0x00000001;
    public static final int PRIMITIVE_LINE_LIST = 0x00000002;
    public static final int PRIMITIVE_LINE_STRIP = 0x00000003;
    public static final int PRIMITIVE_TRIANGLE_LIST = 0x00000004;
    public static final int PRIMITIVE_TRIANGLE_STRIP = 0x00000005;

    // WGPUIndexFormat
    public static final int INDEX_FORMAT_UINT16 = 0x00000001;
    public static final int INDEX_FORMAT_UINT32 = 0x00000002;

    // WGPUPresentMode
    public static final int PRESENT_MODE_FIFO = 0x00000001;
    public static final int PRESENT_MODE_FIFO_RELAXED = 0x00000002;
    public static final int PRESENT_MODE_IMMEDIATE = 0x00000003;
    public static final int PRESENT_MODE_MAILBOX = 0x00000004;

    // WGPULoadOp / WGPUStoreOp (webgpu.h v24+: Undefined=0, Load=1, Clear=2)
    public static final int LOAD_OP_UNDEFINED = 0x00000000;
    public static final int LOAD_OP_LOAD = 0x00000001;
    public static final int LOAD_OP_CLEAR = 0x00000002;
    public static final int STORE_OP_UNDEFINED = 0x00000000;
    public static final int STORE_OP_STORE = 0x00000001;
    public static final int STORE_OP_DISCARD = 0x00000002;

    public static final int DEPTH_SLICE_UNDEFINED = 0xFFFFFFFF;

    // WGPUCompositeAlphaMode
    public static final int COMPOSITE_ALPHA_MODE_AUTO = 0x00000000;
    public static final int COMPOSITE_ALPHA_MODE_OPAQUE = 0x00000001;

    // WGPUCullMode
    public static final int CULL_MODE_NONE = 0x00000001;
    public static final int CULL_MODE_FRONT = 0x00000002;
    public static final int CULL_MODE_BACK = 0x00000003;

    // WGPUFrontFace
    public static final int FRONT_FACE_CCW = 0x00000001;
    public static final int FRONT_FACE_CW = 0x00000002;

    // WGPUColorWriteMask
    public static final long COLOR_WRITE_MASK_NONE = 0x00000000L;
    public static final long COLOR_WRITE_MASK_ALL = 0x0000000FL;

    // WGPUOptionalBool (webgpu.h v24+)
    public static final int OPTIONAL_BOOL_FALSE = 0x00000000;
    public static final int OPTIONAL_BOOL_TRUE = 0x00000001;
    public static final int OPTIONAL_BOOL_UNDEFINED = 0x00000002;

    // WGPUStencilOperation
    public static final int STENCIL_OP_UNDEFINED = 0x00000000;
    public static final int STENCIL_OP_KEEP = 0x00000001;
    public static final int STENCIL_OP_ZERO = 0x00000002;
    public static final int STENCIL_OP_REPLACE = 0x00000003;
    public static final int STENCIL_OP_INVERT = 0x00000004;
    public static final int STENCIL_OP_INCREMENT_CLAMP = 0x00000005;
    public static final int STENCIL_OP_DECREMENT_CLAMP = 0x00000006;
    public static final int STENCIL_OP_INCREMENT_WRAP = 0x00000007;
    public static final int STENCIL_OP_DECREMENT_WRAP = 0x00000008;

    // WGPUVertexStepMode (webgpu.h v24+)
    public static final int VERTEX_STEP_MODE_UNDEFINED = 0x00000000;
    public static final int VERTEX_STEP_MODE_VERTEX = 0x00000001;
    public static final int VERTEX_STEP_MODE_INSTANCE = 0x00000002;

    // WGPUVertexFormat (webgpu.h v24+)
    public static final int VERTEX_FORMAT_UINT8 = 0x00000001;
    public static final int VERTEX_FORMAT_UINT8X2 = 0x00000002;
    public static final int VERTEX_FORMAT_UINT8X4 = 0x00000003;
    public static final int VERTEX_FORMAT_SINT8 = 0x00000004;
    public static final int VERTEX_FORMAT_SINT8X2 = 0x00000005;
    public static final int VERTEX_FORMAT_SINT8X4 = 0x00000006;
    public static final int VERTEX_FORMAT_UNORM8 = 0x00000007;
    public static final int VERTEX_FORMAT_UNORM8X2 = 0x00000008;
    public static final int VERTEX_FORMAT_UNORM8X4 = 0x00000009;
    public static final int VERTEX_FORMAT_SNORM8 = 0x0000000A;
    public static final int VERTEX_FORMAT_SNORM8X2 = 0x0000000B;
    public static final int VERTEX_FORMAT_SNORM8X4 = 0x0000000C;
    public static final int VERTEX_FORMAT_UINT16 = 0x0000000D;
    public static final int VERTEX_FORMAT_UINT16X2 = 0x0000000E;
    public static final int VERTEX_FORMAT_UINT16X4 = 0x0000000F;
    public static final int VERTEX_FORMAT_SINT16 = 0x00000010;
    public static final int VERTEX_FORMAT_SINT16X2 = 0x00000011;
    public static final int VERTEX_FORMAT_SINT16X4 = 0x00000012;
    public static final int VERTEX_FORMAT_UNORM16 = 0x00000013;
    public static final int VERTEX_FORMAT_UNORM16X2 = 0x00000014;
    public static final int VERTEX_FORMAT_UNORM16X4 = 0x00000015;
    public static final int VERTEX_FORMAT_SNORM16 = 0x00000016;
    public static final int VERTEX_FORMAT_SNORM16X2 = 0x00000017;
    public static final int VERTEX_FORMAT_SNORM16X4 = 0x00000018;
    public static final int VERTEX_FORMAT_FLOAT16 = 0x00000019;
    public static final int VERTEX_FORMAT_FLOAT16X2 = 0x0000001A;
    public static final int VERTEX_FORMAT_FLOAT16X4 = 0x0000001B;
    public static final int VERTEX_FORMAT_FLOAT32 = 0x0000001C;
    public static final int VERTEX_FORMAT_FLOAT32X2 = 0x0000001D;
    public static final int VERTEX_FORMAT_FLOAT32X3 = 0x0000001E;
    public static final int VERTEX_FORMAT_FLOAT32X4 = 0x0000001F;
    public static final int VERTEX_FORMAT_UINT32 = 0x00000020;
    public static final int VERTEX_FORMAT_UINT32X2 = 0x00000021;
    public static final int VERTEX_FORMAT_UINT32X3 = 0x00000022;
    public static final int VERTEX_FORMAT_UINT32X4 = 0x00000023;
    public static final int VERTEX_FORMAT_SINT32 = 0x00000024;
    public static final int VERTEX_FORMAT_SINT32X2 = 0x00000025;
    public static final int VERTEX_FORMAT_SINT32X3 = 0x00000026;
    public static final int VERTEX_FORMAT_SINT32X4 = 0x00000027;
    public static final int VERTEX_FORMAT_UNORM10_10_10_2 = 0x00000028;

    // WGPUQueryType
    public static final int QUERY_TYPE_OCCLUSION = 0x00000001;
    public static final int QUERY_TYPE_TIMESTAMP = 0x00000002;

    // WGPUShaderStage (64-bit bitmask in webgpu.h v24+)
    public static final long SHADER_STAGE_NONE = 0x00000000L;
    public static final long SHADER_STAGE_VERTEX = 0x00000001L;
    public static final long SHADER_STAGE_FRAGMENT = 0x00000002L;
    public static final long SHADER_STAGE_COMPUTE = 0x00000004L;

    // WGPUBufferBindingType
    public static final int BUFFER_BINDING_TYPE_BINDING_NOT_USED = 0x00000000;
    public static final int BUFFER_BINDING_TYPE_UNDEFINED = 0x00000001;
    public static final int BUFFER_BINDING_TYPE_UNIFORM = 0x00000002;
    public static final int BUFFER_BINDING_TYPE_STORAGE = 0x00000003;
    public static final int BUFFER_BINDING_TYPE_READ_ONLY_STORAGE = 0x00000004;

    // WGPUSamplerBindingType
    public static final int SAMPLER_BINDING_TYPE_BINDING_NOT_USED = 0x00000000;
    public static final int SAMPLER_BINDING_TYPE_UNDEFINED = 0x00000001;
    public static final int SAMPLER_BINDING_TYPE_FILTERING = 0x00000002;
    public static final int SAMPLER_BINDING_TYPE_NON_FILTERING = 0x00000003;
    public static final int SAMPLER_BINDING_TYPE_COMPARISON = 0x00000004;

    // WGPUTextureSampleType
    public static final int TEXTURE_SAMPLE_TYPE_BINDING_NOT_USED = 0x00000000;
    public static final int TEXTURE_SAMPLE_TYPE_UNDEFINED = 0x00000001;
    public static final int TEXTURE_SAMPLE_TYPE_FLOAT = 0x00000002;
    public static final int TEXTURE_SAMPLE_TYPE_UNFILTERABLE_FLOAT = 0x00000003;
    public static final int TEXTURE_SAMPLE_TYPE_DEPTH = 0x00000004;
    public static final int TEXTURE_SAMPLE_TYPE_SINT = 0x00000005;
    public static final int TEXTURE_SAMPLE_TYPE_UINT = 0x00000006;

    // WGPUStorageTextureAccess
    public static final int STORAGE_TEXTURE_ACCESS_BINDING_NOT_USED = 0x00000000;

    // WGPUFeatureName (webgpu-native/webgpu-headers v24+/v29)
    public static final int FEATURE_INDIRECT_FIRST_INSTANCE = 0x0000000A;

    // WGPUNativeFeature (wgpu-native v29 ffi/wgpu.h)
    // MultiDrawIndirect (0x00030003) was removed in wgpu-native v29;
    // MultiDrawIndirectCount (0x00030004) enables native (non-emulated) multi-draw indirect.
    public static final int NATIVE_FEATURE_MULTI_DRAW_INDIRECT_COUNT = 0x00030004;
}
