package io.github.gemmaaddon;

import appeng.api.AEApi;
import appeng.api.features.IGrinderRecipe;
import appeng.api.networking.IGridConnection;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionHost;
import appeng.core.AEConfig;
import appeng.core.features.AEFeature;
import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaDisplayProvider;
import darktire.gemma.api.IGemmaPlugin;
import darktire.gemma.api.TargetContext;
import darktire.gemma.api.storage.StorageChannel;
import darktire.gemma.api.storage.StorageGroup;
import darktire.gemma.api.storage.StorageMode;
import darktire.gemma.api.storage.StorageView;
import darktire.gemma.api.tooltip.TooltipContent;
import darktire.gemma.api.tooltip.IGemmaTooltip;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidTank;
import net.minecraftforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Set;

import static io.github.gemmaaddon.ReadAccess.call;
import static io.github.gemmaaddon.ReadAccess.get;

@GemmaPlugin("appliedenergistics2")
public final class Ae2MachinesPlugin implements IGemmaPlugin {
    private static final String GROUP = Ae2Details.GROUP, UX = Ae2Details.UX, STUFF = "ae2stuff";
    private static final String GRINDER = "appeng.tile.grindstone.TileGrinder", MISC = "appeng.tile.misc.";
    private static final String INSCRIBER = MISC + "TileInscriber", VIBRATION = MISC + "TileVibrationChamber", CONDENSER = MISC + "TileCondenser";
    private static final String NW = "net.bdew.ae2stuff.machines.wireless.TileWireless", HUB = NW + "Hub";
    private static final String ADV = "net.bdew.ae2stuff.machines.inscriber.TileInscriber";
    private static final ResourceLocation DATA = Hud.id("ae2uel/process"), STUFF_DATA = Hud.id("ae2stuff/info");
    private static final String CHAMBER = "com.ae2utilix.block.TileCrystalGrowthChamber";
    private static final ResourceLocation CHAMBER_DATA = Hud.id(UX + "/crystal_chamber"),
            CHAMBER_TANKS = Hud.id(UX + "/crystal_tanks"), CHAMBER_ITEMS = Hud.id(UX + "/crystal_items");
    private static final String[] TANKS = {"input", "output"};
    private Class<?>[] ae, stuff;
    private Class<?> chamber;
    private IGemmaCommonRegistrar config;

    @Override public void register(IGemmaCommonRegistrar registrar) {
        config = registrar;
        ae = ReadAccess.types(GRINDER, INSCRIBER, VIBRATION, CONDENSER);
        stuff = ReadAccess.types(NW, HUB, ADV);
        if (ae.length > 0) {
            Hud.options(registrar, GROUP, "progress");
            Hud.collectTiles(registrar, DATA, Ae2MachinesPlugin::readMachine, ae);
        }
        chamber = ReadAccess.type(CHAMBER);
        if (chamber != null) {
            Hud.options(registrar, UX, "crystal_progress", "crystal_tanks", "crystal_upgrades");
            Hud.upgradeHold(registrar, UX, "crystal_upgrades");
            Hud.collectTiles(registrar, CHAMBER_DATA, Ae2MachinesPlugin::readChamber, chamber);
            registrar.registerStorageProvider(CHAMBER_TANKS, chamber, StorageMode.REPLACE, StorageChannel.FLUID,
                    Ae2MachinesPlugin::chamberTanks);
            registrar.registerStorageProvider(CHAMBER_ITEMS, chamber, StorageMode.REPLACE, StorageChannel.INVENTORY,
                    Ae2MachinesPlugin::chamberItems);
        }
        if (stuff.length > 0) {
            Hud.options(registrar, STUFF, "wireless", "progress", "upgrades");
            Hud.upgradeHold(registrar, STUFF, "upgrades");
            Hud.collectTiles(registrar, STUFF_DATA, Ae2MachinesPlugin::readStuff, stuff);
        }
    }

