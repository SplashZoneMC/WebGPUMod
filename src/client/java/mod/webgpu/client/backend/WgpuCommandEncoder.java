package mod.webgpu.client.backend;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.buffers.TransientMemory;
import com.mojang.renderpearl.api.commands.GpuFence;
import com.mojang.renderpearl.api.commands.GpuQueryPool;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.api.CommandEncoderBackend;
import com.mojang.renderpearl.backend.api.RenderPassBackend;
import java.lang.foreign.MemorySegment;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import mod.webgpu.client.nativeapi.WgpuConstants;
import mod.webgpu.client.nativeapi.WgpuNative;
import org.joml.Vector4fc;

/**
 * WebGPU-backed CommandEncoderBackend implementation recording native command buffers.
 */
public final class WgpuCommandEncoder implements CommandEncoderBackend {
    private record SubRegionClearKey(
        int colorFormat,
        boolean clearColor,
        int rBits,
        int gBits,
        int bBits,
        int aBits,
        int depthFormat,
        boolean clearDepth,
        int depthBits
    ) {}

    private final WgpuDevice device;
    private final WgpuTransientMemory transientMemory;
    private final Map<SubRegionClearKey, MemorySegment> subRegionClearPipelines = new HashMap<>();
    private final List<WgpuNative.ColorAttachmentDesc> scratchColorDescs = new ArrayList<>(4);
    private MemorySegment nativeEncoder = MemorySegment.NULL;
    private WgpuRenderPass activeRenderPass;

    public WgpuCommandEncoder(final WgpuDevice device) {
        this.device = device;
        this.transientMemory = new WgpuTransientMemory(device);
    }

    private MemorySegment ensureEncoder() {
        if (WgpuNative.isNull(this.nativeEncoder) && !WgpuNative.isNull(this.device.nativeDevice())) {
            this.nativeEncoder = this.device.nativeApi().createCommandEncoder(this.device.nativeDevice());
        }
        return this.nativeEncoder;
    }

    public void flush() {
        if (this.activeRenderPass != null) {
            submitRenderPass();
        }
        if (!WgpuNative.isNull(this.nativeEncoder)) {
            WgpuNative api = this.device.nativeApi();
            MemorySegment cmd = api.commandEncoderFinish(this.nativeEncoder);
            api.commandEncoderRelease(this.nativeEncoder);
            this.nativeEncoder = MemorySegment.NULL;
            if (!WgpuNative.isNull(cmd)) {
                MemorySegment queue = this.device.nativeQueue();
                if (!WgpuNative.isNull(queue)) {
                    api.queueSubmitOne(queue, cmd);
                }
                api.commandBufferRelease(cmd);
            }
        }
    }

    private int submitCount;

    @Override
    public void submit() {
        flush();
        if ((++this.submitCount & 15) == 0) {
            this.device.processEvents();
        }
        this.transientMemory.reset();
    }

    @Override
    public TransientMemory transientMemory() {
        return this.transientMemory;
    }

