package io.github.gemmaaddon;

import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaDisplayProvider;
import darktire.gemma.api.IGemmaPlugin;
import darktire.gemma.api.TargetContext;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import mythicbotany.pylon.TileAlfsteelPylon;
import mythicbotany.recipe.YggdrasilBranchRecipe;
import mythicbotany.rune.TileCentralRuneHolder;
import mythicbotany.rune.TileRuneHolder;
import mythicbotany.tile.ManaTileEntity;
import mythicbotany.tile.TileManaCollector;
import mythicbotany.tile.TileManaInfuser;
import mythicbotany.tile.TileYggdrasilBranch;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import vazkii.botania.common.block.ModBlocks;

@GemmaPlugin("mythicbotany")
public final class MythicBotanyPlugin implements IGemmaPlugin {
    private static final String GROUP = "mythicbotany";
    private static final ResourceLocation RUNE = Hud.id(GROUP + "/rune");
    private static final ResourceLocation MASTER = Hud.id(GROUP + "/master");
    private static final ResourceLocation INFUSER = Hud.id(GROUP + "/infuser");
    private static final ResourceLocation MANA = Hud.id(GROUP + "/mana");

    @Override
    public void register(IGemmaCommonRegistrar registrar) {
        Hud.options(registrar, GROUP, "rune_item", "rune_positions", "ritual_preview",
                "infuser_progress", "infuser_platform", "infuser_spark", "ritual_progress", "collector_mana", "branch_mana", "branch_progress", "crystal_mana");
        Hud.collect(registrar, RUNE, TileRuneHolder.class, (context, tile, data) -> {
            writeStack(data, "item", tile.getRune());
            NBTTagList centers = new NBTTagList();
            int count = 0;
            for (BlockPos center : RitualPreview.centersOf(context.getWorld(), tile.getPos())) {
                if (++count > 24) continue;
                NBTTagCompound position = new NBTTagCompound();
                position.setLong("center", center.toLong());
                centers.appendTag(position);
            }
            data.setTag("centers", centers);
            data.setInteger("remaining", Math.max(0, count - centers.tagCount()));
            data.setLong("position", tile.getPos().toLong());
        });
        Hud.collect(registrar, MASTER, TileCentralRuneHolder.class, (context, tile, data) -> {
            writeStack(data, "item", tile.getDisplayStack());
            RitualPreview.writePreview(context.getWorld(), tile, data);
        });
        Hud.collect(registrar, INFUSER, TileManaInfuser.class, MythicBotanyPlugin::readInfuser);
        Hud.collect(registrar, MANA, ManaTileEntity.class, (context, tile, data) -> {
            if (!(tile instanceof TileManaCollector || tile instanceof TileYggdrasilBranch || tile instanceof TileAlfsteelPylon)) return;
            data.setInteger("mana", tile.getCurrentMana());
            data.setInteger("capacity", tile.getMaxMana());
            if (tile instanceof TileYggdrasilBranch) {
                TileYggdrasilBranch branch = (TileYggdrasilBranch) tile;
                ItemStack horn = branch.getHorn();
                YggdrasilBranchRecipe recipe = YggdrasilBranchRecipe.find(horn);
                if (!horn.isEmpty() && recipe != null) {
                    writeStack(data, "input", horn);
                    data.setInteger("progress", branch.getProgress());
                    data.setInteger("total", branch.getProgressRequired());
                }
            }
        });
    }

