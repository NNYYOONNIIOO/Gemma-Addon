package io.github.gemmaaddon;

import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaPlugin;
import darktire.gemma.api.storage.StorageSlotType;
import darktire.gemma.api.tooltip.TextureRegion;
import net.minecraft.util.ResourceLocation;
import thaumcraft.api.aspects.Aspect;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

@GemmaPlugin("thaumcraft")
public final class ThaumcraftPlugin implements IGemmaPlugin {
    static final String GROUP = "thaumcraft";
    static final String SCANNED_ASPECTS = "scanned_aspects";
    private final Map<ResourceLocation, Aspect> essentiaTypes = new HashMap<>();

    @Override
    public void register(IGemmaCommonRegistrar registrar) {
        Hud.options(registrar, GROUP, SCANNED_ASPECTS);
        for (Aspect aspect : Aspect.aspects.values()) {
            if (aspect.getImage() == null) continue;
            String tag = encode(aspect.getTag());
            essentiaTypes.put(new ResourceLocation("thaumcraft", "essentia/" + tag), aspect);
            registrar.registerStorageSlotType(StorageSlotType.of(tintedSlot(aspect))
                    .label("tc.aspect." + aspect.getTag())
                    .color(aspect.getColor() | 0xFF000000).icon(tintedIcon(aspect), 12));
        }
    }

    @Override
    public void registerClient(IGemmaClientRegistrar registrar) {
        ThaumcraftClient.register(registrar, essentiaTypes);
    }

    static ResourceLocation tintedSlot(Aspect aspect) {
        return Hud.id("thaumcraft/essentia/" + encode(aspect.getTag()));
    }

    static TextureRegion tintedIcon(Aspect aspect) {
        return new TextureRegion(Hud.id("textures/aspect_tint/" + encode(aspect.getTag()) + ".png"),
                0, 0, 32, 32, 32, 32);
    }

    private static String encode(String tag) {
        char[] hex = "0123456789abcdef".toCharArray();
        StringBuilder result = new StringBuilder();
        for (byte value : tag.getBytes(StandardCharsets.UTF_8)) {
            result.append(hex[(value >>> 4) & 15]).append(hex[value & 15]);
        }
        return result.toString();
    }
}
