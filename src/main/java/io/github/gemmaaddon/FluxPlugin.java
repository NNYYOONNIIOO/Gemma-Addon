package io.github.gemmaaddon;

import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaPlugin;
import net.minecraft.util.ResourceLocation;
import sonar.fluxnetworks.api.network.IFluxNetwork;
import sonar.fluxnetworks.common.tileentity.TileFluxCore;
import sonar.fluxnetworks.common.tileentity.TileFluxStorage;

@GemmaPlugin("fluxnetworks")
public final class FluxPlugin implements IGemmaPlugin {
    private static final String GROUP = "fluxnetworks";
    private static final ResourceLocation DATA = Hud.id("fluxnetworks/node");

    @Override public void register(IGemmaCommonRegistrar registrar) {
        Hud.options(registrar, GROUP, "network", "io", "settings");
        Hud.collect(registrar, DATA, TileFluxCore.class, (ctx, tile, data) -> {
            IFluxNetwork network = tile.getNetwork();
            boolean attached = network != null && !network.isInvalid();
            data.setBoolean("linked", attached);
            if (attached && (ctx.getPlayer() == null || !tile.canAccess(ctx.getPlayer()))) return;
            if (attached) Hud.put(data, "network", network.getNetworkName());
            Hud.put(data, "name", tile.getCustomName());
            data.setBoolean("storage", tile instanceof TileFluxStorage);
            data.setInteger("priority", tile.getRawPriority());
            data.setLong("limit", tile.getRawLimit());
            data.setBoolean("unlimited", tile.getDisableLimit());
            data.setBoolean("surge", tile.getSurgeMode());
            data.setBoolean("chunk", tile.isForcedLoading());
            data.setLong("change", tile.getTransferChange());
            data.setLong("buffer", tile.getTransferBuffer());
        });
    }

    @Override public void registerClient(IGemmaClientRegistrar registrar) {
        Class<?> type = TileFluxCore.class;
        Hud.show(registrar, GROUP, "network", DATA, 100, (n, t) -> {
            if (!n.getBoolean("linked")) Hud.row(t, "flux.unlinked");
            else if (n.hasKey("network")) Hud.row(t, "flux.network", n.getString("network"));
            if (n.hasKey("name")) Hud.row(t, "flux.name", n.getString("name"));
        }, type);
        Hud.show(registrar, GROUP, "io", DATA, 101, (n, t) -> {
            if (n.hasKey("change", 99)) {
                long change = n.getLong("change");
                if (n.getBoolean("storage")) Hud.row(t, "flux.net_io", (change > 0 ? "+" : "") + Hud.number(change));
                else Hud.row(t, "flux.io", Hud.number(Math.max(0, change)), Hud.number(change < 0 ? -change : 0));
            }
            if (n.hasKey("buffer", 99)) Hud.row(t, "flux.buffer", Hud.number(n.getLong("buffer")));
        }, type);
        Hud.show(registrar, GROUP, "settings", DATA, 102, (n, t) -> {
            if (n.hasKey("priority", 99)) Hud.row(t, "flux.priority", n.getInteger("priority"));
            if (n.getBoolean("unlimited")) Hud.row(t, "flux.unlimited");
            else if (n.hasKey("limit", 99)) Hud.row(t, "flux.limit", Hud.number(n.getLong("limit")));
            if (n.hasKey("surge", 99)) Hud.state(t, "flux.surge", n.getBoolean("surge"));
            if (n.hasKey("chunk", 99)) Hud.state(t, "flux.chunk", n.getBoolean("chunk"));
        }, type);
    }
}
