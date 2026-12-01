package io.github.gemmaaddon;

import appeng.api.AEApi;
import appeng.api.config.Settings;
import appeng.api.config.Upgrades;
import appeng.api.implementations.IUpgradeableHost;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridConnection;
import appeng.api.networking.IGridNode;
import appeng.api.util.IConfigManager;
import appeng.core.AEConfig;
import appeng.core.features.AEFeature;
import appeng.helpers.DualityInterface;
import appeng.helpers.IInterfaceHost;
import appeng.helpers.IPriorityHost;
import appeng.me.cache.P2PCache;
import appeng.parts.p2p.PartP2PTunnel;
import appeng.parts.p2p.PartP2PTunnelME;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.tooltip.IGemmaTooltip;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.Loader;

import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Live AE grid readings and read-only snapshots of configurable hosts and multipart devices. */
final class Ae2NetworkDetails {
    private static final String GROUP = Ae2Details.GROUP;
    private static final String PART = "appeng.parts.automation.", FLUID = "appeng.fluids.parts.";
    private static final List<String> DISPLAYED_SETTINGS = Arrays.asList("BLOCK", "UNLOCK", "INTERFACE_TERMINAL",
            "REDSTONE_CONTROLLED", "FUZZY_MODE", "CRAFT_ONLY", "SCHEDULING_MODE", "OPERATION_MODE", "FULLNESS_MODE",
            "ACCESS", "STORAGE_FILTER", "STICKY_MODE", "PLACE_BLOCK", "CONDENSER_OUTPUT");

    private Ae2NetworkDetails() {}

    static void register(IGemmaCommonRegistrar registrar) {
        Hud.options(registrar, GROUP, "p2p", "device_upgrades", "device_modes", "transfer_rate", "device_patterns", "device_priority");
        Hud.upgradeHold(registrar, GROUP, "device_upgrades");
    }

    static void registerClient(IGemmaClientRegistrar registrar, IGemmaCommonRegistrar config, ResourceLocation source, Class<?>... targets) {
        Hud.show(registrar, GROUP, "p2p", source, 103, Ae2NetworkDetails::showP2p, targets);
        Hud.show(registrar, GROUP, "device_patterns", source, 117, Ae2PatternDetails::show, targets);
        Hud.show(registrar, GROUP, "device_priority", source, 116, (n, tip) -> {
            if (n.hasKey("priority", 99)) Hud.row(tip, "ae2.priority", Hud.number(n.getInteger("priority")));
        }, targets);
        Hud.showUpgrades(registrar, config, GROUP, "device_upgrades", source, 118, MachineHud::upgrades, targets);
        Hud.show(registrar, GROUP, "device_modes", source, 119, Ae2NetworkDetails::showSettings, targets);
        Hud.show(registrar, GROUP, "transfer_rate", source, 120, Ae2NetworkDetails::showTransfer, targets);
    }

