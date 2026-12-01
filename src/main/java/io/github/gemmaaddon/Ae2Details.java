package io.github.gemmaaddon;

import appeng.api.AEApi;
import appeng.api.config.SecurityPermissions;
import appeng.api.implementations.IUpgradeableHost;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.CraftingItemList;
import appeng.api.networking.energy.IAEPowerStorage;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.storage.channels.IItemStorageChannel;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IItemList;
import appeng.helpers.IInterfaceHost;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.me.cluster.implementations.QuantumCluster;
import appeng.tile.crafting.TileCraftingTile;
import appeng.tile.networking.TileWireless;
import appeng.tile.qnb.TileQuantumBridge;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.TargetContext;
import darktire.gemma.api.tooltip.IGemmaContent;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import darktire.gemma.api.tooltip.IGemmaTooltip;
import darktire.gemma.api.tooltip.LayoutParams.Alignment;
import darktire.gemma.api.tooltip.TooltipLayout;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

final class Ae2Details {
    static final String GROUP = "ae2uel", UX = "ae2_utilix";
    static final ResourceLocation ALL_ENERGY = new ResourceLocation(Hud.option(GROUP, "all_energy"));
    static final ResourceLocation ENERGY_BLOCKS = new ResourceLocation(Hud.option(GROUP, "energy_blocks"));
    private static final ResourceLocation CPU_ITEM_LIMIT = new ResourceLocation(Hud.option(GROUP, "cpu_item_limit"));
    private static final int DEFAULT_CPU_ITEMS = 5, MIN_CPU_ITEMS = 3, MAX_CPU_ITEMS = 27;
    private static final int CPU_ITEMS_PER_ROW = 9;
    private static final String CALLER = "com.ae2utilix.block.TileMEChannelCaller";
    private static final String PHASE = "com.ae2utilix.block.IPhaseLinkHost";
    private static final String PHASE_CARD = "com.ae2utilix.item.ItemPhaseCard";
    static final List<String> DEFAULT_BLOCKS = Arrays.asList("appliedenergistics2:energy_cell", "appliedenergistics2:dense_energy_cell");

    static void register(IGemmaCommonRegistrar registrar) {
        Hud.options(registrar, GROUP, "energy", "cpu");
        registrar.addConfig(CPU_ITEM_LIMIT, DEFAULT_CPU_ITEMS, MIN_CPU_ITEMS, MAX_CPU_ITEMS);
        Hud.options(registrar, GROUP, "wireless", "quantum", "interface_upgrades");
        Hud.upgradeHold(registrar, GROUP, "interface_upgrades");
        Ae2NetworkDetails.register(registrar);
        Hud.options(registrar, UX, "channel_callers", "phase_link", "phase_card");
        registrar.addConfig(ALL_ENERGY, true, "config.provider.gemma_addon.ae2uel.all_energy");
        registrar.addConfig(ENERGY_BLOCKS, DEFAULT_BLOCKS, "config.provider.gemma_addon.ae2uel.energy_blocks");
    }

