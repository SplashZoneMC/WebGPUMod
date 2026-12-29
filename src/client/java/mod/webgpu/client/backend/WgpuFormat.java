package mod.webgpu.client.backend;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.device.GpuSurface;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendOp;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import mod.webgpu.client.nativeapi.WgpuConstants;

/**
 * Conversion helpers between RenderPearl enums/bitmasks and WebGPU C API values.
 */
public final class WgpuFormat {
    private WgpuFormat() {
    }

    public static int toWgpuTextureFormat(final GpuFormat format) {
        return switch (format) {
            case R8_UNORM -> WgpuConstants.TEXTURE_FORMAT_R8_UNORM;
            case R8_SNORM -> WgpuConstants.TEXTURE_FORMAT_R8_SNORM;
            case R8_UINT -> WgpuConstants.TEXTURE_FORMAT_R8_UINT;
            case R8_SINT -> WgpuConstants.TEXTURE_FORMAT_R8_SINT;
            case RG8_UNORM -> WgpuConstants.TEXTURE_FORMAT_RG8_UNORM;
            case RG8_SNORM -> WgpuConstants.TEXTURE_FORMAT_RG8_SNORM;
            case RG8_UINT -> WgpuConstants.TEXTURE_FORMAT_RG8_UINT;
            case RG8_SINT -> WgpuConstants.TEXTURE_FORMAT_RG8_SINT;
            case RGB8_UNORM, RGBA8_UNORM -> WgpuConstants.TEXTURE_FORMAT_RGBA8_UNORM;
            case RGB8_SNORM, RGBA8_SNORM -> WgpuConstants.TEXTURE_FORMAT_RGBA8_SNORM;
            case RGB8_UINT, RGBA8_UINT -> WgpuConstants.TEXTURE_FORMAT_RGBA8_UINT;
            case RGB8_SINT, RGBA8_SINT -> WgpuConstants.TEXTURE_FORMAT_RGBA8_SINT;
            case R16_UINT -> WgpuConstants.TEXTURE_FORMAT_R16_UINT;
            case R16_SINT -> WgpuConstants.TEXTURE_FORMAT_R16_SINT;
            case R16_FLOAT -> WgpuConstants.TEXTURE_FORMAT_R16_FLOAT;
            case RG16_UINT -> WgpuConstants.TEXTURE_FORMAT_RG16_UINT;
            case RG16_SINT -> WgpuConstants.TEXTURE_FORMAT_RG16_SINT;
            case RG16_FLOAT -> WgpuConstants.TEXTURE_FORMAT_RG16_FLOAT;
            case RGB16_UINT, RGBA16_UINT -> WgpuConstants.TEXTURE_FORMAT_RGBA16_UINT;
            case RGB16_SINT, RGBA16_SINT -> WgpuConstants.TEXTURE_FORMAT_RGBA16_SINT;
            case RGB16_FLOAT, RGBA16_FLOAT -> WgpuConstants.TEXTURE_FORMAT_RGBA16_FLOAT;
            case R32_UINT -> WgpuConstants.TEXTURE_FORMAT_R32_UINT;
            case R32_SINT -> WgpuConstants.TEXTURE_FORMAT_R32_SINT;
            case R32_FLOAT -> WgpuConstants.TEXTURE_FORMAT_R32_FLOAT;
            case RG32_UINT -> WgpuConstants.TEXTURE_FORMAT_RG32_UINT;
            case RG32_SINT -> WgpuConstants.TEXTURE_FORMAT_RG32_SINT;
            case RG32_FLOAT -> WgpuConstants.TEXTURE_FORMAT_RG32_FLOAT;
            case RGB32_UINT, RGBA32_UINT -> WgpuConstants.TEXTURE_FORMAT_RGBA32_UINT;
            case RGB32_SINT, RGBA32_SINT -> WgpuConstants.TEXTURE_FORMAT_RGBA32_SINT;
            case RGB32_FLOAT, RGBA32_FLOAT -> WgpuConstants.TEXTURE_FORMAT_RGBA32_FLOAT;
            case RGB10A2_UNORM -> WgpuConstants.TEXTURE_FORMAT_RGB10A2_UNORM;
            case RGB10A2_UINT -> WgpuConstants.TEXTURE_FORMAT_RGB10A2_UINT;
            case RG11B10_FLOAT -> WgpuConstants.TEXTURE_FORMAT_RG11B10_UFLOAT;
            case D32_FLOAT -> WgpuConstants.TEXTURE_FORMAT_DEPTH32_FLOAT;
            case D32_FLOAT_S8_UINT -> WgpuConstants.TEXTURE_FORMAT_DEPTH32_FLOAT_STENCIL8;
            case D24_UNORM_S8_UINT -> WgpuConstants.TEXTURE_FORMAT_DEPTH24_PLUS_STENCIL8;
            case D16_UNORM -> WgpuConstants.TEXTURE_FORMAT_DEPTH16_UNORM;
            case S8_UINT -> WgpuConstants.TEXTURE_FORMAT_STENCIL8;
            default -> WgpuConstants.TEXTURE_FORMAT_RGBA8_UNORM;
        };
    }