    static void readDevice(World world, Object target, NBTTagCompound data) {
        DualityInterface duality = target instanceof IInterfaceHost ? ((IInterfaceHost)target).getInterfaceDuality() : null;
        if (target instanceof IPriorityHost) data.setInteger("priority", ((IPriorityHost)target).getPriority());
        else if (duality != null) data.setInteger("priority", duality.getPriority());
        Ae2PatternDetails.read(world, target, duality, data);
        if (duality != null && Loader.isModLoaded("ae2fc")) readFluidCraft(duality, data);

        Object rawManager = ReadAccess.call(target, "getConfigManager");
        if (!(rawManager instanceof IConfigManager) && duality != null) rawManager = duality.getConfigManager();
        IUpgradeableHost upgrade = target instanceof IUpgradeableHost ? (IUpgradeableHost) target : null;
        if (rawManager instanceof IConfigManager) {
            IConfigManager manager = (IConfigManager)rawManager;
            Set<Settings> supported = manager.getSettings();
            NBTTagList modes = new NBTTagList();
            for (String setting : DISPLAYED_SETTINGS) {
                for (Settings key : supported) {
                    if (!key.name().equals(setting) || !installedFor(upgrade, key.name())) continue;
                    Object value = manager.getSetting(key);
                    if (!(value instanceof Enum)) continue;
                    NBTTagCompound row = new NBTTagCompound();
                    row.setString("setting", key.name());
                    row.setString("value", ((Enum<?>)value).name());
                    modes.appendTag(row);
                }
            }
            if (!modes.isEmpty()) data.setTag("modes", modes);
        }
        if (upgrade != null && !(target instanceof IInterfaceHost)) {
            NBTTagList items = new NBTTagList();
            MachineHud.inventory(items, upgrade.getInventoryByName("upgrades"));
            if (!items.isEmpty()) data.setTag("upgradeItems", items);
        }
        if (ReadAccess.is(target, PART + "PartSharedItemBus")) {
            Hud.put(data, "itemBudget", ReadAccess.call(target, "calculateItemsToSend"));
        } else if (ReadAccess.is(target, FLUID + "PartSharedFluidBus")) {
            Hud.put(data, "fluidBudget", ReadAccess.call(target, "calculateAmountToSend"));
        } else if (ReadAccess.is(target, "appeng.tile.storage.TileIOPort") && upgrade != null) {
            // TileIOPort.doWork's shared budget, normalized by the storage channel's scale.
            int speed = upgrade.getInstalledUpgrades(Upgrades.SPEED);
            long budget = speed >= 1 && speed <= 3 ? 256L << speed : 256L;
            data.setLong("itemBudget", budget);
            Class<?> fluid = ReadAccess.type("appeng.api.storage.channels.IFluidStorageChannel");
            Object scale = fluid == null ? null : ReadAccess.call(ReadAccess.call(AEApi.instance().storage(), "getStorageChannel", fluid), "transferFactor");
            if (scale instanceof Number) data.setLong("fluidBudget", budget * ((Number) scale).longValue());
        }
    }

    private static void readFluidCraft(DualityInterface duality, NBTTagCompound data) {
        // Unofficial builds attach FCDualityInterface directly; older ones use Ae2Reflect.
        Object packet = ReadAccess.call(duality, "isFluidPacket");
        Object splitting = ReadAccess.call(duality, "isAllowSplitting");
        if (!(packet instanceof Boolean) || !(splitting instanceof Boolean)) {
            Class<?> reflect = ReadAccess.type("com.glodblock.github.util.Ae2Reflect");
            if (!(packet instanceof Boolean)) packet = ReadAccess.call(reflect, "getFluidPacketMode", duality);
            if (!(splitting instanceof Boolean)) splitting = ReadAccess.call(reflect, "getSplittingMode", duality);
        }
        if (packet instanceof Boolean) data.setBoolean("fluidPacket", (Boolean)packet);
        if (splitting instanceof Boolean) data.setBoolean("allowSplitting", (Boolean)splitting);
    }

    private static boolean installedFor(IUpgradeableHost host, String setting) {
        if (host == null) return true;
        if ("REDSTONE_CONTROLLED".equals(setting)) return host.getInstalledUpgrades(Upgrades.REDSTONE) > 0;
        if ("FUZZY_MODE".equals(setting)) return host.getInstalledUpgrades(Upgrades.FUZZY) > 0;
        if ("CRAFT_ONLY".equals(setting)) return host.getInstalledUpgrades(Upgrades.CRAFTING) > 0;
        return true;
    }

