package io.github.gemmaaddon;

import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaPlugin;
import net.minecraft.block.properties.PropertyInteger;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.ResourceLocation;

@GemmaPlugin("thaumicwonders")
public final class WondersPlugin implements IGemmaPlugin {
    private static final String GROUP = "thaumicwonders";
    private static final String BASE = "com.verdantartifice.thaumicwonders.common.";
    private static final String CAP = BASE + "blocks.devices.BlockFluxCapacitor", DIST = BASE + "tiles.devices.TileFluxDistiller";
    private static final ResourceLocation DATA = Hud.id(GROUP + "/flux");

    @Override public void register(IGemmaCommonRegistrar registrar) {
        Hud.options(registrar, GROUP, "flux");
        Hud.collectTargets(registrar, DATA, (ctx, target, n) -> {
            IBlockState state = ctx.getBlockState();
            if (state == null) return;
            if (ReadAccess.is(state.getBlock(), CAP)) {
                Object value = ReadAccess.get(state.getBlock().getClass(), "CHARGE");
                if (value instanceof PropertyInteger && state.getPropertyKeys().contains(value)) {
                    PropertyInteger charge = (PropertyInteger)value;
                    n.setInteger("flux", state.getValue(charge));
                    n.setInteger("capacity", charge.getAllowedValues().stream().mapToInt(Integer::intValue).max().orElse(10));
                }
            } else if (ReadAccess.is(ctx.getTileEntity(), DIST)) {
                Hud.put(n, "flux", ReadAccess.call(ctx.getTileEntity(), "getCharge"));
                Hud.put(n, "capacity", ReadAccess.get(ctx.getTileEntity().getClass(), "MAX_CHARGE"));
            }
        }, ReadAccess.types(CAP, DIST));
    }

    @Override public void registerClient(IGemmaClientRegistrar registrar) {
        Hud.show(registrar, GROUP, "flux", DATA, 130, (n, t) -> {
            if (n.hasKey("flux", 99) && n.getInteger("capacity") > 0)
                t.addLine(Hud.slot("tw_flux", "wonders.flux", "", 0xFF874FC4, n.getInteger("flux"), n.getInteger("capacity")));
        }, ReadAccess.types(CAP, DIST));
    }
}
