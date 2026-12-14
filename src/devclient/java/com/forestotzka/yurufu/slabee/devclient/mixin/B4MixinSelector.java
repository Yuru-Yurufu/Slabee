package com.forestotzka.yurufu.slabee.devclient.mixin;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/** Keep high-frequency probes out of unrelated B4 runs and scene captures. */
public final class B4MixinSelector implements IMixinConfigPlugin {
    public boolean shouldApplyMixin(String target, String mixin) {
        String name = mixin.substring(mixin.lastIndexOf('.') + 1);
        if (name.startsWith("Burst")) return enabled("burst");
        if (name.startsWith("Sponge")) return enabled("sponge");
        return true;
    }
    private static boolean enabled(String scenario) {
        return Boolean.getBoolean("slabee.b4") && scenario.equals(System.getenv("SLABEE_B4_SCENARIO"));
    }
    public void onLoad(String pkg) {}
    public String getRefMapperConfig() { return null; }
    public void acceptTargets(Set<String> mine, Set<String> others) {}
    public List<String> getMixins() { return null; }
    public void preApply(String target, ClassNode node, String name, IMixinInfo info) {}
    public void postApply(String target, ClassNode node, String name, IMixinInfo info) {}
}
