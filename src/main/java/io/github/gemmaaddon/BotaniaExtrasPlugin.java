package io.github.gemmaaddon;

import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaPlugin;
import darktire.gemma.api.TargetContext;
import darktire.gemma.api.storage.StorageMode;
import darktire.gemma.api.storage.StorageChannel;
import darktire.gemma.api.storage.StorageSlotType;
import darktire.gemma.api.storage.StorageView;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import darktire.gemma.api.tooltip.IGemmaTooltip;
import darktire.gemma.api.tooltip.TooltipContent;
import darktire.gemma.api.tooltip.TooltipLayout;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import vazkii.botania.api.mana.IManaItem;
import vazkii.botania.api.mana.spark.ISparkAttachable;
import vazkii.botania.api.mana.spark.ISparkEntity;
import vazkii.botania.api.mana.spark.SparkHelper;
import vazkii.botania.api.recipe.RecipePureDaisy;
import vazkii.botania.common.block.subtile.SubTilePureDaisy;
import vazkii.botania.common.block.tile.TileCell;
import vazkii.botania.common.block.tile.TileSpecialFlower;
import vazkii.botania.common.entity.EntitySpark;
import vazkii.botania.common.item.ModItems;

import java.util.Collections;
import java.util.Locale;

@GemmaPlugin("botania")
public final class BotaniaExtrasPlugin implements IGemmaPlugin {
    private static final String GROUP = "botania", ADV = "advanced_botany", UNIVERSE = "botaniverse";
    private static final String SPARK_PREFIX = "com.aeternal.botaniverse.common.entity.sparks.EntitySpark";
    private static final String SPARK_HELPER = "com.aeternal.botaniverse.api.mana.spark.AdditionalSparkHelper";
    private static final String ADV_SPARK = "ab.common.entity.EntityAdvancedSpark";
    private static final String CHARGER = "ab.common.block.tile.TileManaCharger";
    private static final String JAR = "ab.common.block.tile.TileManaContainer";
    private static final ResourceLocation SPARK = Hud.id(GROUP + "/spark"), DAISY = Hud.id(GROUP + "/daisy"), MANA = Hud.id(ADV + "/jar");
    private static final ResourceLocation CELL = Hud.id(GROUP + "/cell"), CHARGER_DATA = Hud.id(ADV + "/charger");
    private static final ResourceLocation ITEM_MANA = Hud.id("item_mana");
    private static final int CHARGER_SLOTS = 5;
    private static final Class<?>[] UNIVERSE_SPARKS = ReadAccess.types(SPARK_PREFIX + "Nilfheim", SPARK_PREFIX + "Muspelheim",
            SPARK_PREFIX + "Alfheim", SPARK_PREFIX + "Asgard");
    private static final Class<?>[] ADV_SPARKS = ReadAccess.types(ADV_SPARK);

    @Override public void register(IGemmaCommonRegistrar registrar) {
        Hud.options(registrar, GROUP, "spark_details", "daisy_target", "cell_age");
        Hud.collect(registrar, CELL, TileCell.class, (ctx, cell, n) -> n.setInteger("age", cell.getGeneration()));
        registerCharger(registrar);
        if (UNIVERSE_SPARKS.length > 0) Hud.options(registrar, UNIVERSE, "spark_details");
        if (ADV_SPARKS.length > 0) Hud.options(registrar, ADV, "spark_details");
        if (ReadAccess.type(JAR) != null) Hud.options(registrar, ADV, "jar_mana");
        Class<?>[] types = new Class<?>[1 + UNIVERSE_SPARKS.length + ADV_SPARKS.length];
        types[0] = EntitySpark.class;
        System.arraycopy(UNIVERSE_SPARKS, 0, types, 1, UNIVERSE_SPARKS.length);
        System.arraycopy(ADV_SPARKS, 0, types, 1 + UNIVERSE_SPARKS.length, ADV_SPARKS.length);
        Hud.collectTargets(registrar, SPARK, BotaniaExtrasPlugin::readSpark, types);
        Hud.collectTargets(registrar, DAISY, (ctx, target, data) -> readDaisy(ctx, data), Block.class);
        Hud.collectTiles(registrar, MANA, (ctx, tile, data) -> {
            Hud.put(data, "mana", ReadAccess.call(tile, "getCurrentMana"));
            Hud.put(data, "max", ReadAccess.call(tile, "getMaxMana"));
        }, ReadAccess.types(JAR));
    }