    @Override
    public RenderPassBackend createRenderPass(final RenderPassDescriptor descriptor) {
        if (this.activeRenderPass != null) {
            submitRenderPass();
        }
        MemorySegment nativePass = MemorySegment.NULL;
        MemorySegment encoder = ensureEncoder();
        if (!WgpuNative.isNull(encoder) && descriptor != null && !descriptor.attachments().isEmpty()) {
            RenderPassLayout.Subpass subpass = descriptor.layout().subpass(0);
            List<RenderPassDescriptor.Attachment> attachments = descriptor.attachments();
            com.mojang.renderpearl.api.commands.RenderPass.RenderArea area = descriptor.renderArea();

            boolean anySubRegion = false;
            int passWidth = 0;
            int passHeight = 0;
            int colorFormat = WgpuConstants.TEXTURE_FORMAT_UNDEFINED;
            boolean needSubRegionColorClear = false;
            float subR = 0.0F, subG = 0.0F, subB = 0.0F, subA = 0.0F;
            int depthFormat = WgpuConstants.TEXTURE_FORMAT_UNDEFINED;
            boolean needSubRegionDepthClear = false;
            float subDepth = 0.0F;

            List<WgpuNative.ColorAttachmentDesc> colorDescs = this.scratchColorDescs;
            colorDescs.clear();
            for (int i = 0; i < subpass.colorAttachments().size(); i++) {
                int idx = subpass.colorAttachments().getByte(i);
                if (idx < 0 || idx >= attachments.size()) {
                    continue;
                }
                RenderPassDescriptor.Attachment att = attachments.get(idx);
                if (!(att.textureView() instanceof WgpuTextureView wgpuView) || wgpuView.isClosed() || WgpuNative.isNull(wgpuView.nativeHandle())
                    || wgpuView.texture() == null || (wgpuView.texture().usage() & GpuTexture.USAGE_RENDER_ATTACHMENT) == 0) {
                    continue;
                }
                int viewW = wgpuView.getWidth(0);
                int viewH = wgpuView.getHeight(0);
                boolean isSubRegion = area != null && (area.width() < viewW || area.height() < viewH);
                if (colorFormat == WgpuConstants.TEXTURE_FORMAT_UNDEFINED) {
                    colorFormat = WgpuFormat.toWgpuTextureFormat(wgpuView.texture().getFormat());
                }
                int loadOp = isSubRegion
                    ? WgpuConstants.LOAD_OP_LOAD
                    : (att.clearValue() != null
                        ? WgpuConstants.LOAD_OP_CLEAR
                        : (att.load() ? WgpuConstants.LOAD_OP_LOAD : WgpuConstants.LOAD_OP_CLEAR));
                int storeOp = att.store() ? WgpuConstants.STORE_OP_STORE : WgpuConstants.STORE_OP_DISCARD;
                double r = 0.0, g = 0.0, b = 0.0, a = 1.0;
                if (att.clearValue() != null && att.clearValue().color() != null) {
                    Vector4fc c = att.clearValue().color();
                    r = c.x();
                    g = c.y();
                    b = c.z();
                    a = c.w();
                    if (isSubRegion) {
                        needSubRegionColorClear = true;
                        subR = c.x();
                        subG = c.y();
                        subB = c.z();
                        subA = c.w();
                    }
                }
                if (isSubRegion) {
                    anySubRegion = true;
                    passWidth = viewW;
                    passHeight = viewH;
                }
                colorDescs.add(new WgpuNative.ColorAttachmentDesc(wgpuView.nativeHandle(), loadOp, storeOp, r, g, b, a));
            }

            WgpuNative.DepthAttachmentDesc depthDesc = null;
            int depthIdx = subpass.depthStencilAttachment();
            if (depthIdx >= 0 && depthIdx < attachments.size()) {
                RenderPassDescriptor.Attachment att = attachments.get(depthIdx);
                if (att.textureView() instanceof WgpuTextureView wgpuView && !wgpuView.isClosed() && !WgpuNative.isNull(wgpuView.nativeHandle())
                    && wgpuView.texture() != null && (wgpuView.texture().usage() & GpuTexture.USAGE_RENDER_ATTACHMENT) != 0) {
                    int viewW = wgpuView.getWidth(0);
                    int viewH = wgpuView.getHeight(0);
                    boolean isSubRegion = area != null && (area.width() < viewW || area.height() < viewH);
                    depthFormat = WgpuFormat.toWgpuTextureFormat(wgpuView.texture().getFormat());
                    int depthLoadOp = isSubRegion
                        ? WgpuConstants.LOAD_OP_LOAD
                        : (att.clearValue() != null
                            ? WgpuConstants.LOAD_OP_CLEAR
                            : (att.load() ? WgpuConstants.LOAD_OP_LOAD : WgpuConstants.LOAD_OP_CLEAR));
                    int depthStoreOp = att.store() ? WgpuConstants.STORE_OP_STORE : WgpuConstants.STORE_OP_DISCARD;
                    float clearDepth = att.clearValue() != null ? att.clearValue().depth() : 1.0F;
                    if (isSubRegion && att.clearValue() != null) {
                        needSubRegionDepthClear = true;
                        subDepth = clearDepth;
                        anySubRegion = true;
                        if (passWidth <= 0) {
                            passWidth = viewW;
                        }
                        if (passHeight <= 0) {
                            passHeight = viewH;
                        }
                    }
                    boolean hasStencil = att.textureView().texture().getFormat().hasStencilAspect();
                    depthDesc = new WgpuNative.DepthAttachmentDesc(wgpuView.nativeHandle(), depthLoadOp, depthStoreOp, clearDepth, hasStencil);
                }
            }

            if (!colorDescs.isEmpty() || depthDesc != null) {
                nativePass = this.device.nativeApi().beginRenderPass(encoder, colorDescs, depthDesc);
                if (!WgpuNative.isNull(nativePass) && anySubRegion && colorDescs.size() <= 1
                    && (needSubRegionColorClear || needSubRegionDepthClear)
                    && area != null && passWidth > 0 && passHeight > 0) {
                    recordSubRegionClear(
                        nativePass,
                        area,
                        passWidth,
                        passHeight,
                        colorFormat,
                        needSubRegionColorClear,
                        subR,
                        subG,
                        subB,
                        subA,
                        depthFormat,
                        needSubRegionDepthClear,
                        subDepth
                    );
                }
            }
        }
        this.activeRenderPass = new WgpuRenderPass(this.device, descriptor, nativePass);
        return this.activeRenderPass;
    }