    static void registerClient(IGemmaClientRegistrar registrar, IGemmaCommonRegistrar config, ResourceLocation source, Class<?>... targets) {
        Ae2NetworkDetails.registerClient(registrar, config, source, targets);
        Hud.register(registrar, GROUP, "energy", 110, (ctx, display, tip) -> {
            NBTTagCompound n = Hud.data(display, source);
            if (n == null || !n.hasKey("ae_max", 99)) return;
            ResourceLocation block = display.getBlock() == null ? null : display.getBlock().getRegistryName();
            boolean all = config.isEnabled(ALL_ENERGY);
            if (!all && (block == null || config.getConfig(ENERGY_BLOCKS, DEFAULT_BLOCKS).stream()
                    .noneMatch(id -> block.toString().equals(id.trim())))) return;
            long capacity = Math.round(n.getDouble("ae_max") * 100);
            long stored = Math.round(n.getDouble("ae_energy") * 100);
            if (capacity > 0) {
                String current = Hud.amount(n.getDouble("ae_energy"));
                String max = Hud.amount(n.getDouble("ae_max"));
                tip.addLine(darktire.gemma.api.tooltip.TooltipContent.storage(darktire.gemma.api.storage.StorageView
                        .slot(Hud.id("ae_energy"), stored, capacity).withColor(0xFFAB7DFF)
                        .withText(Hud.tr("ae2.energy", current, max).getUnformattedText())));
            }
        }, targets);
        Hud.show(registrar, GROUP, "cpu", source, 114, (n, tip) -> {
            if (!n.hasKey("cpuBytes", 99)) return;
            Hud.row(tip, "ae2.cpu.capacity", Hud.number(n.getLong("cpuBytes")), n.getInteger("cpuParallel"));
            if (n.hasKey("cpuBusy", 99)) tip.addLine(Hud.text(n.getBoolean("cpuBusy") ? "ae2.cpu.working" : "ae2.cpu.sleeping",
                    n.getBoolean("cpuBusy") ? Role.SUCCESS : Role.INFO));
            if (n.hasKey("cpuElapsed", 99)) Hud.row(tip, "ae2.cpu.elapsed", duration(n.getLong("cpuElapsed")));
            if (n.hasKey("cpuEta", 99)) Hud.row(tip, "ae2.cpu.eta", duration(n.getLong("cpuEta")));
            Hud.countedStacks(tip, n, "cpuOutput", "ae2.cpu.output");
            int limit = config.getConfig(CPU_ITEM_LIMIT, DEFAULT_CPU_ITEMS);
            showCpuInventory(tip, n, Math.max(MIN_CPU_ITEMS, Math.min(MAX_CPU_ITEMS, limit)));
        }, targets);
        Hud.show(registrar, GROUP, "wireless", source, 115, (n, tip) -> {
            if (!n.hasKey("wirelessRange", 99)) return;
            Hud.row(tip, "ae2.wireless.range", Hud.amount(n.getDouble("wirelessRange")));
            if (n.hasKey("wirelessUse", 99)) {
                tip.addLine(Hud.text("ae2.wireless.power", Hud.POWER_CONSUMPTION, Hud.amount(n.getDouble("wirelessUse"))));
            }
        }, targets);
        Hud.show(registrar, GROUP, "quantum", source, 116, (n, tip) -> {
            if (!n.hasKey("singularity")) return;
            Hud.row(tip, n.getBoolean("singularityUuid") ? "ae2.quantum.uuid" : "ae2.quantum.frequency", n.getString("singularity"));
            tip.addLine(Hud.text(n.getBoolean("matched") ? "ae2.quantum.matched" : "ae2.quantum.unmatched",
                    n.getBoolean("matched") ? Role.SUCCESS : Role.WARNING));
        }, targets);
        Hud.showUpgrades(registrar, config, GROUP, "interface_upgrades", source, 117,
                (n, tip) -> MachineHud.upgrades(n, tip, "interfaceUpgrades"), targets);
        Hud.show(registrar, UX, "phase_card", source, 118, (n, tip) -> {
            NBTTagList faces = n.getTagList("phaseFaces", 8);
            for (int i = 0; i < faces.tagCount(); i++) Hud.row(tip, "aeux.phase.card", Hud.lang("ae2_utilix.direction." + faces.getStringTagAt(i)));
        }, targets);
        Hud.show(registrar, UX, "phase_link", source, 119, (n, tip) -> {
            if (!n.hasKey("phasePos", 99)) return;
            BlockPos pos = BlockPos.fromLong(n.getLong("phasePos"));
            Hud.row(tip, "aeux.phase.link", n.getInteger("phaseDim"), pos.getX(), pos.getY(), pos.getZ());
            if (n.hasKey("phaseSide")) Hud.row(tip, "aeux.phase.side", Hud.lang("ae2_utilix.direction." + n.getString("phaseSide")));
        }, targets);
        Hud.show(registrar, UX, "channel_callers", source, 120, (n, tip) -> {
            if (!n.hasKey("callerStatus", 99)) return;
            String idRoot = "item.ae2_utilix.me_channel_caller.tooltip.";
            tip.addLine(darktire.gemma.api.tooltip.TooltipContent.text(n.hasKey("callerId")
                    ? Hud.lang(idRoot + "id", n.getString("callerId")) : Hud.lang(idRoot + "unbound"), Role.TITLE));
            int used = n.getInteger("callerUsed"), max = n.getInteger("callerMax"), status = n.getInteger("callerStatus");
            int reason = n.getInteger("callerReason");
            String state = status == 1 ? "connected" : status == 0 ? "off" : reason == 2 ? "overloaded" : reason == 3 ? "ambiguous" : "missing";
            tip.addLine(Hud.text("aeux.channel." + state, status == 1 ? Role.SUCCESS : status == 0 ? Role.TITLE : Role.WARNING));
            // Utilix endpoints show spare channels first; UEL's smart cables keep their own order.
            if (max > 0) Hud.row(tip, "aeux.channel.transfer", Math.max(0, max - used), used);
        }, targets);
    }