    public static long toWgpuBufferUsage(final @GpuBuffer.Usage int usage) {
        // WgpuBuffer handles map() via its CPU shadow backingStorage and uploads via queueWriteBuffer (COPY_DST).
        // WebGPU forbids combining MAP_READ/MAP_WRITE with UNIFORM/VERTEX/INDEX/etc.
        long wgpu = WgpuConstants.BUFFER_USAGE_COPY_DST;
        if ((usage & GpuBuffer.USAGE_COPY_SRC) != 0) wgpu |= WgpuConstants.BUFFER_USAGE_COPY_SRC;
        if ((usage & GpuBuffer.USAGE_VERTEX) != 0) wgpu |= WgpuConstants.BUFFER_USAGE_VERTEX;
        if ((usage & GpuBuffer.USAGE_INDEX) != 0) wgpu |= WgpuConstants.BUFFER_USAGE_INDEX;
        if ((usage & GpuBuffer.USAGE_UNIFORM) != 0) wgpu |= WgpuConstants.BUFFER_USAGE_UNIFORM;
        if ((usage & GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER) != 0) wgpu |= WgpuConstants.BUFFER_USAGE_STORAGE;
        if ((usage & GpuBuffer.USAGE_INDIRECT_PARAMETERS) != 0) wgpu |= WgpuConstants.BUFFER_USAGE_INDIRECT;
        return wgpu;
    }

    public static long toWgpuTextureUsage(final @GpuTexture.Usage int usage) {
        long wgpu = WgpuConstants.TEXTURE_USAGE_NONE;
        if ((usage & GpuTexture.USAGE_COPY_DST) != 0) wgpu |= WgpuConstants.TEXTURE_USAGE_COPY_DST;
        if ((usage & GpuTexture.USAGE_COPY_SRC) != 0) wgpu |= WgpuConstants.TEXTURE_USAGE_COPY_SRC;
        if ((usage & GpuTexture.USAGE_TEXTURE_BINDING) != 0) wgpu |= WgpuConstants.TEXTURE_USAGE_TEXTURE_BINDING;
        if ((usage & GpuTexture.USAGE_RENDER_ATTACHMENT) != 0) wgpu |= WgpuConstants.TEXTURE_USAGE_RENDER_ATTACHMENT;
        return wgpu;
    }

    public static int toWgpuAddressMode(final AddressMode mode) {
        return switch (mode) {
            case REPEAT -> WgpuConstants.ADDRESS_MODE_REPEAT;
            case CLAMP_TO_EDGE -> WgpuConstants.ADDRESS_MODE_CLAMP_TO_EDGE;
        };
    }

    public static int toWgpuFilterMode(final FilterMode mode) {
        return switch (mode) {
            case NEAREST -> WgpuConstants.FILTER_MODE_NEAREST;
            case LINEAR -> WgpuConstants.FILTER_MODE_LINEAR;
        };
    }

    public static int toWgpuCompareFunction(final CompareOp op) {
        return switch (op) {
            case ALWAYS_PASS -> WgpuConstants.COMPARE_ALWAYS;
            case LESS_THAN -> WgpuConstants.COMPARE_LESS;
            case LESS_THAN_OR_EQUAL -> WgpuConstants.COMPARE_LESS_EQUAL;
            case EQUAL -> WgpuConstants.COMPARE_EQUAL;
            case NOT_EQUAL -> WgpuConstants.COMPARE_NOT_EQUAL;
            case GREATER_THAN_OR_EQUAL -> WgpuConstants.COMPARE_GREATER_EQUAL;
            case GREATER_THAN -> WgpuConstants.COMPARE_GREATER;
            case NEVER_PASS -> WgpuConstants.COMPARE_NEVER;
        };
    }

