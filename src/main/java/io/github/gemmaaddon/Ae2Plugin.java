package io.github.gemmaaddon;

import appeng.api.networking.IGridConnection;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionHost;
import appeng.api.parts.IPart;
import appeng.api.parts.IPartHost;
import appeng.api.parts.SelectedPart;
import appeng.api.util.AECableType;
import appeng.core.AEConfig;
import appeng.core.features.AEFeature;
import appeng.parts.networking.PartCable;
import appeng.tile.misc.TileCondenser;
import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaPlugin;
import darktire.gemma.api.TargetContext;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.Vec3d;

@GemmaPlugin("appliedenergistics2")
public final class Ae2Plugin implements IGemmaPlugin {
    private static final String GROUP = "ae2uel";
    private static final ResourceLocation DATA = Hud.id(GROUP + "/network");
    private static final Class<?>[] TARGETS = { IActionHost.class, IPartHost.class, TileCondenser.class };

    private IGemmaCommonRegistrar config;

    @Override
    public void register(IGemmaCommonRegistrar registrar) {
        config = registrar;
        Hud.options(registrar, GROUP, "device_status", "cable_channels");
        Ae2Details.register(registrar);
        Hud.collectTiles(registrar, DATA, Ae2Plugin::read, TARGETS);
    }

    @Override
    public void registerClient(IGemmaClientRegistrar registrar) {
        Ae2Details.registerClient(registrar, config, DATA, TARGETS);
        Hud.show(registrar, GROUP, "device_status", DATA, 100, (data, tooltip) -> {
            if (!data.hasKey("active", 99)) return;
            boolean active = data.getBoolean("active");
            tooltip.addLine(Hud.text(active ? "ae2.online" : "ae2.offline", active ? Role.SUCCESS : Role.WARNING));
        }, TARGETS);
        Hud.show(registrar, GROUP, "cable_channels", DATA, 101, (data, tooltip) -> {
            if (data.getBoolean("channelsDisabled")) tooltip.addLine(Hud.text("ae2.channels_disabled", Role.INFO));
            else if (data.hasKey("capacity", 99)) tooltip.addLine(Hud.text("ae2.channels", Role.TITLE,
                    data.getInteger("used"), data.getInteger("capacity")));
        }, TARGETS);
    }

    private static void read(TargetContext context, TileEntity tile, NBTTagCompound data) {
        if (tile instanceof IPartHost) {
            Vec3d hit = context.getHitPosition();
            if (hit == null) return;
            IPartHost host = (IPartHost) tile;
            SelectedPart selection = host.selectPartGlobal(hit);
            IPart part = selection.part;
            if (part == null) return;
            IGridNode node = part.getGridNode();
            Ae2Details.read(context, part, node, data);
            if (part instanceof PartCable) {
                PartCable cable = (PartCable) part;
                data.setBoolean("active", node != null && node.isActive());
                readCable(cable, node, data);
            } else if (part instanceof IActionHost || node != null) {
                data.setBoolean("active", node != null && node.isActive());
            }
        } else if (tile instanceof IActionHost) {
            IGridNode node = ((IActionHost) tile).getActionableNode();
            Ae2Details.read(context, tile, node, data);
            data.setBoolean("active", node != null && node.isActive());
        } else if (tile instanceof TileCondenser && Ae2Details.canBuild(context, null)) {
            Ae2NetworkDetails.readDevice(context.getWorld(), tile, data);
        }
    }

    private static void readCable(PartCable cable, IGridNode node, NBTTagCompound data) {
        AECableType type = cable.getCableConnectionType();
        if (type != AECableType.SMART && type != AECableType.DENSE_SMART) return;
        AEConfig config = AEConfig.instance();
        if (!config.isFeatureEnabled(AEFeature.CHANNELS)) {
            data.setBoolean("channelsDisabled", true);
            return;
        }
        int capacity = type == AECableType.DENSE_SMART ? config.getDenseChannelCapacity() : config.getNormalChannelCapacity();
        // AE2's cable snapshot counts the maximum on any connection. Adding both ends would double-count channels.
        int used = 0;
        if (node != null) for (IGridConnection connection : node.getConnections()) {
            used = Math.max(used, connection.getUsedChannels());
        }
        data.setInteger("used", used);
        data.setInteger("capacity", capacity);
        data.setInteger("free", Math.max(0, capacity - used));
    }
}