    static void read(TargetContext ctx, Object target, IGridNode node, NBTTagCompound data) {
        IGrid grid = node == null ? null : node.getGrid();
        double stored = 0, max = 0;
        if (target instanceof IAEPowerStorage) {
            IAEPowerStorage local = (IAEPowerStorage)target;
            stored = local.getAECurrentPower();
            max = local.getAEMaxPower();
        }
        if (!(max > 0) && grid != null) {
            IEnergyGrid energy = grid.getCache(IEnergyGrid.class);
            if (energy != null) { stored = energy.getStoredPower(); max = energy.getMaxStoredPower(); }
        }
        if (Double.isFinite(stored) && Double.isFinite(max) && max > 0) {
            data.setDouble("ae_energy", Math.max(0, stored));
            data.setDouble("ae_max", max);
        }
        if (target instanceof TileWireless) {
            TileWireless tile = (TileWireless)target;
            data.setDouble("wirelessRange", tile.getRange());
            Hud.put(data, "wirelessUse", ReadAccess.call(ReadAccess.call(tile, "getProxy"), "getIdlePowerUsage"));
        }
        if (target instanceof appeng.parts.p2p.PartP2PTunnel) Ae2NetworkDetails.readP2p((appeng.parts.p2p.PartP2PTunnel<?>)target, grid, data);
        boolean readConfig = canBuild(ctx, grid);
        if (readConfig) Ae2NetworkDetails.readDevice(ctx.getWorld(), target, data);
        if (target instanceof TileCraftingTile) {
            Object cluster = ((TileCraftingTile)target).getCluster();
            if (cluster instanceof CraftingCPUCluster) readCpu((CraftingCPUCluster)cluster, data, readConfig);
        }
        if (readConfig && target instanceof TileQuantumBridge) readQuantum((TileQuantumBridge)target, data);
        if (readConfig && target instanceof IUpgradeableHost) readUpgrades((IUpgradeableHost)target, data);
        if (readConfig && ReadAccess.is(target, PHASE)) {
            Object pos = ReadAccess.call(target, "getLinkPos");
            if (pos instanceof BlockPos) {
                data.setLong("phasePos", ((BlockPos)pos).toLong());
                Hud.put(data, "phaseDim", ReadAccess.call(target, "getLinkDimension"));
                Object facing = ReadAccess.call(target, "getLinkFace");
                if (facing instanceof EnumFacing) data.setString("phaseSide", ((EnumFacing)facing).getName());
            }
        }
        if (readConfig && ReadAccess.is(target, CALLER)) {
            Object uuid = ReadAccess.call(target, "getChannelId");
            if (uuid != null) data.setString("callerId", uuid.toString());
            Hud.put(data, "callerStatus", ReadAccess.call(target, "getStatus"));
            Hud.put(data, "callerReason", ReadAccess.call(target, "getStatusReason"));
            Hud.put(data, "callerUsed", ReadAccess.call(target, "getRemoteChannels"));
            Hud.put(data, "callerMax", ReadAccess.call(target, "getMaxChannels"));
        }
    }

    static boolean canBuild(TargetContext ctx, IGrid grid) {
        if (ctx.getPlayer() == null) return false;
        ISecurityGrid security = grid == null ? null : grid.getCache(ISecurityGrid.class);
        return security == null || security.hasPermission(ctx.getPlayer(), SecurityPermissions.BUILD);
    }

    private static void readUpgrades(IUpgradeableHost host, NBTTagCompound out) {
        IItemHandler inv = host.getInventoryByName("upgrades");
        if (inv == null) return;
        NBTTagList upgrades = new NBTTagList(), faces = new NBTTagList();
        for (int i = 0; i < Math.min(64, inv.getSlots()); i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            if (host instanceof IInterfaceHost) Hud.stack(upgrades, stack);
            if (ReadAccess.is(stack.getItem(), PHASE_CARD)) {
                Object dir = ReadAccess.call(stack.getItem().getClass(), "getFace", stack);
                if (dir instanceof EnumFacing) faces.appendTag(new net.minecraft.nbt.NBTTagString(((EnumFacing)dir).getName()));
            }
        }
        if (!upgrades.isEmpty()) out.setTag("interfaceUpgrades", upgrades);
        if (!faces.isEmpty()) out.setTag("phaseFaces", faces);
    }

    private static void readCpu(CraftingCPUCluster cluster, NBTTagCompound out, boolean readJob) {
        out.setLong("cpuBytes", cluster.getAvailableStorage());
        // AE2 budgets one base operation plus the co-processors' contribution.
        out.setInteger("cpuParallel", 1 + cluster.getCoProcessors());
        if (!readJob) return;
        Boolean busy = cpuBusy(cluster);
        if (busy != null) out.setBoolean("cpuBusy", busy);
        if (Boolean.TRUE.equals(busy)) {
            long sampledElapsed = Math.max(0, cluster.getElapsedTime());
            Number lastSample = ReadAccess.number(ReadAccess.get(cluster, "lastTime"));
            long elapsed = lastSample == null || lastSample.longValue() == 0 ? sampledElapsed
                    : sampledElapsed + Math.max(0, System.nanoTime() - lastSample.longValue());
            long remaining = Math.max(0, cluster.getRemainingItemCount());
            long done = cluster.getStartItemCount() - remaining;
            out.setLong("cpuElapsed", elapsed / 1000000000L);
            if (elapsed > 0 && done > 0 && remaining > 0)
                out.setLong("cpuEta", (long) Math.ceil(elapsed / 1e9 * remaining / done));
            NBTTagList outputs = new NBTTagList();
            if (cluster.getFinalOutput() != null) writeCounted(outputs, cluster.getFinalOutput());
            out.setTag("cpuOutput", outputs);
        }
        IItemList<IAEItemStack> items = AEApi.instance().storage().getStorageChannel(IItemStorageChannel.class).createList();
        cluster.getListOfItem(items, CraftingItemList.STORAGE);
        NBTTagList payload = new NBTTagList();
        int more = 0;
        for (IAEItemStack item : items) {
            if (item == null || item.getStackSize() <= 0) continue;
            if (payload.tagCount() >= MAX_CPU_ITEMS) {
                more++;
                continue;
            }
            writeCounted(payload, item);
        }
        out.setTag("cpuItems", payload);
        out.setInteger("cpuMore", more);
    }

