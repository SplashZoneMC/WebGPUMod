package mod.webgpu.client.backend;

import net.minecraft.client.PreferredGraphicsApi;
import org.jspecify.annotations.Nullable;

/**
 * Holds the dynamically injected PreferredGraphicsApi.WEBGPU enum constant.
 */
public final class PreferredGraphicsApiAccess {
    private static @Nullable PreferredGraphicsApi webgpuValue;

    private PreferredGraphicsApiAccess() {
    }

    public static void setWebGpu(final PreferredGraphicsApi value) {
        webgpuValue = value;
    }

    public static @Nullable PreferredGraphicsApi getWebGpu() {
        return webgpuValue;
    }

    public static boolean isWebGpu(final @Nullable PreferredGraphicsApi api) {
        return api != null && api == webgpuValue;
    }
}