    static void readP2p(PartP2PTunnel<?> part, IGrid grid, NBTTagCompound data) {
        short freq = part.getFrequency();
        data.setInteger("frequency", Short.toUnsignedInt(freq));
        data.setBoolean("output", part.isOutput());
        if (freq == 0 || grid == null) return;
        P2PCache cache = grid.getCache(P2PCache.class);
        if (cache == null) return;
        Iterable<?> inputs = cache.getInputs(freq, part.getClass());
        Iterable<?> outputs = cache.getOutputs(freq, part.getClass());
        int outputCount = 0;
        Set<IGridNode> activeOutputs = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<IGridConnection> links = Collections.newSetFromMap(new IdentityHashMap<>());
        boolean thisConnected = false, activeInput = false;
        int inputCount = 0;
        for (Object item : inputs) {
            if (!(item instanceof PartP2PTunnel)) continue;
            PartP2PTunnel<?> input = (PartP2PTunnel<?>)item;
            IGridNode node = input.getGridNode();
            boolean active = node != null && node.isActive();
            if (!active) continue;
            activeInput = true;
            inputCount++;
            if (input instanceof PartP2PTunnelME) {
                Object state = ReadAccess.get(input, "connection");
                Object map = ReadAccess.call(state, "getConnections");
                if (!(map instanceof Map)) continue;
                for (Map.Entry<?, ?> link : ((Map<?, ?>)map).entrySet()) {
                    Object connection = ReadAccess.call(link.getValue(), "getConnection");
                    if (!(connection instanceof IGridConnection) || !(link.getKey() instanceof IGridNode)) continue;
                    IGridNode output = (IGridNode)link.getKey();
                    if (!output.isActive()) continue;
                    links.add((IGridConnection)connection);
                    activeOutputs.add(output);
                    if (part == input || part.getGridNode() == output) thisConnected = true;
                }
            }
        }
        for (Object item : outputs) {
            if (!(item instanceof PartP2PTunnel)) continue;
            outputCount++;
            IGridNode output = ((PartP2PTunnel<?>)item).getGridNode();
            if (!(part instanceof PartP2PTunnelME) && activeInput && output != null && output.isActive()) {
                activeOutputs.add(output);
                if (part == item || (!part.isOutput() && part.getGridNode() != null && part.getGridNode().isActive())) thisConnected = true;
            }
        }
        data.setInteger("outputs", outputCount);
        data.setInteger("activeOutputs", activeOutputs.size());
        data.setBoolean("connected", thisConnected);
        if (part instanceof PartP2PTunnelME && AEConfig.instance().isFeatureEnabled(AEFeature.CHANNELS)) {
            long used = 0;
            for (IGridConnection link : links) used += Math.max(0, link.getUsedChannels());
            data.setLong("p2pChannels", used);
            data.setLong("p2pCapacity", (long)Math.max(1, inputCount) * AEConfig.instance().getDenseChannelCapacity());
        }
    }

    private static void showP2p(NBTTagCompound n, IGemmaTooltip tip) {
        if (!n.hasKey("frequency", 99)) return;
        int frequency = n.getInteger("frequency");
        Hud.row(tip, "ae2.p2p.frequency", frequency == 0 ? Hud.tr("ae2.link.unbound") : String.format(Locale.ROOT, "%04X", frequency));
        Hud.row(tip, "ae2.p2p.state", Hud.tr(n.getBoolean("output") ? "ae2.link.output" : "ae2.link.input"),
                Hud.tr(n.getBoolean("connected") ? "ae2.link.connected" : "ae2.link.disconnected"));
        Hud.row(tip, "ae2.p2p.outputs", n.getInteger("outputs"), n.getInteger("activeOutputs"));
        if (n.hasKey("p2pCapacity", 99)) Hud.row(tip, "ae2.total_channels", n.getLong("p2pChannels"), n.getLong("p2pCapacity"));
    }

    static void showTransfer(NBTTagCompound n, IGemmaTooltip tip) {
        if (n.hasKey("itemBudget", 99)) Hud.row(tip, "ae2.transfer.items", Hud.number(n.getLong("itemBudget")));
        if (n.hasKey("fluidBudget", 99)) Hud.row(tip, "ae2.transfer.fluid", Hud.number(n.getLong("fluidBudget")));
    }

    static void showSettings(NBTTagCompound n, IGemmaTooltip tip) {
        NBTTagList rows = n.getTagList("modes", 10);
        for (int i = 0; i < rows.tagCount(); i++) {
            NBTTagCompound row = rows.getCompoundTagAt(i);
            String setting = row.getString("setting"), value = row.getString("value");
            if (!DISPLAYED_SETTINGS.contains(setting)) continue;
            Hud.row(tip, "ae2.mode", Hud.tr("ae2.setting." + setting.toLowerCase(Locale.ROOT)),
                    Hud.tr("ae2.value." + setting.toLowerCase(Locale.ROOT) + "." + value.toLowerCase(Locale.ROOT)));
        }
        showFluidCraftMode(n, tip, "fluidPacket", "ae2.fluid_packet", "fake_packet", "real_fluid");
        showFluidCraftMode(n, tip, "allowSplitting", "ae2.fluid_splitting", "allow_splitting", "prevent_splitting");
    }

    private static void showFluidCraftMode(NBTTagCompound data, IGemmaTooltip tip, String key, String label,
                                           String yes, String no) {
        if (data.hasKey(key, 1)) Hud.row(tip, "ae2.mode", Hud.tr(label),
                Hud.lang("ae2fc.tooltip." + (data.getBoolean(key) ? yes : no)));
    }
}