    @Override public void registerClient(IGemmaClientRegistrar registrar) {
        showSpark(registrar, GROUP, EntitySpark.class);
        showSpark(registrar, UNIVERSE, UNIVERSE_SPARKS);
        showSpark(registrar, ADV, ADV_SPARKS);
        Hud.show(registrar, GROUP, "cell_age", CELL, 130, (n, tip) -> {
            if (n.hasKey("age", 99)) Hud.row(tip, "cell.age", Hud.number(n.getInteger("age")));
        }, TileCell.class);
        Class<?>[] chargers = ReadAccess.types(CHARGER);
        Hud.show(registrar, ADV, "charger_binding", CHARGER_DATA, 127, BotaniaExtrasPlugin::drawChargerBinding, chargers);
        Hud.show(registrar, ADV, "charger_slots", CHARGER_DATA, 130, BotaniaExtrasPlugin::drawChargerSlots, chargers);
        Hud.show(registrar, ADV, "jar_mana", MANA, 130, (n, t) -> {
            if (n.getLong("max") > 0) t.addLine(Hud.mana(n.getLong("mana"), n.getLong("max")));
        }, ReadAccess.types(JAR));
        Hud.show(registrar, GROUP, "daisy_target", DAISY, 130, (n, t) -> {
            if (!n.hasKey("ticks", 99)) return;
            Hud.row(t, "daisy.time", Hud.amount(n.getLong("ticks") / 20.0));
            Hud.stacks(t, n, "output", "daisy.output", false);
            if (n.getTagList("output", 10).isEmpty() && n.hasKey("outputKey")) Hud.row(t, "daisy.output_name", Hud.lang(n.getString("outputKey")));
        }, Block.class);
    }

    private static void registerCharger(IGemmaCommonRegistrar registrar) {
        Class<?> type = ReadAccess.type(CHARGER);
        if (type == null) return;
        Hud.options(registrar, ADV, "charger_slots", "charger_binding");
        registrar.registerStorageSlotType(StorageSlotType.of(ITEM_MANA).color(0xFF00C6FF)
                .unit("Mana").preview(360000, 500000));
        Hud.collectTiles(registrar, CHARGER_DATA, BotaniaExtrasPlugin::readCharger, type);
        // These slots are shown with their own role and mana gauge, including empty sockets.
        registrar.registerStorageProvider(CHARGER_DATA, type, StorageMode.REPLACE, StorageChannel.INVENTORY,
                (ctx, tile) -> Collections.emptyList());
    }