    public static int toWgpuBlendFactor(final BlendFactor factor) {
        return switch (factor) {
            case CONSTANT_ALPHA, CONSTANT_COLOR -> WgpuConstants.BLEND_FACTOR_CONSTANT;
            case ONE_MINUS_CONSTANT_ALPHA, ONE_MINUS_CONSTANT_COLOR -> WgpuConstants.BLEND_FACTOR_ONE_MINUS_CONSTANT;
            case DST_ALPHA -> WgpuConstants.BLEND_FACTOR_DST_ALPHA;
            case DST_COLOR -> WgpuConstants.BLEND_FACTOR_DST;
            case ONE -> WgpuConstants.BLEND_FACTOR_ONE;
            case ONE_MINUS_DST_ALPHA -> WgpuConstants.BLEND_FACTOR_ONE_MINUS_DST_ALPHA;
            case ONE_MINUS_DST_COLOR -> WgpuConstants.BLEND_FACTOR_ONE_MINUS_DST;
            case ONE_MINUS_SRC_ALPHA -> WgpuConstants.BLEND_FACTOR_ONE_MINUS_SRC_ALPHA;
            case ONE_MINUS_SRC_COLOR -> WgpuConstants.BLEND_FACTOR_ONE_MINUS_SRC;
            case SRC_ALPHA -> WgpuConstants.BLEND_FACTOR_SRC_ALPHA;
            case SRC_ALPHA_SATURATE -> WgpuConstants.BLEND_FACTOR_SRC_ALPHA_SATURATED;
            case SRC_COLOR -> WgpuConstants.BLEND_FACTOR_SRC;
            case ZERO -> WgpuConstants.BLEND_FACTOR_ZERO;
        };
    }

    public static int toWgpuBlendOp(final BlendOp op) {
        return switch (op) {
            case ADD -> WgpuConstants.BLEND_OP_ADD;
            case SUBTRACT -> WgpuConstants.BLEND_OP_SUBTRACT;
            case REVERSE_SUBTRACT -> WgpuConstants.BLEND_OP_REVERSE_SUBTRACT;
            case MIN -> WgpuConstants.BLEND_OP_MIN;
            case MAX -> WgpuConstants.BLEND_OP_MAX;
        };
    }

    public static int toWgpuPrimitiveTopology(final PrimitiveTopology topology) {
        return switch (topology) {
            case POINTS -> WgpuConstants.PRIMITIVE_POINT_LIST;
            case LINES, DEBUG_LINES -> WgpuConstants.PRIMITIVE_LINE_LIST;
            case DEBUG_LINE_STRIP -> WgpuConstants.PRIMITIVE_LINE_STRIP;
            case TRIANGLES, QUADS -> WgpuConstants.PRIMITIVE_TRIANGLE_LIST;
            case TRIANGLE_STRIP, TRIANGLE_FAN -> WgpuConstants.PRIMITIVE_TRIANGLE_STRIP;
        };
    }

    public static int toWgpuIndexFormat(final IndexType indexType) {
        return switch (indexType) {
            case SHORT -> WgpuConstants.INDEX_FORMAT_UINT16;
            case INT -> WgpuConstants.INDEX_FORMAT_UINT32;
        };
    }

    public static int toWgpuPresentMode(final GpuSurface.PresentMode presentMode) {
        return switch (presentMode) {
            case IMMEDIATE -> WgpuConstants.PRESENT_MODE_IMMEDIATE;
            case MAILBOX -> WgpuConstants.PRESENT_MODE_MAILBOX;
            case FIFO -> WgpuConstants.PRESENT_MODE_FIFO;
            case FIFO_RELAXED -> WgpuConstants.PRESENT_MODE_FIFO_RELAXED;
        };
    }

    public static int toWgpuCullMode(final boolean cull) {
        return cull ? WgpuConstants.CULL_MODE_BACK : WgpuConstants.CULL_MODE_NONE;
    }

