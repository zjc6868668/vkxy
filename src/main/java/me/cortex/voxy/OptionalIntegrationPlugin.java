package me.cortex.voxy;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/** Apply integration mixins exactly when their optional target mod is present. */
public final class OptionalIntegrationPlugin implements IMixinConfigPlugin {
    @Override
    public boolean shouldApplyMixin(String target, String mixin) {
        var loader = FabricLoader.getInstance();
        if (mixin.startsWith("me.cortex.voxy.client.mixin.flashback.")) return loader.isModLoaded("flashback");
        if (mixin.startsWith("me.cortex.voxy.client.mixin.nvidium.")) return loader.isModLoaded("nvidium");
        if (mixin.startsWith("me.cortex.voxy.client.mixin.iris.")) return loader.isModLoaded("iris");
        if (mixin.startsWith("me.cortex.voxy.commonImpl.mixin.chunky.")) return loader.isModLoaded("chunky");
        return true;
    }

    @Override public void onLoad(String name) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public List<String> getMixins() { return null; }
    @Override public void acceptTargets(Set<String> mine, Set<String> other) {}
    @Override public void preApply(String name, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String name, ClassNode node, String mixin, IMixinInfo info) {}
}
