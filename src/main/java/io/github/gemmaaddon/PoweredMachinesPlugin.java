package io.github.gemmaaddon;

import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaPlugin;
import darktire.gemma.api.TargetContext;
import darktire.gemma.api.storage.StorageChannel;
import darktire.gemma.api.storage.StorageGroup;
import darktire.gemma.api.storage.StorageMode;
import darktire.gemma.api.storage.StorageView;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import darktire.gemma.api.tooltip.IGemmaTooltip;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import static io.github.gemmaaddon.MachineHud.finite;
import static io.github.gemmaaddon.MachineHud.value;
import static io.github.gemmaaddon.ReadAccess.call;
import static io.github.gemmaaddon.ReadAccess.get;

@GemmaPlugin("minecraft")
public final class PoweredMachinesPlugin implements IGemmaPlugin {
    private static final String THERMAL = "thermalexpansion", NC = "nuclearcraft";
    private static final String TE = "cofh.thermalexpansion.block.";
    private static final String NC_PROCESSOR = "nc.tile.processor.IProcessor";
    private static final ResourceLocation NC_INVENTORY = Hud.id(NC + "/recipe_inventory");
    private static final String NC_OLD = "nc.tile.generator.", NC_DUMMY = "nc.tile.dummy.";
    private static final ResourceLocation THERMAL_DATA = Hud.id(THERMAL + "/machine"), NC_DATA = Hud.id(NC + "/machine");
    private Class<?>[] thermal, nc;
    private IGemmaCommonRegistrar config;

    @Override public void register(IGemmaCommonRegistrar registrar) {
        config = registrar;
        thermal = ReadAccess.types(TE + "machine.TileMachineBase", TE + "apparatus.TileApparatusBase", TE + "dynamo.TileDynamoBase");
        nc = ReadAccess.types(NC_PROCESSOR, "nc.tile.processor.TileItemProcessor", "nc.tile.processor.TileItemFluidProcessor",
                "nc.tile.processor.TileFluidProcessor", "nc.tile.energy.ITileEnergy", "nc.tile.multiblock.ITileMultiblockPart", "nc.multiblock.IMultiblockPart",
                NC_OLD + "TileFissionController", NC_OLD + "TileFusionCore", NC_OLD + "TileItemGenerator", NC_OLD + "TileFluidGenerator",
                NC_DUMMY + "TileFissionPort", NC_DUMMY + "TileFusionDummy");
        if (thermal.length > 0) registerGroup(THERMAL, THERMAL_DATA, PoweredMachinesPlugin::readThermal, thermal);
        if (nc.length > 0) {
            registerGroup(NC, NC_DATA, PoweredMachinesPlugin::readNuclear, nc);
            Hud.options(registrar, NC, "multiblock");
            Class<?> processor = ReadAccess.type(NC_PROCESSOR);
            if (processor != null) registrar.registerStorageProvider(NC_INVENTORY, processor, StorageMode.REPLACE,
                    StorageChannel.INVENTORY, PoweredMachinesPlugin::nuclearInventory);
        }
    }

    private void registerGroup(String group, ResourceLocation data, Hud.Snapshot<TileEntity> reader, Class<?>[] types) {
        Hud.options(config, group, "progress", "upgrades");
        Hud.splitOptions(config, group, "power", "usage", "generation", "energy_limits");
        Hud.upgradeHold(config, group, "upgrades");
        Hud.collectTiles(config, data, reader, types);
    }

    @Override public void registerClient(IGemmaClientRegistrar registrar) {
        if (thermal.length > 0) displayGroup(registrar, THERMAL, THERMAL_DATA, thermal);
        if (nc.length > 0) {
            displayGroup(registrar, NC, NC_DATA, nc);
            Hud.show(registrar, NC, "multiblock", NC_DATA, 85, PoweredMachinesPlugin::drawStructure, nc);
        }
    }

