package io.github.gemmaaddon;

import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaConfigHandler;
import darktire.gemma.api.IGemmaPlugin;
import darktire.gemma.api.TargetContext;
import darktire.gemma.api.storage.StorageChannel;
import darktire.gemma.api.storage.StorageMode;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import darktire.gemma.api.tooltip.IGemmaTooltip;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidTank;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

@GemmaPlugin("tconstruct")
public final class TinkersPlugin implements IGemmaPlugin {
    private static final String GROUP = "tconstruct", LIQUIDS = "smeltery_fluids", SPLIT = "smeltery_split_fluids";
    private static final String TILE = "slimeknights.tconstruct.smeltery.tileentity.";
    private static final String TANK_HANDLER = "slimeknights.tconstruct.library.smeltery.ISmelteryTankHandler";
    private static final ResourceLocation STATUS = Hud.id(GROUP + "/smeltery"), FLUIDS = Hud.id(GROUP + "/" + LIQUIDS);
    private static final String STORAGE = "gemma:providers.storage.";
    private static final int MAX_FLUIDS = 64;
    private Class<?> controller, drain;
    private Class<?>[] fluidTargets;
    private IGemmaConfigHandler config;

    @Override public void register(IGemmaCommonRegistrar registrar) {
        config = registrar;
        controller = ReadAccess.type(TILE + "TileSmeltery");
        drain = ReadAccess.type(TILE + "TileDrain");
        fluidTargets = ReadAccess.types(TILE + "TileSmeltery", TILE + "TileTinkerTank", TILE + "TileDrain");
        if (controller != null) {
            Hud.options(registrar, GROUP, "smeltery");
            Hud.collectTiles(registrar, STATUS, TinkersPlugin::readStatus, controller);
        }
        if (fluidTargets.length == 0) return;
        Hud.options(registrar, GROUP, LIQUIDS);
        Hud.childOption(registrar, GROUP, SPLIT, LIQUIDS, false, "config.provider.gemma_addon.tconstruct." + SPLIT);
        Hud.collectTiles(registrar, FLUIDS, this::readFluids, fluidTargets);
        // The drain's generic Forge view exposes the bottom liquid only. Replace that channel,
        // not the controller's inventory or the capability of the separate fuel tank.
        replaceGenericFluids(registrar, "tank_override", ReadAccess.type(TANK_HANDLER));
        replaceGenericFluids(registrar, "drain_override", drain);
    }

    private static void replaceGenericFluids(IGemmaCommonRegistrar registrar, String id, Class<?> target) {
        if (target != null) registrar.registerStorageProvider(Hud.id(GROUP + "/" + id), target,
                StorageMode.REPLACE, StorageChannel.FLUID, (context, tile) -> Collections.emptyList());
    }

    @Override public void registerClient(IGemmaClientRegistrar registrar) {
        if (controller != null) Hud.show(registrar, GROUP, "smeltery", STATUS, 88, TinkersPlugin::drawStatus, controller);
        if (fluidTargets.length == 0) return;
        TinkersTankHud.register(registrar);
        Hud.register(registrar, GROUP, LIQUIDS, 89, (context, display, tip) -> {
            NBTTagCompound data = Hud.data(display, FLUIDS);
            if (data == null || !config.isEnabled(STORAGE + "enabled", true) || !config.isEnabled(STORAGE + "slots.slotinfo", true)
                    || (config.isEnabled(STORAGE + "slots.slot_details_only", false) && (context == null || !context.showDetails()))) return;
            TinkersTankHud.draw(data, tip, config.isEnabled(Hud.option(GROUP, SPLIT), false));
        }, fluidTargets);
    }