    private void recordSubRegionClear(
        final MemorySegment nativePass,
        final com.mojang.renderpearl.api.commands.RenderPass.RenderArea area,
        final int passWidth,
        final int passHeight,
        final int colorFormat,
        final boolean clearColor,
        final float r,
        final float g,
        final float b,
        final float a,
        final int depthFormat,
        final boolean clearDepth,
        final float depth
    ) {
        // RenderArea uses OpenGL bottom-left origin; WebGPU scissor uses top-left origin.
        int cx = Math.max(0, area.x());
        int cy = Math.max(0, passHeight - (area.y() + area.height()));
        int cw = Math.min(area.width(), Math.max(0, passWidth - cx));
        int ch = Math.min(area.height(), Math.max(0, passHeight - cy));
        if (cw <= 0 || ch <= 0) {
            return;
        }
        SubRegionClearKey key = new SubRegionClearKey(
            colorFormat,
            clearColor,
            clearColor ? Float.floatToRawIntBits(r) : 0,
            clearColor ? Float.floatToRawIntBits(g) : 0,
            clearColor ? Float.floatToRawIntBits(b) : 0,
            clearColor ? Float.floatToRawIntBits(a) : 0,
            depthFormat,
            clearDepth,
            clearDepth ? Float.floatToRawIntBits(depth) : 0
        );
        MemorySegment pipeline = getOrCreateSubRegionClearPipeline(key, r, g, b, a, depth);
        if (WgpuNative.isNull(pipeline)) {
            return;
        }
        WgpuNative api = this.device.nativeApi();
        api.renderPassSetViewport(nativePass, 0.0F, 0.0F, (float) passWidth, (float) passHeight, 0.0F, 1.0F);
        api.renderPassSetScissorRect(nativePass, cx, cy, cw, ch);
        api.renderPassSetPipeline(nativePass, pipeline);
        api.renderPassDraw(nativePass, 3, 1, 0, 0);
        api.renderPassSetScissorRect(nativePass, 0, 0, passWidth, passHeight);
    }