    private void displayGroup(IGemmaClientRegistrar registrar, String group, ResourceLocation source, Class<?>[] types) {
        Hud.show(registrar, group, "progress", source, 88, MachineHud::progress, types);
        Hud.show(registrar, group, "usage", source, 90,
                (n, tip) -> MachineHud.drawUsage(n, tip, "RF/t"), types);
        Hud.show(registrar, group, "generation", source, 91, PoweredMachinesPlugin::drawGeneration, types);
        Hud.show(registrar, group, "energy_limits", source, 92, PoweredMachinesPlugin::drawLimits, types);
        Hud.showUpgrades(registrar, config, group, "upgrades", source, 95, MachineHud::upgrades, types);
    }

    private static void readThermal(TargetContext ctx, TileEntity tile, NBTTagCompound out) {
        boolean dynamo = ReadAccess.is(tile, TE + "dynamo.TileDynamoBase");
        boolean active = ReadAccess.yes(get(tile, "isActive"));
        Number remaining = ReadAccess.number(get(tile, "processRem"));
        Number total = ReadAccess.number(get(tile, "processMax"));
        if (remaining != null && total != null) {
            out.setDouble("work", 0);
            if (remaining.intValue() > 0) MachineHud.putFraction(out, total.longValue() - remaining.longValue(), total);
        }
        Object rate = call(tile, "getInfoEnergyPerTick");
        if (rate instanceof Number) rate(out, dynamo ? "generated" : "draw", active ? rate : 0);
        else if (!dynamo) rate(out, "draw", active ? call(tile, "calcEnergy") : 0);
        Object storage = value(tile, "getEnergyStorage", "energyStorage");
        readStorage(out, storage);
        Object limit = call(storage, dynamo ? "getMaxExtract" : "getMaxReceive");
        if (!(limit instanceof Number)) limit = call(tile, "getInfoMaxEnergyPerTick");
        rate(out, dynamo ? "maxOut" : "maxIn", limit);
        Object owner = call(tile, "getOwner");
        if (!publicOrOwned(ctx, tile, owner)) return;
        MachineHud.groupedUpgrades(out, value(tile, "getAugmentSlots", "augments"));
    }

    private static boolean publicOrOwned(TargetContext ctx, TileEntity tile, Object owner) {
        if (!ReadAccess.is(owner, "com.mojang.authlib.GameProfile")) return true;
        String access = ReadAccess.enumName(call(tile, "getAccess"));
        if (access.isEmpty() || "PUBLIC".equals(access)) return true;
        return ctx.getPlayer() != null && ctx.getPlayer().getUniqueID().equals(call(owner, "getId"));
    }

    private static void readNuclear(TargetContext ctx, TileEntity tile, NBTTagCompound out) {
        boolean dummy = ReadAccess.is(tile, NC_DUMMY + "TileFissionPort") || ReadAccess.is(tile, NC_DUMMY + "TileFusionDummy");
        if (dummy) {
            Object pos = get(tile, "masterPosition");
            if (!(pos instanceof BlockPos) || !tile.getWorld().isBlockLoaded((BlockPos) pos)) {
                out.setBoolean("formed", false);
                return;
            }
            TileEntity master = tile.getWorld().getTileEntity((BlockPos) pos);
            if (!isLegacyReactor(master)) { out.setBoolean("formed", false); return; }
            tile = master;
        }
        if (ReadAccess.is(tile, "nc.tile.multiblock.ITileMultiblockPart") || ReadAccess.is(tile, "nc.multiblock.IMultiblockPart")) {
            readMultiblock(tile, out);
        }
        boolean legacy = isLegacyReactor(tile);
        boolean generator = legacy || ReadAccess.is(tile, NC_OLD + "TileItemGenerator") || ReadAccess.is(tile, NC_OLD + "TileFluidGenerator");
        boolean processor = ReadAccess.is(tile, NC_PROCESSOR) || (tile.getClass().getName().startsWith("nc.tile.processor.")
                && (get(tile, "baseProcessTime") instanceof Number || call(tile, "getBaseProcessTime") instanceof Number));
        if (legacy) readLegacy(tile, out);
        if (processor || generator) readNuclearWork(tile, generator, out);
        if (!out.hasKey("energyMax", 99)) readStorage(out, call(tile, "getEnergyStorage"));
        if (!out.hasKey("energyMax", 99)) return;
        Object storage = call(tile, "getEnergyStorage");
        if (storage == null) return;
        Object maxTransfer = call(storage, "getMaxTransfer");
        if (ctx.getSide() != null && !dummy) {
            if (ReadAccess.yes(call(tile, "canReceiveEnergy", ctx.getSide()))) rate(out, "maxIn", maxTransfer);
            if (ReadAccess.yes(call(tile, "canExtractEnergy", ctx.getSide()))) rate(out, "maxOut", maxTransfer);
        } else {
            for (EnumFacing side : EnumFacing.VALUES) {
                if (ReadAccess.yes(call(tile, "canReceiveEnergy", side))) rate(out, "maxIn", maxTransfer);
                if (ReadAccess.yes(call(tile, "canExtractEnergy", side))) rate(out, "maxOut", maxTransfer);
            }
        }
    }

