package mod.webgpu.client.mixin;

import mod.webgpu.client.gui.WebGpuVideoSettingsScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Gui.class)
public abstract class GuiSetScreenMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    private @Nullable Screen screen;

    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private @Nullable Screen webgpu$replaceVideoSettingsScreen(final @Nullable Screen newScreen) {
        if (newScreen != null && newScreen.getClass() == VideoSettingsScreen.class) {
            if (WebGpuVideoSettingsScreen.consumeVanillaBypass()) {
                return newScreen;
            }
            return new WebGpuVideoSettingsScreen(this.screen, this.minecraft, this.minecraft.options);
        }
        return newScreen;
    }
}
