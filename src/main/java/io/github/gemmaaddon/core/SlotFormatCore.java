package io.github.gemmaaddon.core;

import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;

import java.util.Map;

/** Bridge to the native slot renderer and native config entry in Gemma 2.0.0. */
@IFMLLoadingPlugin.Name("GemmaAddonSlotFormat")
@IFMLLoadingPlugin.MCVersion("1.12.2")
@IFMLLoadingPlugin.SortingIndex(1100)
@IFMLLoadingPlugin.TransformerExclusions("io.github.gemmaaddon.core.")
public final class SlotFormatCore implements IFMLLoadingPlugin {
    @Override public String[] getASMTransformerClass() { return new String[]{SlotFormatTransformer.class.getName()}; }
    @Override public String getModContainerClass() { return null; }
    @Override public String getSetupClass() { return null; }
    @Override public void injectData(Map<String, Object> data) { }
    @Override public String getAccessTransformerClass() { return null; }
}
