package io.github.gemmaaddon;

import appeng.api.networking.IGrid;
import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaPlugin;
import darktire.gemma.api.TargetContext;
import darktire.gemma.api.storage.StorageChannel;
import darktire.gemma.api.storage.StorageMode;
import darktire.gemma.api.tooltip.IGemmaTooltip;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;

import java.util.Collections;
import java.util.Locale;
import java.util.Optional;

import static io.github.gemmaaddon.ReadAccess.call;
import static io.github.gemmaaddon.ReadAccess.get;
import static io.github.gemmaaddon.ReadAccess.is;
import static io.github.gemmaaddon.ReadAccess.yes;

@GemmaPlugin("threng")
public final class LazyAe2Plugin implements IGemmaPlugin {
    private static final String GROUP = "threng";
    private static final String TILE = "io.github.phantamanta44.threng.tile.";
    private static final String PROCESSOR = TILE + "base.TileSimpleProcessor";
    private static final String BUS = TILE + "TileFastCraftingBus";
    private static final String MAINTAINER = TILE + "TileLevelMaintainer";
    private static final String ASSEMBLER = TILE + "TileBigAssemblerCore";
    private static final String ASSEMBLER_PART = TILE + "TileBigAssemblerPart";
    private static final ResourceLocation DATA = Hud.id(GROUP + "/machine");
    private IGemmaCommonRegistrar config;
    private Class<?>[] machines;

    @Override public void register(IGemmaCommonRegistrar registrar) {
        config = registrar;
        machines = ReadAccess.types(PROCESSOR, BUS, MAINTAINER, ASSEMBLER, ASSEMBLER_PART);
        if (machines.length == 0) return;
        Hud.options(registrar, GROUP, "progress", "contents", "usage", "upgrades");
        Hud.upgradeHold(registrar, GROUP, "upgrades");
        Hud.collectTiles(registrar, DATA, LazyAe2Plugin::read, machines);
        // The HUD uses the complete native inventories instead of the side exposed to automation.
        for (Class<?> machine : machines) {
            ResourceLocation inventory = Hud.id(GROUP + "/inventory/" + machine.getSimpleName().toLowerCase(Locale.ROOT));
            registrar.registerStorageProvider(inventory, machine, StorageMode.REPLACE, StorageChannel.INVENTORY,
                    (ctx, tile) -> Collections.emptyList());
        }
    }

    @Override public void registerClient(IGemmaClientRegistrar registrar) {
        if (machines == null || machines.length == 0) return;
        Hud.show(registrar, GROUP, "progress", DATA, 88, LazyAe2Plugin::drawProgress, machines);
        Hud.show(registrar, GROUP, "usage", DATA, 90, LazyAe2Plugin::drawUsage, machines);
        Hud.show(registrar, GROUP, "contents", DATA, 94,
                (data, tip) -> MachineHud.contents(data, tip, "input", "output", "patterns"), machines);
        Hud.showUpgrades(registrar, config, GROUP, "upgrades", DATA, 95, MachineHud::upgrades, machines);
    }

    private static void read(TargetContext context, TileEntity tile, NBTTagCompound out) {
        if (is(tile, PROCESSOR)) {
            MachineHud.putFraction(out, call(tile, "getWork"), call(tile, "getMaxWork"));
            Hud.put(out, "draw", yes(call(tile, "isActive")) ? call(tile, "getEnergyCost") : 0);
            Object input = call(tile, "getInputSlots");
            if (input == null) input = call(tile, "getInputSlot");
            inventory(out, "input", input);
            inventory(out, "output", call(tile, "getOutputInventory"));
            MachineHud.groupedUpgrades(out, call(tile, "getUpgradeSlot"));
            return;
        }

        Object part = tile;
        if (is(tile, ASSEMBLER_PART)) {
            Object core = call(get(tile, "multiBlock"), "getCore");
            part = call(core, "getUnit");
            if (!is(part, ASSEMBLER)) return;
        }
        Object proxy = call(part, "getProxy");
        boolean online = yes(call(proxy, "isActive"));
        out.setBoolean("online", online);
        if (proxy != null) Hud.put(out, "aeIdle", online ? call(proxy, "getIdlePowerUsage") : 0);
        if (is(part, ASSEMBLER) && yes(call(part, "isActive"))) {
            MachineHud.putFraction(out, call(part, "getWork"), call(part, "getWorkPerJob"));
            Hud.put(out, "jobs", call(part, "getJobCount"));
            Object cost = call(part, "getEnergyCost");
            Object rate = call(part, "getWorkRate");
            if (MachineHud.finite(cost) && MachineHud.finite(rate)) {
                Hud.put(out, "aeWorkLimit", ((Number)cost).doubleValue() * ((Number)rate).doubleValue());
            }
        }
        Object grid = call(part, "aeGrid");
        Object network = grid instanceof Optional ? ((Optional<?>)grid).orElse(null) : null;
        if (!Ae2Details.canBuild(context, network instanceof IGrid ? (IGrid)network : null)) return;
        if (is(part, BUS)) {
            inventory(out, "patterns", call(part, "getPatternInventory"));
            inventory(out, "input", call(part, "getExportInventory"));
            inventory(out, "output", call(part, "getImportInventory"));
        } else if (is(part, MAINTAINER)) {
            inventory(out, "output", get(part, "results"));
        } else if (is(part, ASSEMBLER)) {
            inventory(out, "input", call(part, "getCraftingBuffer"));
            inventory(out, "output", get(part, "outputBuffer"));
            inventory(out, "patterns", call(tile, "getPatternInventory"));
        }
    }

    private static void inventory(NBTTagCompound out, String key, Object handler) {
        NBTTagList stacks = new NBTTagList();
        MachineHud.inventory(stacks, handler);
        if (!stacks.isEmpty()) out.setTag(key, stacks);
    }

    private static void drawProgress(NBTTagCompound data, IGemmaTooltip tip) {
        MachineHud.progress(data, tip);
        if (data.hasKey("jobs", 99)) Hud.row(tip, "lazy.jobs", Hud.number(data.getInteger("jobs")));
    }

    private static void drawUsage(NBTTagCompound data, IGemmaTooltip tip) {
        MachineHud.drawUsage(data, tip, "FE/t");
        if (data.hasKey("online", 99)) Hud.statusLine(tip, data.getBoolean("online"), "ae2.online", "ae2.offline");
        if (data.hasKey("aeIdle", 99)) {
            tip.addLine(Hud.text("lazy.idle_draw", Hud.POWER_CONSUMPTION, Hud.amount(data.getDouble("aeIdle"))));
        }
        if (data.hasKey("aeWorkLimit", 99)) {
            tip.addLine(Hud.text("lazy.work_draw_limit", Hud.POWER_CONSUMPTION, Hud.amount(data.getDouble("aeWorkLimit"))));
        }
    }
}