    private static void readCharger(TargetContext context, TileEntity tile, NBTTagCompound n) {
        if (!(tile instanceof IInventory)) return;
        IInventory inventory = (IInventory)tile;
        NBTTagList slots = new NBTTagList();
        for (int i = 0; i < Math.min(CHARGER_SLOTS, inventory.getSizeInventory()); i++) {
            NBTTagCompound slot = new NBTTagCompound();
            ItemStack stack = inventory.getStackInSlot(i);
            if (!stack.isEmpty()) {
                slot.setTag("item", stack.writeToNBT(new NBTTagCompound()));
                if (stack.getItem() instanceof IManaItem) {
                    IManaItem item = (IManaItem)stack.getItem();
                    MachineHud.putCycle(slot, "mana", item.getMana(stack), item.getMaxMana(stack));
                }
            }
            slots.appendTag(slot);
        }
        n.setTag("slots", slots);
        // The charger's getBinding() calls getReceiver(), which can reset its binding.
        // Read the saved position and resolve an already loaded target without changing the tile.
        Number x = ReadAccess.number(ReadAccess.get(tile, "receiverPosX"));
        Number y = ReadAccess.number(ReadAccess.get(tile, "receiverPosY"));
        Number z = ReadAccess.number(ReadAccess.get(tile, "receiverPosZ"));
        if (x == null || y == null || z == null || y.intValue() < 0) return;
        BlockPos target = new BlockPos(x.intValue(), y.intValue(), z.intValue());
        World world = tile.getWorld();
        if (world == null) return;
        boolean loaded = world.isBlockLoaded(target);
        if (loaded && !(world.getTileEntity(target) instanceof ISparkAttachable)) return;
        n.setLong("binding", target.toLong());
        BlockPos from = tile.getPos();
        n.setDouble("distance", Math.sqrt(from.distanceSq(target)));
        if (loaded) {
            IBlockState state = world.getBlockState(target);
            ItemStack targetStack = state.getBlock().getItem(world, target, state);
            if (!targetStack.isEmpty()) n.setTag("target", targetStack.writeToNBT(new NBTTagCompound()));
        }
    }

    private static void drawChargerBinding(NBTTagCompound n, IGemmaTooltip tip) {
        if (!n.hasKey("binding", 99)) {
            Hud.row(tip, "spreader.unbound");
            return;
        }
        BlockPos pos = BlockPos.fromLong(n.getLong("binding"));
        ItemStack target = new ItemStack(n.getCompoundTag("target"));
        if (target.isEmpty()) Hud.row(tip, "spreader.binding", pos.getX(), pos.getY(), pos.getZ());
        else tip.addLine(TooltipLayout.row(Hud.text("charger.target", Role.TITLE), TooltipContent.item(target, 0.75F),
                Hud.text("charger.target_name", Role.TITLE, target.getTextComponent(), pos.getX(), pos.getY(), pos.getZ())).gap(3));
        Hud.row(tip, "charger.distance", Hud.amount(n.getDouble("distance")));
    }

    private static void drawChargerSlots(NBTTagCompound n, IGemmaTooltip tip) {
        NBTTagList slots = n.getTagList("slots", 10);
        for (int i = 0; i < slots.tagCount(); i++) {
            NBTTagCompound slot = slots.getCompoundTagAt(i);
            ItemStack item = new ItemStack(slot.getCompoundTag("item"));
            TooltipContent label = i == 0 ? Hud.text("charger.input", Role.TITLE) : Hud.text("charger.output", Role.TITLE, i);
            if (item.isEmpty()) {
                tip.addLine(TooltipLayout.row(label, Hud.text("charger.empty", Role.TITLE)).gap(3));
            } else {
                tip.addLine(TooltipLayout.row(label, TooltipContent.item(item, 0.75F),
                        TooltipContent.text(item.getTextComponent(), Role.TITLE)).gap(3));
                long capacity = slot.getLong("manaMax");
                if (capacity > 0) tip.addLine(TooltipContent.storage(StorageView.slot(ITEM_MANA, slot.getLong("mana"), capacity).at(i)));
            }
        }
    }

    private static void showSpark(IGemmaClientRegistrar registrar, String group, Class<?>... types) {
        if (types.length == 0) return;
        Hud.show(registrar, group, "spark_details", SPARK, 130, (n, t) -> {
            if (n.hasKey("transfer", 99)) Hud.row(t, "spark.transfer", Hud.amount(n.getInteger("transfer")));
            if (n.hasKey("range", 99)) Hud.row(t, "spark.range", n.getInteger("range"));
            NBTTagList upgrades = n.getTagList("upgrade", 10);
            if (!upgrades.isEmpty()) Hud.stacks(t, n, "upgrade", "spark.upgrade", true);
            else Hud.row(t, "spark.upgrade_none");
        }, types);
    }

