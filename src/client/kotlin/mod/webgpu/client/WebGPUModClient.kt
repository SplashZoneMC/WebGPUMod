package mod.webgpu.client

import mod.webgpu.client.nativeapi.WgpuNativeLoader
import net.fabricmc.api.ClientModInitializer
import org.slf4j.LoggerFactory

object WebGPUModClient : ClientModInitializer {
	private val LOGGER = LoggerFactory.getLogger("WebGPUMod")

	override fun onInitializeClient() {
		val bundled = WgpuNativeLoader.isBundledForCurrentPlatform()
		LOGGER.info("WebGPUMod initialized for Minecraft 26.4 (preferredGraphicsApi 'webgpu' registered, native bundled={})", bundled)
	}
}