    private MemorySegment getOrCreateSubRegionClearPipeline(
        final SubRegionClearKey key,
        final float r,
        final float g,
        final float b,
        final float a,
        final float depth
    ) {
        MemorySegment existing = this.subRegionClearPipelines.get(key);
        if (existing != null) {
            return existing;
        }
        WgpuNative api = this.device.nativeApi();
        boolean hasColor = key.colorFormat() != WgpuConstants.TEXTURE_FORMAT_UNDEFINED;
        boolean hasDepth = key.depthFormat() != WgpuConstants.TEXTURE_FORMAT_UNDEFINED;
        StringBuilder wgsl = new StringBuilder();
        wgsl.append("@vertex\n")
            .append("fn vs_main(@builtin(vertex_index) idx: u32) -> @builtin(position) vec4<f32> {\n")
            .append("    var pos = array<vec2<f32>, 3>(\n")
            .append("        vec2<f32>(-1.0, -1.0),\n")
            .append("        vec2<f32>( 3.0, -1.0),\n")
            .append("        vec2<f32>(-1.0,  3.0)\n")
            .append("    );\n")
            .append("    return vec4<f32>(pos[idx], 0.0, 1.0);\n")
            .append("}\n");
        if (hasColor && key.clearDepth()) {
            wgsl.append("struct FsOut {\n")
                .append("    @location(0) color: vec4<f32>,\n")
                .append("    @builtin(frag_depth) depth: f32,\n")
                .append("};\n")
                .append("@fragment\n")
                .append("fn fs_main() -> FsOut {\n")
                .append(String.format(Locale.ROOT, "    return FsOut(vec4<f32>(%.9f, %.9f, %.9f, %.9f), %.9f);\n", r, g, b, a, depth))
                .append("}\n");
        } else if (hasColor) {
            wgsl.append("@fragment\n")
                .append("fn fs_main() -> @location(0) vec4<f32> {\n")
                .append(String.format(Locale.ROOT, "    return vec4<f32>(%.9f, %.9f, %.9f, %.9f);\n", r, g, b, a))
                .append("}\n");
        } else if (key.clearDepth()) {
            wgsl.append("@fragment\n")
                .append("fn fs_main() -> @builtin(frag_depth) f32 {\n")
                .append(String.format(Locale.ROOT, "    return %.9f;\n", depth))
                .append("}\n");
        }

        MemorySegment shader = api.createShaderModuleWGSL(this.device.nativeDevice(), wgsl.toString());
        if (WgpuNative.isNull(shader)) {
            this.subRegionClearPipelines.put(key, MemorySegment.NULL);
            return MemorySegment.NULL;
        }
        List<WgpuNative.ColorTargetDesc> colorTargets = hasColor
            ? List.of(new WgpuNative.ColorTargetDesc(
                key.colorFormat(),
                null,
                key.clearColor() ? WgpuConstants.COLOR_WRITE_MASK_ALL : WgpuConstants.COLOR_WRITE_MASK_NONE
            ))
            : List.of();
        WgpuNative.DepthStencilDesc depthStencil = hasDepth
            ? new WgpuNative.DepthStencilDesc(
                key.depthFormat(),
                key.clearDepth(),
                WgpuConstants.COMPARE_ALWAYS,
                0,
                0.0F
            )
            : null;
        MemorySegment pipeline = api.createRenderPipeline(
            this.device.nativeDevice(),
            shader,
            shader,
            "vs_main",
            "fs_main",
            List.of(),
            WgpuConstants.PRIMITIVE_TRIANGLE_LIST,
            WgpuConstants.FRONT_FACE_CCW,
            WgpuConstants.CULL_MODE_NONE,
            colorTargets,
            depthStencil,
            MemorySegment.NULL
        );
        api.shaderModuleRelease(shader);
        MemorySegment result = WgpuNative.isNull(pipeline) ? MemorySegment.NULL : pipeline;
        this.subRegionClearPipelines.put(key, result);
        return result;
    }

    @Override
    public void submitRenderPass() {
        if (this.activeRenderPass != null) {
            this.activeRenderPass.endNativePass();
            this.activeRenderPass = null;
        }
    }