    private static void readNuclearWork(Object machine, boolean generator, NBTTagCompound out) {
        Object time = value(machine, "getCurrentTime", "time");
        Object base = value(machine, "getBaseProcessTime", "baseProcessTime");
        MachineHud.putFraction(out, time, base);
        Object active = value(machine, "getIsProcessing", "isProcessing");
        if (!(active instanceof Boolean)) active = call(machine, "isProcessing");
        Object power = value(machine, "getProcessPower", "processPower");
        if (active instanceof Boolean && power instanceof Number) rate(out, generator ? "generated" : "draw", ReadAccess.yes(active) ? power : 0);
        if (!(machine instanceof TileEntity)) return;
        Object raw = call(machine, "getInventoryStacks");
        if (!(raw instanceof List)) return;
        List<?> inventory = (List<?>)raw;
        NBTTagList upgrades = new NBTTagList();
        Hud.stack(upgrades, stackAt(inventory, upgradeSlot(machine, "Speed")));
        Hud.stack(upgrades, stackAt(inventory, upgradeSlot(machine, "Energy")));
        if (!upgrades.isEmpty()) out.setTag("upgradeItems", upgrades);
    }

    private static int upgradeSlot(Object machine, String type) {
        if (Boolean.FALSE.equals(call(machine, "hasUpgrades"))) return -1;
        Object slot = call(machine, "get" + type + "UpgradeSlot");
        if (!(slot instanceof Number)) slot = get(call(machine, "getContainerInfo"), type.toLowerCase(Locale.ROOT) + "UpgradeSlot");
        return slot instanceof Number ? ((Number)slot).intValue() : -1;
    }

    private static ItemStack stackAt(List<?> inventory, int index) {
        if (index < 0 || index >= inventory.size()) return ItemStack.EMPTY;
        Object value = inventory.get(index);
        return value instanceof ItemStack ? (ItemStack)value : ItemStack.EMPTY;
    }

    private static List<StorageGroup> nuclearInventory(TargetContext ctx, Object machine) {
        int speed = upgradeSlot(machine, "Speed"), energy = upgradeSlot(machine, "Energy");
        if (speed < 0 && energy < 0) return null;
        Object raw = call(machine, "getInventoryStacks");
        if (!(raw instanceof List)) return null;
        List<?> inventory = (List<?>)raw;
        List<StorageView> contents = new ArrayList<>();
        // Both forks expose their real inventory here. Filter dedicated slots, even if an identical
        // item can also appear in a recipe slot. An empty list still replaces Gemma's fallback.
        for (int slot = 0; slot < inventory.size(); slot++) {
            if (slot == speed || slot == energy) continue;
            ItemStack stack = stackAt(inventory, slot);
            if (!stack.isEmpty()) contents.add(StorageView.item(stack).at(slot));
        }
        return Collections.singletonList(new StorageGroup("items", "", contents));
    }