    @Override public void registerClient(IGemmaClientRegistrar registrar) {
        if (ae.length > 0) {
            Hud.show(registrar, GROUP, "progress", DATA, 108, MachineHud::progress, ae);
        }
        if (chamber != null) {
            Hud.show(registrar, UX, "crystal_progress", CHAMBER_DATA, 108, MachineHud::progress, chamber);
            Hud.showUpgrades(registrar, config, UX, "crystal_upgrades", CHAMBER_DATA, 117, MachineHud::upgrades, chamber);
            registrar.registerDisplayProvider(IGemmaDisplayProvider.builder(CHAMBER_TANKS)
                    .enableKey(Hud.option(UX, "crystal_tanks"))
                    .tooltip((context, display) -> TooltipContent.storage(display, CHAMBER_TANKS, (group, view) -> {
                        FluidStack fluid = view.getFluid();
                        String label = "aeux.crystal.tank." + group;
                        // A chamber-specific type keeps the input/output label when Gemma resolves
                        // the fluid's default slot style. The fluid still drives its texture and fill.
                        String title = fluid == null ? "gemma_addon.hud." + label
                                : Hud.tr(label + "_filled", fluid.getLocalizedName()).getUnformattedText();
                        return TooltipContent.storage(view.withType(Hud.id(UX + "/tank_" + group)).withLabel(title));
                    })).build(), chamber);
        }
        if (stuff.length > 0) {
            Hud.show(registrar, STUFF, "progress", STUFF_DATA, 108, MachineHud::progress, stuff);
            Hud.show(registrar, STUFF, "wireless", STUFF_DATA, 105, Ae2MachinesPlugin::drawStuff, stuff);
            Hud.showUpgrades(registrar, config, STUFF, "upgrades", STUFF_DATA, 117, MachineHud::upgrades, stuff);
        }
    }

    private static boolean canViewChamber(TargetContext ctx, Object target) {
        IGridNode node = target instanceof IActionHost ? ((IActionHost)target).getActionableNode() : null;
        return Ae2Details.canBuild(ctx, node == null ? null : node.getGrid());
    }

    private static void readChamber(TargetContext ctx, TileEntity tile, NBTTagCompound out) {
        if (!canViewChamber(ctx, tile)) return;
        MachineHud.putFraction(out, call(tile, "getProgress"), call(tile, "getMaxProgress"));
        MachineHud.groupedUpgrades(out, call(tile, "getUpgradeInv"));
    }

    private static List<StorageGroup> chamberTanks(TargetContext ctx, Object chamber) {
        if (!canViewChamber(ctx, chamber)) return Collections.emptyList();
        List<StorageGroup> tanks = new ArrayList<>(2);
        String[] getters = {"getInputTank", "getOutputTank"};
        for (int i = 0; i < getters.length; i++) {
            Object raw = call(chamber, getters[i]);
            if (!(raw instanceof IFluidTank)) continue;
            IFluidTank tank = (IFluidTank)raw;
            int amount = tank.getFluidAmount(), capacity = tank.getCapacity();
            if (capacity > 0) tanks.add(new StorageGroup(TANKS[i], "",
                    StorageView.fluid(amount > 0 ? tank.getFluid() : null, amount, capacity)));
        }
        return tanks;
    }

    private static List<StorageGroup> chamberItems(TargetContext ctx, Object chamber) {
        if (!canViewChamber(ctx, chamber)) return Collections.emptyList();
        List<StorageView> items = new ArrayList<>();
        int offset = 0;
        for (String getter : new String[]{"getInputInv", "getOutputInv"}) {
            Object raw = call(chamber, getter);
            if (!(raw instanceof IItemHandler)) continue;
            IItemHandler inv = (IItemHandler)raw;
            for (int slot = 0; slot < inv.getSlots(); slot++) {
                ItemStack stack = inv.getStackInSlot(slot);
                if (!stack.isEmpty()) items.add(StorageView.item(stack).at(offset + slot));
            }
            offset += inv.getSlots();
        }
        return Collections.singletonList(new StorageGroup("items", "", items));
    }

    private static void readMachine(TargetContext ctx, TileEntity tile, NBTTagCompound data) {
        if (ReadAccess.is(tile, INSCRIBER)) {
            MachineHud.putFraction(data, call(tile, "getProcessingTime"), call(tile, "getMaxProcessingTime"));
        } else if (ReadAccess.is(tile, GRINDER)) {
            Object inv = call(tile, "getInternalInventory");
            if (!(inv instanceof IItemHandler)) return;
            ItemStack inProcess = ((IItemHandler)inv).getStackInSlot(6);
            if (!inProcess.isEmpty()) {
                IGrinderRecipe recipe = AEApi.instance().registries().grinder().getRecipeForInput(inProcess);
                if (recipe != null) MachineHud.putFraction(data, get(tile, "points"), recipe.getRequiredTurns());
            } else data.setDouble("work", 0);
        } else if (ReadAccess.is(tile, VIBRATION)) {
            Number current = ReadAccess.number(MachineHud.value(tile, "getBurnTime", "burnTime"));
            Number max = ReadAccess.number(MachineHud.value(tile, "getMaxBurnTime", "maxBurnTime"));
            if (current != null && max != null && current.doubleValue() > 0) MachineHud.putFraction(data, max.doubleValue() - current.doubleValue(), max);
            else data.setDouble("work", 0);
        } else if (ReadAccess.is(tile, CONDENSER)) {
            MachineHud.putFraction(data, MachineHud.value(tile, "getStoredPower", "storedPower"), call(tile, "getRequiredPower"));
        }
    }

