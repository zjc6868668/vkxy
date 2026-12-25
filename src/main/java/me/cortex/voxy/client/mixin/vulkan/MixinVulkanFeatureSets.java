package me.cortex.voxy.client.mixin.vulkan;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.HashSet;
import java.util.Set;

import static org.lwjgl.vulkan.KHRPushDescriptor.VK_KHR_PUSH_DESCRIPTOR_EXTENSION_NAME;

@Mixin(VulkanFeatureSets.class)
public class MixinVulkanFeatureSets {
    @ModifyReturnValue(method = "optionalFeatureSets", at = @At("RETURN"))
    private static Set<FeatureSet> voxy$requestNativeFeatures(Set<FeatureSet> vanilla) {
        var requested = new HashSet<>(vanilla);
        requested.add(new FeatureSet("VKXY push descriptors",
                Set.of(VK_KHR_PUSH_DESCRIPTOR_EXTENSION_NAME), Set.of()));
        return requested;
    }
}