    public static int toWgpuVertexFormat(final GpuFormat format) {
        return switch (format) {
            case R8_UNORM -> WgpuConstants.VERTEX_FORMAT_UNORM8;
            case RG8_UNORM -> WgpuConstants.VERTEX_FORMAT_UNORM8X2;
            case RGB8_UNORM, RGBA8_UNORM -> WgpuConstants.VERTEX_FORMAT_UNORM8X4;
            case R8_SNORM -> WgpuConstants.VERTEX_FORMAT_SNORM8;
            case RG8_SNORM -> WgpuConstants.VERTEX_FORMAT_SNORM8X2;
            case RGB8_SNORM, RGBA8_SNORM -> WgpuConstants.VERTEX_FORMAT_SNORM8X4;
            case R8_UINT -> WgpuConstants.VERTEX_FORMAT_UINT8;
            case RG8_UINT -> WgpuConstants.VERTEX_FORMAT_UINT8X2;
            case RGB8_UINT, RGBA8_UINT -> WgpuConstants.VERTEX_FORMAT_UINT8X4;
            case R8_SINT -> WgpuConstants.VERTEX_FORMAT_SINT8;
            case RG8_SINT -> WgpuConstants.VERTEX_FORMAT_SINT8X2;
            case RGB8_SINT, RGBA8_SINT -> WgpuConstants.VERTEX_FORMAT_SINT8X4;
            case R16_UNORM -> WgpuConstants.VERTEX_FORMAT_UNORM16;
            case RG16_UNORM -> WgpuConstants.VERTEX_FORMAT_UNORM16X2;
            case RGB16_UNORM, RGBA16_UNORM -> WgpuConstants.VERTEX_FORMAT_UNORM16X4;
            case R16_SNORM -> WgpuConstants.VERTEX_FORMAT_SNORM16;
            case RG16_SNORM -> WgpuConstants.VERTEX_FORMAT_SNORM16X2;
            case RGB16_SNORM, RGBA16_SNORM -> WgpuConstants.VERTEX_FORMAT_SNORM16X4;
            case R16_UINT -> WgpuConstants.VERTEX_FORMAT_UINT16;
            case RG16_UINT -> WgpuConstants.VERTEX_FORMAT_UINT16X2;
            case RGB16_UINT, RGBA16_UINT -> WgpuConstants.VERTEX_FORMAT_UINT16X4;
            case R16_SINT -> WgpuConstants.VERTEX_FORMAT_SINT16;
            case RG16_SINT -> WgpuConstants.VERTEX_FORMAT_SINT16X2;
            case RGB16_SINT, RGBA16_SINT -> WgpuConstants.VERTEX_FORMAT_SINT16X4;
            case R16_FLOAT -> WgpuConstants.VERTEX_FORMAT_FLOAT16;
            case RG16_FLOAT -> WgpuConstants.VERTEX_FORMAT_FLOAT16X2;
            case RGB16_FLOAT, RGBA16_FLOAT -> WgpuConstants.VERTEX_FORMAT_FLOAT16X4;
            case R32_UINT -> WgpuConstants.VERTEX_FORMAT_UINT32;
            case RG32_UINT -> WgpuConstants.VERTEX_FORMAT_UINT32X2;
            case RGB32_UINT -> WgpuConstants.VERTEX_FORMAT_UINT32X3;
            case RGBA32_UINT -> WgpuConstants.VERTEX_FORMAT_UINT32X4;
            case R32_SINT -> WgpuConstants.VERTEX_FORMAT_SINT32;
            case RG32_SINT -> WgpuConstants.VERTEX_FORMAT_SINT32X2;
            case RGB32_SINT -> WgpuConstants.VERTEX_FORMAT_SINT32X3;
            case RGBA32_SINT -> WgpuConstants.VERTEX_FORMAT_SINT32X4;
            case R32_FLOAT -> WgpuConstants.VERTEX_FORMAT_FLOAT32;
            case RG32_FLOAT -> WgpuConstants.VERTEX_FORMAT_FLOAT32X2;
            case RGB32_FLOAT -> WgpuConstants.VERTEX_FORMAT_FLOAT32X3;
            case RGBA32_FLOAT -> WgpuConstants.VERTEX_FORMAT_FLOAT32X4;
            case RGB10A2_UNORM -> WgpuConstants.VERTEX_FORMAT_UNORM10_10_10_2;
            default -> WgpuConstants.VERTEX_FORMAT_FLOAT32X4;
        };
    }
}