        @Override
    public void clearColorTexture(final GpuTexture colorTexture, final Vector4fc clearColor) {
        clear(colorTexture, clearColor, null, 1.0);
    }

    @Override
    public void clearColorAndDepthTextures(final GpuTexture colorTexture, final Vector4fc clearColor, final GpuTexture depthTexture, final double clearDepth) {
        clear(colorTexture, clearColor, depthTexture, clearDepth);
    }

    @Override
    public void clearDepthTexture(final GpuTexture depthTexture, final double clearDepth) {
        clear(null, null, depthTexture, clearDepth);
    }

    private void clear(final GpuTexture color, final Vector4fc clearColor, final GpuTexture depth, final double clearDepth) {
        submitRenderPass();
        MemorySegment encoder = ensureEncoder();
        if (WgpuNative.isNull(encoder)) {
            return;
        }
        var colorView = color != null && (color.usage() & GpuTexture.USAGE_RENDER_ATTACHMENT) != 0
            ? (WgpuTextureView) this.device.createTextureView(color, 0, 1) : null;
        var depthView = depth != null && (depth.usage() & GpuTexture.USAGE_RENDER_ATTACHMENT) != 0
            ? (WgpuTextureView) this.device.createTextureView(depth, 0, 1) : null;

        List<WgpuNative.ColorAttachmentDesc> colors = new ArrayList<>();
        if (colorView != null && !WgpuNative.isNull(colorView.nativeHandle())) {
            colors.add(new WgpuNative.ColorAttachmentDesc(colorView.nativeHandle(), WgpuConstants.LOAD_OP_CLEAR,
                WgpuConstants.STORE_OP_STORE, clearColor.x(), clearColor.y(), clearColor.z(), clearColor.w()));
        }
        WgpuNative.DepthAttachmentDesc depthDesc = null;
        if (depthView != null && !WgpuNative.isNull(depthView.nativeHandle())) {
            depthDesc = new WgpuNative.DepthAttachmentDesc(depthView.nativeHandle(), WgpuConstants.LOAD_OP_CLEAR,
                WgpuConstants.STORE_OP_STORE, (float) clearDepth, depth.getFormat().hasStencilAspect());
        }
        if (!colors.isEmpty() || depthDesc != null) {
            WgpuNative api = this.device.nativeApi();
            MemorySegment pass = api.beginRenderPass(encoder, colors, depthDesc);
            if (!WgpuNative.isNull(pass)) {
                api.renderPassEncoderEnd(pass);
                api.renderPassEncoderRelease(pass);
            }
        }
        if (colorView != null) {
            colorView.close();
        }
        if (depthView != null) {
            depthView.close();
        }
    }

    @Override
    public void clearStencilTexture(final GpuTexture stencilTexture, final byte clearStencil) {
    }

    @Override
    public void writeToBuffer(final GpuBufferSlice destination, final ByteBuffer data) {
        if (destination.buffer() instanceof WgpuBuffer wgpuBuffer && !wgpuBuffer.isClosed()) {
            ByteBuffer dst = wgpuBuffer.backingStorage().duplicate();
            dst.position((int) destination.offset());
            ByteBuffer src = data.duplicate();
            int len = (int) Math.min(src.remaining(), destination.length());
            src.limit(src.position() + len);
            dst.put(src.duplicate());
            this.device.uploadBufferSlice(wgpuBuffer.nativeHandle(), destination.offset(), src);
        }
    }

    @Override
    public void copyToBuffer(final GpuBufferSlice source, final GpuBufferSlice target) {
        if (source.buffer() instanceof WgpuBuffer srcBuf && target.buffer() instanceof WgpuBuffer dstBuf) {
            ByteBuffer src = srcBuf.backingStorage().duplicate();
            int len = (int) Math.min(source.length(), target.length());
            src.limit((int) source.offset() + len);
            src.position((int) source.offset());
            ByteBuffer dst = dstBuf.backingStorage().duplicate();
            dst.position((int) target.offset());
            dst.put(src);

            ByteBuffer upload = dstBuf.backingStorage().duplicate();
            upload.limit((int) target.offset() + len);
            upload.position((int) target.offset());
            this.device.uploadBufferSlice(dstBuf.nativeHandle(), target.offset(), upload);
        }
    }

