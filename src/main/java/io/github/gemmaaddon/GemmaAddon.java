package io.github.gemmaaddon;

import net.minecraftforge.fml.common.Mod;

@Mod(modid = GemmaAddon.MOD_ID, name = "Gemma Addon", version = GemmaAddon.VERSION,
        acceptedMinecraftVersions = "[1.12.2]", acceptableRemoteVersions = "*",
        dependencies = "required-after:gemma@[2.0.0,2.1);after:botaniverse;after:thaumcraft;"
                + "after:mythicbotany;after:appliedenergistics2;after:environmentaltech;after:botania;after:advanced_botany;after:ae2_utilix;"
                + "after:mekanism;after:ic2;after:fluxnetworks;after:deepmoblearning;after:packaged_botania;"
                + "after:thaumicwonders;after:farmers_future_delight;after:toilet_logistics;"
                + "after:avaritia;after:denseneutroncollectors;after:randomthings;after:tiab;after:botania_applie;"
                + "after:tconstruct;after:thermalexpansion;after:nuclearcraft;after:ae2stuff;after:threng")
public final class GemmaAddon {
    public static final String MOD_ID = "gemma_addon";
    public static final String VERSION = "1.0.0";
}