    private void readFluids(TargetContext context, TileEntity tile, NBTTagCompound out) {
        Object master = tile;
        if (drain != null && drain.isInstance(tile)) {
            if (tile.getWorld() == null || !ReadAccess.yes(ReadAccess.call(tile, "getHasMaster"))) return;
            Object pos = ReadAccess.call(tile, "getMasterPosition");
            if (!(pos instanceof BlockPos) || !tile.getWorld().isBlockLoaded((BlockPos)pos)) return;
            master = tile.getWorld().getTileEntity((BlockPos)pos);
        }
        if (!ReadAccess.is(master, TANK_HANDLER)) return;
        Object raw = ReadAccess.call(master, "getTank");
        if (!(raw instanceof IFluidTank)) return; // No active multiblock at this position.
        IFluidTank tank = (IFluidTank)raw;
        Object fluids = ReadAccess.call(raw, "getFluids");
        if (tank.getCapacity() <= 0 || !(fluids instanceof Iterable)) return;
        NBTTagList list = new NBTTagList();
        int extra = 0;
        for (Object value : (Iterable<?>)fluids) {
            if (!(value instanceof FluidStack)) continue;
            FluidStack fluid = (FluidStack)value;
            if (fluid.amount <= 0) continue;
            if (list.tagCount() < MAX_FLUIDS) list.appendTag(fluid.writeToNBT(new NBTTagCompound()));
            else extra++;
        }
        out.setInteger("capacity", tank.getCapacity());
        out.setInteger("total", tank.getFluidAmount());
        out.setInteger("extra", extra);
        out.setTag("fluids", list);
    }

    private static void readStatus(TargetContext context, TileEntity tile, NBTTagCompound out) {
        boolean formed = ReadAccess.yes(ReadAccess.call(tile, "isActive"));
        out.setBoolean("formed", formed);
        if (!formed || tile.getWorld() == null) return;
        Object tanks = ReadAccess.get(tile, "tanks");
        Class<?> registry = ReadAccess.type("slimeknights.tconstruct.library.TinkerRegistry");
        if (!(tanks instanceof Iterable) || registry == null) return;
        Map<String, NBTTagCompound> totals = new LinkedHashMap<>();
        for (Object pos : (Iterable<?>)tanks) {
            if (!(pos instanceof BlockPos) || !tile.getWorld().isBlockLoaded((BlockPos)pos)) continue;
            Object tank = ReadAccess.call(tile, "getTankAt", pos);
            if (!(tank instanceof IFluidTank)) continue;
            FluidStack fluid = ((IFluidTank)tank).getFluid();
            if (fluid == null || fluid.amount <= 0 || !ReadAccess.yes(ReadAccess.call(registry, "isSmelteryFuel", fluid))) continue;
            NBTTagCompound row = totals.computeIfAbsent(fluid.getFluid().getName(), key -> new NBTTagCompound());
            if (!row.hasKey("fluid")) row.setTag("fluid", fluid.writeToNBT(new NBTTagCompound()));
            row.setLong("amount", row.getLong("amount") + fluid.amount);
        }
        NBTTagList fuels = new NBTTagList();
        for (NBTTagCompound row : totals.values()) if (fuels.tagCount() < 12) fuels.appendTag(row);
        out.setTag("fuels", fuels);
    }

    private static void drawStatus(NBTTagCompound data, IGemmaTooltip tip) {
        boolean formed = data.getBoolean("formed");
        tip.addLine(Hud.text(formed ? "smeltery.formed" : "smeltery.unformed", formed ? Role.SUCCESS : Role.TITLE));
        if (!formed) return;
        NBTTagList fuels = data.getTagList("fuels", 10);
        if (fuels.isEmpty()) Hud.row(tip, "smeltery.no_fuel");
        for (int i = 0; i < fuels.tagCount(); i++) {
            NBTTagCompound row = fuels.getCompoundTagAt(i);
            FluidStack fluid = FluidStack.loadFluidStackFromNBT(row.getCompoundTag("fluid"));
            if (fluid != null) Hud.row(tip, "smeltery.fuel", fluid.getLocalizedName(), Hud.number(row.getLong("amount")));
        }
    }
}