    private static boolean isLegacyReactor(TileEntity tile) {
        return ReadAccess.is(tile, NC_OLD + "TileFissionController") || ReadAccess.is(tile, NC_OLD + "TileFusionCore");
    }

    private static void readLegacy(TileEntity tile, NBTTagCompound out) {
        boolean formed = Integer.valueOf(1).equals(get(tile, "complete"));
        out.setBoolean("formed", formed);
        if (!formed) return;
        boolean fusion = ReadAccess.is(tile, NC_OLD + "TileFusionCore");
        Hud.put(out, "running", value(tile, "isProcessing", "isProcessing"));
        Hud.put(out, "enabled", call(tile, "isActivated"));
        Object efficiency = get(tile, "efficiency"); // Classic's GUI stores this in percent, unlike Overhaul.
        if (finite(efficiency)) Hud.put(out, "efficiency", ((Number)efficiency).doubleValue() / 100D);
        if (fusion) Hud.put(out, "temperature", call(tile, "getTemperature"));
        else {
            MachineHud.putCycle(out, "heat", get(tile, "heat"), call(tile, "getMaxHeat"));
            Hud.put(out, "netHeat", get(tile, "heatChange"));
        }
        Hud.put(out, "fuelParts", get(tile, "cells"));
        Hud.put(out, "netPower", get(tile, "energyChange"));
        Hud.put(out, "cooling", get(tile, "cooling"));
        readTanks(out, call(tile, "getTanks"));
    }

    private static void readMultiblock(TileEntity tile, NBTTagCompound out) {
        Object structure = call(tile, "getMultiblock");
        boolean formed = ReadAccess.yes(call(structure, "isAssembled"));
        out.setBoolean("formed", formed);
        if (!formed) return;
        Object logic = call(structure, "getLogic");
        Hud.put(out, "running", get(structure, "isProcessing", "isReactorOn", "isMachineOn", "isTurbineOn", "isExchangerOn", "isHeatExchangerOn"));
        Hud.put(out, "enabled", get(structure, "isTurbineOn", "isReactorOn", "isExchangerOn"));
        Hud.put(out, "ready", get(structure, "readyToProcess"));
        Hud.put(out, "temperature", call(logic, "getTemperature"));
        Hud.put(out, "cooling", get(structure, "cooling"));
        Hud.put(out, "heating", get(structure, "rawHeating", "heating"));
        Hud.put(out, "fuelParts", get(structure, "fuelComponentCount"));
        Hud.put(out, "efficiency", get(structure, "meanEfficiency", "rotorEfficiency", "efficiency", "rawEfficiency"));
        Hud.put(out, "throughput", get(structure, "recipeInputRateFP", "recipeRate"));
        Hud.put(out, "heatTransfer", get(structure, "heatTransferRateFP", "heatTransferRate"));
        Object heat = get(logic, "heatBuffer");
        if (heat == null) heat = get(structure, "heatBuffer");
        MachineHud.putCycle(out, "heat", call(heat, "getHeatStored"), call(heat, "getHeatCapacity"));
        rate(out, "generated", get(structure, "power"));
        Object energy = value(structure, "getEnergyStorage", "energyStorage");
        if (energy == null) energy = value(logic, "getEnergyStorage", "energyStorage");
        readStorage(out, energy);
        Object processor = get(structure, "processor", "processLogic");
        if (processor != null) {
            boolean producesEnergy = ReadAccess.yes(call(logic, "isGenerator"));
            readNuclearWork(processor, producesEnergy, out);
            Object active = get(processor, "isProcessing");
            if (active instanceof Boolean) rate(out, producesEnergy ? "generated" : "draw",
                    ReadAccess.yes(active) ? call(logic, "getProcessPower") : 0);
        }
        Object tanks = value(structure, "getTanks", "tanks", "fluidTanks");
        if (!(tanks instanceof Iterable)) tanks = value(logic, "getTanks", "tanks", "fluidTanks");
        if (!(tanks instanceof Iterable)) tanks = call(tile, "getTanks");
        readTanks(out, tanks);
    }

