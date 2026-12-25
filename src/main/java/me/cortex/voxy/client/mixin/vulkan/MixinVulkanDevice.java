package me.cortex.voxy.client.mixin.vulkan;

import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import me.cortex.voxy.client.core.vulkan.bridge.VulkanBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(VulkanDevice.class)
public abstract class MixinVulkanDevice {
    // The bridge owns the transient pools and fences. They must not outlive the device.
    @Inject(method = "close()V", at = @At("HEAD"))
    private void voxy$releaseTransientResources(CallbackInfo ci) {
        if (VulkanBridge.isAvailable()) {
            var bridge = VulkanBridge.instance();
            if (bridge.getVulkanDevice() == (Object) this) bridge.destroy();
        }
    }
}