    @Override
    public void registerClient(IGemmaClientRegistrar registrar) {
        for (ResourceLocation source : new ResourceLocation[]{RUNE, MASTER}) {
            Class<?> type = source == RUNE ? TileRuneHolder.class : TileCentralRuneHolder.class;
            // Both targets use the same setting and separate provider IDs.
            registrar.registerDisplayProvider(IGemmaDisplayProvider.builder(
                            Hud.id(GROUP + "/" + (source == RUNE ? "holder_item" : "master_item")))
                    .enableKey(Hud.option(GROUP, "rune_item")).priority(100)
                    .tooltip((context, display, tooltip) -> {
                        NBTTagCompound data = Hud.data(display, source);
                        if (data != null) Hud.addStack(tooltip, "ritual.item", stack(data, "item"));
                    }).build(), type);
        }
        Hud.show(registrar, GROUP, "ritual_preview", MASTER, 101, (data, tooltip) -> {
            NBTTagList outputs = data.getTagList("outputs", 10);
            for (int i = 0; i < outputs.tagCount(); i++)
                Hud.addStack(tooltip, "ritual.output", new ItemStack(outputs.getCompoundTagAt(i)));
        }, TileCentralRuneHolder.class);
        Hud.show(registrar, GROUP, "ritual_progress", MASTER, 102, (data, tooltip) -> {
            int total = data.getInteger("ritualTotal");
            if (total > 0) tooltip.addLine(Hud.slot("ritual_progress", "ritual.progress", "tick", 0xFF49BC74,
                    data.getInteger("ritualProgress"), total));
        }, TileCentralRuneHolder.class);
        Hud.show(registrar, GROUP, "rune_positions", RUNE, 101, (data, tooltip) -> {
            BlockPos target = BlockPos.fromLong(data.getLong("position"));
            NBTTagList centers = data.getTagList("centers", 10);
            for (int i = 0; i < centers.tagCount(); i++) {
                BlockPos center = BlockPos.fromLong(centers.getCompoundTagAt(i).getLong("center"));
                tooltip.addLine(Hud.text("ritual.position", Role.INFO,
                        center.getX(), center.getY(), center.getZ(), target.getX() - center.getX(), target.getZ() - center.getZ()));
            }
            if (data.getInteger("remaining") > 0)
                tooltip.addLine(Hud.text("ritual.more_centers", Role.INFO, data.getInteger("remaining")));
        }, TileRuneHolder.class);

        Hud.show(registrar, GROUP, "infuser_platform", INFUSER, 100, (data, tooltip) -> {
            if (!data.hasKey("platform", 99)) return;
            Hud.platform(tooltip, data.getBoolean("platform"));
        }, TileManaInfuser.class);
        Hud.show(registrar, GROUP, "infuser_spark", INFUSER, 101, (data, tooltip) -> {
            if (data.hasKey("spark", 99)) Hud.spark(tooltip, data.getBoolean("spark"));
        }, TileManaInfuser.class);
        Hud.show(registrar, GROUP, "infuser_progress", INFUSER, 200, (data, tooltip) -> {
            int cost = data.getInteger("capacity");
            if (cost > 0) tooltip.addLine(Hud.manaTask("infuser.crafting_mana", data.getInteger("mana"), cost));
        }, TileManaInfuser.class);
        showMana(registrar, "collector_mana", MANA, TileManaCollector.class);
        showMana(registrar, "branch_mana", MANA, TileYggdrasilBranch.class);
        showMana(registrar, "crystal_mana", MANA, TileAlfsteelPylon.class);
        Hud.show(registrar, GROUP, "branch_progress", MANA, 201, (data, tooltip) -> {
            int total = data.getInteger("total");
            if (total > 0) {
                Hud.addStack(tooltip, "branch.input", stack(data, "input"));
                tooltip.addLine(Hud.progress(data.getInteger("progress"), total));
            }
        }, TileYggdrasilBranch.class);
    }

    private static void showMana(IGemmaClientRegistrar registrar, String option, ResourceLocation source, Class<?> type) {
        Hud.show(registrar, GROUP, option, source, 200, (data, tooltip) -> {
            int capacity = data.getInteger("capacity");
            if (capacity > 0) tooltip.addLine(Hud.mana(data.getInteger("mana"), capacity));
        }, type);
    }

    private static void readInfuser(TargetContext context, TileManaInfuser tile, NBTTagCompound data) {
        // Legacy 1.0.6 publishes both values in its ordinary tile sync tag.
        NBTTagCompound snapshot = tile.getUpdateTag();
        data.setInteger("mana", tile.getCurrentMana());
        data.setBoolean("spark", tile.getAttachedSpark() != null);
        data.setInteger("capacity", snapshot.getInteger("ManaRequirement"));
        boolean valid = true;
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                BlockPos part = tile.getPos().add(x, -1, z);
                if (!context.getWorld().isBlockLoaded(part)) return;
                Block expected = Math.abs(x) + Math.abs(z) == 1 ? Blocks.GOLD_BLOCK : ModBlocks.shimmerrock;
                valid &= context.getWorld().getBlockState(part).getBlock() == expected;
            }
        }
        data.setBoolean("platform", valid);
    }

    static void writeStack(NBTTagCompound data, String key, ItemStack stack) {
        if (!stack.isEmpty()) data.setTag(key, stack.writeToNBT(new NBTTagCompound()));
    }

    private static ItemStack stack(NBTTagCompound data, String key) {
        return data.hasKey(key, 10) ? new ItemStack(data.getCompoundTag(key)) : ItemStack.EMPTY;
    }
}