    private static void showCpuInventory(IGemmaTooltip tip, NBTTagCompound data, int limit) {
        NBTTagList items = data.getTagList("cpuItems", 10);
        List<IGemmaContent> icons = new ArrayList<>(Math.min(items.tagCount(), limit));
        int hidden = data.getInteger("cpuMore");
        for (int i = 0; i < items.tagCount(); i++) {
            NBTTagCompound tag = items.getCompoundTagAt(i);
            ItemStack stack = new ItemStack(tag);
            if (stack.isEmpty()) continue;
            if (icons.size() < limit) {
                icons.add(Hud.countedItem(stack, Hud.stackCount(tag, stack)));
            } else {
                hidden++;
            }
        }
        if (!icons.isEmpty()) {
            int rowCount = (icons.size() + CPU_ITEMS_PER_ROW - 1) / CPU_ITEMS_PER_ROW;
            IGemmaContent[][] rows = new IGemmaContent[rowCount][];
            for (int i = 0; i < rowCount; i++) {
                int start = i * CPU_ITEMS_PER_ROW;
                int end = Math.min(start + CPU_ITEMS_PER_ROW, icons.size());
                IGemmaContent label = i == 0 ? Hud.text("ae2.cpu.item", Role.TITLE) : TooltipLayout.space(0, 0);
                rows[i] = new IGemmaContent[]{label, TooltipLayout.row(icons.subList(start, end).toArray(new IGemmaContent[0])).gap(2)};
            }
            tip.addLine(TooltipLayout.table(rows).gaps(3, 0).align(Alignment.START, Alignment.CENTER));
        }
        if (hidden > 0) Hud.row(tip, "common.more", hidden);
    }

    private static void writeCounted(NBTTagList list, IAEItemStack item) {
        ItemStack stack = item.createItemStack();
        if (stack.isEmpty()) return;
        NBTTagCompound tag = stack.writeToNBT(new NBTTagCompound());
        tag.setByte("Count", (byte)1);
        tag.setLong("gemmaCount", item.getStackSize());
        list.appendTag(tag);
    }

    private static Boolean cpuBusy(CraftingCPUCluster cluster) {
        // UEL's isBusy() prunes tasks and updates its clock. HUD polling must not change either.
        Object waiting = ReadAccess.get(cluster, "waitingFor");
        // UEL's size() counts meaningful entries without its cleanup iterator.
        if (waiting instanceof IItemList && ((IItemList<?>) waiting).size() > 0) return true;
        Object tasks = ReadAccess.get(cluster, "tasks");
        if (!(tasks instanceof Map)) return null;
        for (Object progress : ((Map<?, ?>) tasks).values()) {
            Number left = ReadAccess.number(ReadAccess.get(progress, "value"));
            if (left == null) return null;
            if (left.longValue() > 0) return true;
        }
        return waiting instanceof IItemList ? false : null;
    }

    private static String duration(long seconds) {
        return seconds >= 3600 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                : String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    private static void readQuantum(TileQuantumBridge tile, NBTTagCompound out) {
        long id = tile.getQEFrequency();
        if (id == 0) return;
        NBTTagCompound tag = tile.getInternalInventory().getStackInSlot(0).getTagCompound();
        if (tag != null && tag.hasUniqueId("UUID")) {
            out.setString("singularity", tag.getUniqueId("UUID").toString());
            out.setBoolean("singularityUuid", true);
        } else out.setString("singularity", Long.toString(id));
        Object cluster = tile.getCluster();
        Number other = ReadAccess.number(ReadAccess.get(cluster, "otherSide"));
        Object paired = other == null || other.longValue() == 0 ? null : AEApi.instance().registries().locatable().getLocatableBy(other.longValue());
        out.setBoolean("matched", paired instanceof QuantumCluster && paired != cluster && ((QuantumCluster)paired).getCenter() != null);
    }
}

