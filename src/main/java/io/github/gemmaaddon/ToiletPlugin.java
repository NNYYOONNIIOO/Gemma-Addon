package io.github.gemmaaddon;

import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaPlugin;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import darktire.gemma.api.tooltip.TooltipContent;
import net.minecraft.util.ResourceLocation;
import java.util.UUID;

@GemmaPlugin("toilet_logistics")
public final class ToiletPlugin implements IGemmaPlugin {
    private static final String GROUP = "toilet_logistics";
    private static final String TILE = "dungpipeaddon.tile.ToiletTileEntity";
    private static final ResourceLocation DATA = Hud.id(GROUP + "/pair");

    @Override public void register(IGemmaCommonRegistrar registrar) {
        Hud.options(registrar, GROUP, "pair");
        Hud.collectTiles(registrar, DATA, (ctx, tile, n) -> {
            Object id = ReadAccess.call(tile, "getPairId");
            if (!(id instanceof UUID)) return;
            Object pretty = ReadAccess.call(ReadAccess.type("dungpipeaddon.binding.ToiletBinding"), "formatPairId", id);
            n.setString("id", pretty instanceof String ? (String)pretty : id.toString());
            Object pairs = ReadAccess.call(ReadAccess.type("dungpipeaddon.data.ToiletPairData"), "get", ctx.getWorld());
            Hud.put(n, "found", ReadAccess.call(pairs, "hasOther", ctx.getWorld(), tile.getPos(), id));
        }, ReadAccess.types(TILE));
    }

    @Override public void registerClient(IGemmaClientRegistrar registrar) {
        Hud.show(registrar, GROUP, "pair", DATA, 128, (n, t) -> {
            if (!n.hasKey("id")) return;
            t.addLine(TooltipContent.text(Hud.lang("top.toilet_logistics.toilet.pair_id", n.getString("id")), Role.TITLE));
            if (n.hasKey("found", 99)) t.addLine(TooltipContent.text(Hud.lang("top.toilet_logistics.toilet.target_" +
                    (n.getBoolean("found") ? "found" : "missing")), n.getBoolean("found") ? Role.SUCCESS : Role.WARNING));
        }, ReadAccess.types(TILE));
    }
}
