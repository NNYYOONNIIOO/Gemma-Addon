package io.github.gemmaaddon;

import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaPlugin;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.TextComponentString;

@GemmaPlugin("deepmoblearning")
public final class DeepMobPlugin implements IGemmaPlugin {
    private static final String GROUP = "deepmoblearning";
    private static final String EVOLUTION = "mustapelto.deepmoblearning.common.", LEGACY = "xt9.deepmoblearning.common.";
    private static final ResourceLocation DATA = Hud.id("deepmoblearning/machine");
    private Class<?>[] targets;

    @Override public void register(IGemmaCommonRegistrar registrar) {
        targets = ReadAccess.types(EVOLUTION + "tiles.TileEntityMachine", LEGACY + "tiles.TileEntitySimulationChamber",
                LEGACY + "tiles.TileEntityExtractionChamber");
        Hud.options(registrar, GROUP, "selected_output", "redstone", "model_tier");
        Hud.collectTiles(registrar, DATA, (ctx, tile, data) -> {
            MekanismPlugin.enumTag(data, "redstone", ReadAccess.call(tile, "getRedstoneMode"));
            Object result = ReadAccess.call(tile, "getOutputItem");
            if (!(result instanceof ItemStack) && ReadAccess.is(tile, LEGACY + "tiles.TileEntityExtractionChamber"))
                result = ReadAccess.get(tile, "resultingItem");
            if (result instanceof ItemStack && !((ItemStack)result).isEmpty()) {
                NBTTagList contents = new NBTTagList();
                Hud.stack(contents, (ItemStack)result);
                data.setTag("selected", contents);
            }
            Object model = ReadAccess.call(tile, "getDataModel");
            if (model instanceof ItemStack && !((ItemStack)model).isEmpty()) {
                Object rank = ReadAccess.call(ReadAccess.type(EVOLUTION + "util.DataModelHelper"), "getTierDisplayNameFormatted", model);
                if (!(rank instanceof String)) rank = ReadAccess.call(ReadAccess.type(LEGACY + "util.DataModel"), "getTierName", model, false);
                Hud.put(data, "tier", rank);
            }
        }, targets);
    }

    @Override public void registerClient(IGemmaClientRegistrar registrar) {
        Hud.show(registrar, GROUP, "selected_output", DATA, 99, (n, t) -> Hud.stacks(t, n, "selected", "dml.output", false), targets);
        Hud.show(registrar, GROUP, "redstone", DATA, 100, (n, t) -> {
            if (n.hasKey("redstone")) Hud.row(t, "common.redstone", Hud.tr("dml.redstone." + n.getString("redstone")));
        }, targets);
        Hud.show(registrar, GROUP, "model_tier", DATA, 101, (n, t) -> {
            if (n.hasKey("tier")) Hud.row(t, "dml.tier", new TextComponentString(n.getString("tier")));
        }, targets);
    }
}