    private static void readTanks(NBTTagCompound out, Object tanks) {
        if (!(tanks instanceof Iterable)) return;
        NBTTagList fluids = new NBTTagList();
        for (Object tank : (Iterable<?>)tanks) MachineHud.fluid(fluids, tank);
        if (!fluids.isEmpty()) out.setTag("fluids", fluids);
    }

    private static void readStorage(NBTTagCompound out, Object storage) {
        Object value = call(storage, "getEnergyStoredLong"), max = call(storage, "getMaxEnergyStoredLong");
        if (!(max instanceof Number)) {
            value = call(storage, "getEnergyStored");
            max = call(storage, "getMaxEnergyStored");
        }
        MachineHud.putCycle(out, "energy", value, max);
    }

    private static void rate(NBTTagCompound out, String key, Object n) {
        if (finite(n) && ((Number)n).doubleValue() >= 0) Hud.put(out, key, n);
    }

    private static void drawGeneration(NBTTagCompound data, IGemmaTooltip tip) {
        if (data.hasKey("generated", 99)) {
            tip.addLine(Hud.text("machine.generate", Hud.POWER_GENERATION, Hud.amount(data.getDouble("generated")), "RF/t"));
        }
        stat(tip, data, "netPower", "machine.net_power");
    }

    private static void drawLimits(NBTTagCompound data, IGemmaTooltip tip) {
        if (data.hasKey("maxIn", 99) || data.hasKey("maxOut", 99)) {
            Hud.row(tip, "machine.io_limit", Hud.amount(data.getDouble("maxIn")), Hud.amount(data.getDouble("maxOut")), "RF/t");
        }
    }

    private static void drawStructure(NBTTagCompound data, IGemmaTooltip tip) {
        if (!data.hasKey("formed", 99)) return;
        boolean formed = data.getBoolean("formed");
        Hud.statusLine(tip, formed, "machine.formed", "machine.unformed");
        if (!formed) return;
        if (data.hasKey("enabled", 99)) {
            Hud.statusLine(tip, data.getBoolean("enabled"), "machine.started", "machine.not_started");
        }
        if (data.hasKey("running", 99)) {
            Hud.statusLine(tip, data.getBoolean("running"), "machine.running", "machine.not_running");
        }
        if (data.hasKey("ready", 99)) {
            Hud.statusLine(tip, data.getBoolean("ready"), "machine.ready", "machine.not_ready");
        }
        stat(tip, data, "temperature", "machine.temperature");
        stat(tip, data, "heating", "nc.heating");
        stat(tip, data, "netHeat", "nc.net_heat");
        stat(tip, data, "cooling", "nc.cooling");
        stat(tip, data, "fuelParts", "nc.fuel_parts");
        stat(tip, data, "throughput", "nc.throughput");
        stat(tip, data, "heatTransfer", "nc.heat_transfer");
        if (data.hasKey("efficiency", 99)) Hud.row(tip, "machine.efficiency", Hud.amount(data.getDouble("efficiency") * 100));
        if (data.getLong("heatMax") > 0) tip.addLine(Hud.slot("nc_heat", "nc.heat", "", 0xFFD77547, data.getLong("heat"), data.getLong("heatMax")));
        if (data.getLong("energyMax") > 0) tip.addLine(Hud.slot("nc_energy", "machine.energy", "RF", 0xFFFF754E, data.getLong("energy"), data.getLong("energyMax")));
        MachineHud.drawFluids(tip, data);
    }

    private static void stat(IGemmaTooltip tip, NBTTagCompound n, String value, String label) {
        if (n.hasKey(value, 99)) Hud.row(tip, label, Hud.amount(n.getDouble(value)));
    }
}