    @Override
    public void writeToTexture(
        final GpuTexture destination,
        final ByteBuffer source,
        final int mipLevel,
        final int depthOrLayer,
        final int destX,
        final int destY,
        final int width,
        final int height
    ) {
        if (destination instanceof WgpuTexture wgpuTexture && !wgpuTexture.isClosed()) {
            this.device.uploadTextureSlice(wgpuTexture, source, mipLevel, depthOrLayer, destX, destY, width, height);
        }
    }

    @Override
    public void copyBufferToTexture(
        final GpuBufferSlice source,
        final int sourceX,
        final int sourceY,
        final int sourceWidth,
        final int sourceHeight,
        final GpuTexture destination,
        final int destinationX,
        final int destinationY,
        final int copyWidth,
        final int copyHeight,
        final int mipLevel,
        final int arrayLayer
    ) {
        if (!(source.buffer() instanceof WgpuBuffer srcBuf) || srcBuf.isClosed()
            || !(destination instanceof WgpuTexture dstTex) || dstTex.isClosed()
            || copyWidth <= 0 || copyHeight <= 0 || sourceWidth <= 0 || sourceHeight <= 0) {
            return;
        }
        int blockSize = Math.max(1, dstTex.getFormat().blockSize());
        int srcRowBytes = sourceWidth * blockSize;
        int copyRowBytes = copyWidth * blockSize;
        long totalCopyBytes = (long) copyRowBytes * copyHeight;
        if (totalCopyBytes <= 0L || totalCopyBytes > Integer.MAX_VALUE) {
            return;
        }

        ByteBuffer backing = srcBuf.backingStorage().duplicate();
        long srcBase = source.offset();
        if (sourceX == 0 && copyWidth == sourceWidth) {
            long start = srcBase + (long) sourceY * srcRowBytes;
            if (start < 0L || start + totalCopyBytes > backing.capacity()) {
                return;
            }
            backing.limit((int) (start + totalCopyBytes));
            backing.position((int) start);
            this.device.uploadTextureSlice(dstTex, backing, mipLevel, arrayLayer, destinationX, destinationY, copyWidth, copyHeight);
            return;
        }
        ByteBuffer packed = ByteBuffer.allocateDirect((int) totalCopyBytes);
        for (int row = 0; row < copyHeight; row++) {
            long rowOffset = srcBase + (long) (sourceY + row) * srcRowBytes + (long) sourceX * blockSize;
            if (rowOffset < 0L || rowOffset + copyRowBytes > backing.capacity()) {
                return;
            }
            backing.limit((int) (rowOffset + copyRowBytes));
            backing.position((int) rowOffset);
            packed.put(backing);
        }
        packed.flip();
        this.device.uploadTextureSlice(dstTex, packed, mipLevel, arrayLayer, destinationX, destinationY, copyWidth, copyHeight);
    }

    @Override
    public void copyTextureToBuffer(
        final GpuTexture source,
        final GpuBuffer destination,
        final long offset,
        final int mipLevel,
        final int x,
        final int y,
        final int width,
        final int height
    ) {
    }

    @Override
    public void copyTextureToTexture(
        final GpuTexture source,
        final GpuTexture destination,
        final int mipLevel,
        final int destX,
        final int destY,
        final int sourceX,
        final int sourceY,
        final int width,
        final int height
    ) {
    }

    @Override
    public GpuFence createFence() {
        return new WgpuFence(true);
    }

    @Override
    public void writeTimestamp(final GpuQueryPool pool, final int index) {
        if (pool instanceof WgpuQueryPool wgpuPool) {
            wgpuPool.recordTimestamp(index, System.nanoTime());
        }
    }
}