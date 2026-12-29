package mod.webgpu.client.mixin;

import com.mojang.renderpearl.api.device.GpuBackend;
import com.mojang.renderpearl.backend.opengl.GlBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanBackend;
import com.mojang.serialization.Codec;
import java.util.Arrays;
import mod.webgpu.client.backend.PreferredGraphicsApiAccess;
import mod.webgpu.client.backend.WgpuBackend;
import net.minecraft.client.PreferredGraphicsApi;
import net.minecraft.util.StringRepresentable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Adds the WEBGPU ("webgpu") constant to PreferredGraphicsApi, rebuilds CODEC so it
 * persists in options.txt, and routes it to WgpuBackend (with Vulkan and OpenGL as fallbacks).
 */
@Mixin(PreferredGraphicsApi.class)
public abstract class PreferredGraphicsApiMixin {
    @Shadow
    @Final
    @Mutable
    private static PreferredGraphicsApi[] $VALUES;

    @Shadow
    @Final
    @Mutable
    public static Codec<PreferredGraphicsApi> CODEC;

    @Invoker("<init>")
    private static PreferredGraphicsApi webgpumod$invokeInit(
        final String enumName,
        final int ordinal,
        final String serializedName,
        final String key
    ) {
        throw new AssertionError();
    }

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void webgpumod$addWebGpuValue(final CallbackInfo ci) {
        PreferredGraphicsApi[] existing = $VALUES;
        for (PreferredGraphicsApi api : existing) {
            if ("webgpu".equals(api.getSerializedName())) {
                PreferredGraphicsApiAccess.setWebGpu(api);
                return;
            }
        }
        PreferredGraphicsApi webgpu = webgpumod$invokeInit("WEBGPU", existing.length, "webgpu", "options.graphicsApi.webgpu");
        PreferredGraphicsApi[] expanded = Arrays.copyOf(existing, existing.length + 1);
        expanded[existing.length] = webgpu;
        $VALUES = expanded;
        CODEC = StringRepresentable.fromEnum(PreferredGraphicsApi::values);
        PreferredGraphicsApiAccess.setWebGpu(webgpu);
    }

    @Inject(method = "getBackendsToTry", at = @At("HEAD"), cancellable = true)
    private void webgpumod$handleWebGpuBackend(final CallbackInfoReturnable<GpuBackend[]> cir) {
        PreferredGraphicsApi self = (PreferredGraphicsApi) (Object) this;
        if (PreferredGraphicsApiAccess.isWebGpu(self)) {
            cir.setReturnValue(new GpuBackend[]{new WgpuBackend(), new VulkanBackend(), new GlBackend()});
        }
    }
}
