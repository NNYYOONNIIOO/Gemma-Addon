package io.github.gemmaaddon;

import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaPlugin;
import darktire.gemma.api.TargetContext;
import darktire.gemma.api.tooltip.IGemmaTooltip;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ITickable;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.Loader;

/** Small integrations whose native values can be sampled without loading anyone's client classes. */
@GemmaPlugin("minecraft")
public final class UtilityMachinesPlugin implements IGemmaPlugin {
    private static final String COLLECTOR = "morph.avaritia.tile.TileNeutronCollector";
    private static final String COMPRESSOR = "morph.avaritia.tile.TileNeutroniumCompressor";
    private static final String DENSE = "com.tfar.denseneutroncollectors.tile.Tile";
    private static final String FLUIX = "nyonio.tile.TileFluixManaPool";
    private static final String ACCELERATOR = "lumien.randomthings.entitys.EntityTimeAccelerator";
    private static final ResourceLocation AVAR = Hud.id("avaritia/machines"), DENSE_DATA = Hud.id("denseneutroncollectors/machines"),
            MANA = Hud.id("botania_applie/pool"), TIME = Hud.id("time_bottle/effect");
    private Class<?>[] avar, dense, fluix;
    private Class<? extends Entity> accelerator;
    private String timeGroup;

    @Override public void register(IGemmaCommonRegistrar registrar) {
        avar = ReadAccess.types(COLLECTOR, COMPRESSOR);
        dense = ReadAccess.types(DENSE + "GoodNeutronCollector", DENSE + "CompressedNeutronCollector",
                DENSE + "DoubleCompressedNeutronCollector", DENSE + "TripleCompressedNeutronCollector");
        fluix = ReadAccess.types(FLUIX);
        if (avar.length > 0) {
            Hud.options(registrar, "avaritia", "collection", "compression");
            Hud.collectTiles(registrar, AVAR, (context, tile, data) -> {
                // A Dense collector inherits Avaritia's tile, but uses its own production interval.
                for (Class<?> type : dense) if (type.isInstance(tile)) return;
                if (ReadAccess.is(tile, COMPRESSOR)) {
                    MachineHud.putCycle(data, "compression", ReadAccess.call(tile, "getCompressionProgress"), ReadAccess.call(tile, "getCompressionTarget"));
                } else {
                    MachineHud.putCycle(data, "collection", ReadAccess.call(tile, "getProgress"), ReadAccess.get(ReadAccess.type(COLLECTOR), "PRODUCTION_TICKS"));
                }
            }, avar);
        }
        if (dense.length > 0) {
            Hud.options(registrar, "denseneutroncollectors", "collection");
            Hud.collectTiles(registrar, DENSE_DATA, (context, tile, data) -> MachineHud.putCycle(data, "collection",
                    ReadAccess.call(tile, "getProgress"), ReadAccess.get(tile, "ticks")), dense);
        }
        if (fluix.length > 0) {
            Hud.options(registrar, "botania_applie", "fluix_mana");
            Hud.collectTiles(registrar, MANA, (context, tile, data) -> {
                Object mana = ReadAccess.call(tile, "getProbeCurrentMana"), capacity = ReadAccess.call(tile, "getProbeMaxMana");
                Number stored = ReadAccess.number(mana), max = ReadAccess.number(capacity);
                if (stored != null && max != null && max.longValue() > 0) {
                    data.setLong("mana", stored.longValue());
                    data.setLong("capacity", max.longValue());
                }
            }, fluix);
        }
        Class<?> entity = ReadAccess.type(ACCELERATOR);
        if ((Loader.isModLoaded("randomthings") || Loader.isModLoaded("tiab")) && entity != null && Entity.class.isAssignableFrom(entity)) {
            accelerator = entity.asSubclass(Entity.class);
            timeGroup = Loader.isModLoaded("randomthings") ? "randomthings" : "tiab";
            Hud.options(registrar, timeGroup, "time_bottle");
            Hud.collectTargets(registrar, TIME, (ctx, target, out) -> readTime(ctx, out), Block.class);
        }
    }

    @Override public void registerClient(IGemmaClientRegistrar registrar) {
        if (avar.length > 0) {
            Hud.show(registrar, "avaritia", "collection", AVAR, 107, (d, tip) -> drawCycle(d, tip, "collection"), avar);
            Hud.show(registrar, "avaritia", "compression", AVAR, 107, (d, tip) -> drawCycle(d, tip, "compression"), avar);
        }
        if (dense.length > 0) Hud.show(registrar, "denseneutroncollectors", "collection", DENSE_DATA, 106,
                (d, tip) -> drawCycle(d, tip, "collection"), dense);
        if (fluix.length > 0) Hud.show(registrar, "botania_applie", "fluix_mana", MANA, 107,
                (d, tip) -> tip.addLine(Hud.mana(d.getLong("mana"), d.getLong("capacity"))), fluix);
        if (accelerator != null) Hud.show(registrar, timeGroup, "time_bottle", TIME, 81, (d, tip) -> {
            Hud.row(tip, "time_bottle.remaining", Hud.amount(d.getInteger("ticks") / 20.0));
            if (d.getBoolean("tileTick")) Hud.row(tip, "time_bottle.multiplier", Hud.number(1L + d.getInteger("rate")));
            else if (d.getBoolean("randomTick")) Hud.row(tip, "time_bottle.random", d.getInteger("rate"));
        }, Block.class);
    }

    private static void drawCycle(NBTTagCompound d, IGemmaTooltip tip, String key) {
        if (d.getLong(key + "Max") > 0) tip.addLine(Hud.slot("neutron_" + key, "neutron." + key, "", 0xFF998ABB,
                d.getLong(key), d.getLong(key + "Max")));
    }

    private void readTime(TargetContext ctx, NBTTagCompound out) {
        BlockPos pos = ctx.getPosition();
        if (pos == null || ctx.getWorld() == null || ctx.getBlock() == null) return;
        boolean tileTick = ctx.getTileEntity() instanceof ITickable, randomTick = ctx.getBlock().getTickRandomly();
        if (!tileTick && !randomTick) return;
        for (Entity entity : ctx.getWorld().getEntitiesWithinAABB(accelerator, new AxisAlignedBB(pos))) {
            if (entity.isDead || !pos.equals(ReadAccess.get(entity, "target"))) continue;
            Number left = ReadAccess.number(ReadAccess.call(entity, "getRemainingTime"));
            Number rate = ReadAccess.number(ReadAccess.call(entity, "getTimeRate"));
            if (left != null && rate != null && left.intValue() > 0 && rate.intValue() > 0) {
                out.setInteger("ticks", left.intValue());
                out.setInteger("rate", rate.intValue());
                out.setBoolean("tileTick", tileTick);
                out.setBoolean("randomTick", randomTick);
                break;
            }
        }
    }

}