    private static void readStuff(TargetContext ctx, TileEntity tile, NBTTagCompound data) {
        if (ReadAccess.is(tile, ADV)) {
            MachineHud.putFraction(data, call(call(tile, "progress"), "value"), 1);
            Object node = call(tile, "getNode");
            if (Ae2Details.canBuild(ctx, node instanceof IGridNode ? ((IGridNode)node).getGrid() : null)) {
                NBTTagList items = new NBTTagList();
                Object upgrades = call(tile, "upgrades");
                Object slots = call(upgrades, "getSizeInventory");
                if (slots instanceof Number) for (int i = 0; i < Math.min(18, ((Number)slots).intValue()); i++) {
                    Object stack = call(upgrades, "getStackInSlot", i);
                    if (!(stack instanceof ItemStack)) stack = call(upgrades, "func_70301_a", i);
                    if (stack instanceof ItemStack) Hud.stack(items, (ItemStack)stack);
                }
                if (!items.isEmpty()) data.setTag("upgradeItems", items);
            }
            return;
        }
        int capacity = AEConfig.instance().getDenseChannelCapacity();
        boolean enabled = AEConfig.instance().isFeatureEnabled(AEFeature.CHANNELS);
        if (ReadAccess.is(tile, HUB)) {
            Set<Object> bound = new HashSet<>();
            Set<IGridConnection> active = Collections.newSetFromMap(new IdentityHashMap<>());
            Object links = call(tile, "links");
            if (links instanceof Object[]) for (Object link : (Object[]) links) {
                Object value = call(link, "value");
                if (ReadAccess.yes(call(link, "isDefined"))) {
                    Object pos = call(value, "get");
                    if (pos != null) bound.add(pos);
                }
            }
            Object nodes = call(tile, "connectionsList");
            if (nodes instanceof Object[]) for (Object endpoint : (Object[])nodes) {
                if (endpoint instanceof TileEntity) bound.add(((TileEntity)endpoint).getPos());
                Object connection = call(endpoint, "connection");
                if (connection instanceof IGridConnection) active.add((IGridConnection)connection);
            }
            data.setInteger("wirelessLinks", bound.size());
            Hud.put(data, "maxLinks", call(tile, "getNumMaxLinks"));
            long used = 0;
            for (IGridConnection connection : active) used += Math.max(0, connection.getUsedChannels());
            if (enabled) {
                data.setLong("channels", used);
                data.setLong("capacity", (long)capacity * active.size());
            }
        } else if (ReadAccess.is(tile, NW)) {
            Hud.put(data, "bound", call(tile, "isLinked"));
            Object connection = call(tile, "connection");
            data.setBoolean("linked", connection instanceof IGridConnection);
            if (enabled && connection instanceof IGridConnection) {
                data.setLong("channels", ((IGridConnection)connection).getUsedChannels());
                data.setLong("capacity", capacity);
            }
        }
    }

    private static void drawStuff(NBTTagCompound n, IGemmaTooltip tip) {
        if (n.hasKey("bound", 99)) {
            boolean bound = n.getBoolean("bound");
            Hud.statusLine(tip, bound, "ae2stuff.bound", "ae2stuff.unbound");
            if (bound) Hud.statusLine(tip, n.getBoolean("linked"), "ae2stuff.linked", "ae2stuff.not_linked");
        }
        if (n.hasKey("wirelessLinks", 99)) Hud.row(tip, "ae2stuff.links", n.getInteger("wirelessLinks"), n.getInteger("maxLinks"));
        if (n.hasKey("channels", 99)) {
            if (n.hasKey("wirelessLinks", 99)) Hud.row(tip, "ae2.total_channels", n.getLong("channels"), n.getLong("capacity"));
            else Hud.row(tip, "ae2.channels", n.getLong("channels"), Math.max(0, n.getLong("capacity") - n.getLong("channels")));
        }
    }
}