    private static void readSpark(TargetContext ctx, Object entity, NBTTagCompound data) {
        if (!(entity instanceof ISparkEntity)) return;
        ISparkEntity spark = (ISparkEntity)entity;
        int upgrade = spark.getUpgrade().ordinal();
        if (upgrade > 0) {
            NBTTagList list = new NBTTagList();
            Hud.stack(list, new ItemStack(ModItems.sparkUpgrade, 1, upgrade - 1));
            data.setTag("upgrade", list);
        }
        String cls = entity.getClass().getName();
        if (cls.startsWith(SPARK_PREFIX)) {
            String type = cls.substring(SPARK_PREFIX.length()).toUpperCase(Locale.ROOT);
            Hud.put(data, "transfer", ReadAccess.get(entity.getClass(), "TRANSFER_RATE_" + type));
            Hud.put(data, "range", ReadAccess.get(ReadAccess.type(SPARK_HELPER), type + "_SPARK_SCAN_RANGE"));
        } else if (ReadAccess.is(entity, ADV_SPARK)) {
            Hud.put(data, "transfer", ReadAccess.get(entity, "transferSpeed"));
            data.setInteger("range", SparkHelper.SPARK_SCAN_RANGE);
        } else if (entity instanceof EntitySpark) {
            Hud.put(data, "transfer", ReadAccess.get(EntitySpark.class, "TRANSFER_RATE"));
            data.setInteger("range", SparkHelper.SPARK_SCAN_RANGE);
        }
    }

    private static void readDaisy(TargetContext context, NBTTagCompound data) {
        BlockPos target = context.getPosition();
        World world = context.getWorld();
        if (target == null || world == null || context.getBlockState() == null || !world.isBlockLoaded(target)) return;
        long bestTicks = Long.MAX_VALUE;
        IBlockState result = null;
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            if (x == 0 && z == 0) continue;
            BlockPos flowerPos = target.add(x, 0, z);
            if (!world.isBlockLoaded(flowerPos) || !world.getBlockState(flowerPos).getBlock().hasTileEntity(world.getBlockState(flowerPos))) continue;
            TileEntity tile = world.getTileEntity(flowerPos);
            if (!(tile instanceof TileSpecialFlower)) continue;
            Object flower = ((TileSpecialFlower)tile).getSubTile();
            if (!(flower instanceof SubTilePureDaisy)) continue;
            Object offsets = ReadAccess.get(SubTilePureDaisy.class, "POSITIONS"), remain = ReadAccess.get(flower, "ticksRemaining");
            if (!(offsets instanceof BlockPos[]) || !(remain instanceof int[])) continue;
            BlockPos[] positions = (BlockPos[])offsets;
            int[] remaining = (int[])remain;
            Number index = ReadAccess.number(ReadAccess.get(flower, "positionAt"));
            if (index == null) continue;
            for (int i = 0; i < positions.length && i < remaining.length; i++) {
                if (remaining[i] < 0 || !flowerPos.add(positions[i]).equals(target)) continue;
                int next = Math.floorMod(i - index.intValue() - 1, positions.length) + 1;
                long ticks = (long)Math.max(0, remaining[i] - 1) * positions.length + next;
                if (ticks >= bestTicks) continue;
                Object recipe = ReadAccess.call(flower, "findRecipe", target);
                if (!(recipe instanceof RecipePureDaisy)) continue;
                bestTicks = ticks;
                result = ((RecipePureDaisy)recipe).getOutputState();
            }
        }
        if (result == null) return;
        Block output = result.getBlock();
        int meta = output.damageDropped(result);
        data.setLong("ticks", bestTicks);
        data.setString("outputKey", output.getTranslationKey() + ".name");
        NBTTagList items = new NBTTagList();
        Hud.stack(items, new ItemStack(Item.getItemFromBlock(output), 1, meta));
        if (!items.isEmpty()) data.setTag("output", items);
    }
}
