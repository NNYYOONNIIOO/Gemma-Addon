package io.github.gemmaaddon;

import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaPlugin;
import darktire.gemma.api.storage.StorageView;
import darktire.gemma.api.tooltip.TooltipContent;
import net.minecraft.util.ResourceLocation;

@GemmaPlugin("ic2")
public final class IndustrialPlugin implements IGemmaPlugin {
    private static final String GROUP = "ic2", SOLAR = "advanced_solar_panels";
    private static final String COMPONENT = "ic2.core.block.comp.Energy";
    private static final String PANEL = "com.chocohead.advsolar.tiles.TileEntitySolarPanel";
    private static final ResourceLocation DATA = Hud.id("ic2/energy");
    private Class<?>[] targets;

    @Override public void register(IGemmaCommonRegistrar registrar) {
        targets = ReadAccess.types("ic2.core.block.TileEntityBlock", PANEL);
        Hud.options(registrar, GROUP, "energy", "voltage");
        if (ReadAccess.type(PANEL) != null) Hud.options(registrar, SOLAR, "generation");
        Hud.collectTiles(registrar, DATA, (ctx, tile, n) -> {
            Class<?> component = ReadAccess.type(COMPONENT);
            Object energy = component == null ? null : ReadAccess.call(tile, "getComponent", component);
            if (energy == null) energy = ReadAccess.get(tile, "energy");
            Number amount = MekanismPlugin.first(ReadAccess.call(energy, "getEnergy"), ReadAccess.call(tile, "getStored"));
            Number capacity = MekanismPlugin.first(ReadAccess.call(energy, "getCapacity"), ReadAccess.call(tile, "getCapacity"));
            Number in = MekanismPlugin.first(ReadAccess.call(tile, "getSinkTier"), ReadAccess.call(energy, "getSinkTier"));
            Number out = MekanismPlugin.first(ReadAccess.call(tile, "getSourceTier"), ReadAccess.call(energy, "getSourceTier"));
            if (ReadAccess.is(tile, PANEL)) {
                amount = MekanismPlugin.first(ReadAccess.get(tile, "storage"));
                capacity = MekanismPlugin.first(ReadAccess.get(tile, "maxStorage"));
                String state = ReadAccess.enumName(ReadAccess.get(tile, "active"));
                Object power = state.equals("DAY") ? ReadAccess.get(tile, "dayPower") : state.equals("NIGHT") ? ReadAccess.get(tile, "nightPower") : null;
                if (power == null) {
                    Object metric = ReadAccess.call(tile, "getOutput");
                    if (metric != null) try { power = Double.parseDouble(metric.toString()); } catch (NumberFormatException ignored) { }
                }
                if (power != null) Hud.put(n, "solar", power);
            }
            if (amount != null && capacity != null && capacity.doubleValue() > 0) {
                Hud.put(n, "energy", amount);
                Hud.put(n, "capacity", capacity);
            }
            if (in != null && in.intValue() > 0) n.setInteger("sink", in.intValue());
            if (out != null && out.intValue() > 0) n.setInteger("source", out.intValue());
        }, targets);
    }

    @Override public void registerClient(IGemmaClientRegistrar registrar) {
        Hud.show(registrar, GROUP, "energy", DATA, 112, (n, tip) -> {
            double energy = n.getDouble("energy"), cap = n.getDouble("capacity");
            long max = Math.round(cap * 100);
            if (max > 0) tip.addLine(TooltipContent.storage(StorageView.slot(Hud.id("eu_energy"), Math.round(energy * 100), max)
                    .withColor(0xFFDB544D).withText(Hud.tr("ic2.energy", Hud.amount(energy), Hud.amount(cap)).getUnformattedText())));
        }, targets);
        Hud.show(registrar, GROUP, "voltage", DATA, 113, (n, tip) -> {
            if (n.hasKey("sink", 99)) voltage(tip, "ic2.sink", n.getInteger("sink"));
            if (n.hasKey("source", 99)) voltage(tip, "ic2.source", n.getInteger("source"));
        }, targets);
        Hud.show(registrar, SOLAR, "generation", DATA, 114, (n, tip) -> {
            if (n.hasKey("solar", 99)) tip.addLine(Hud.text("ic2.generation", Hud.POWER_GENERATION, Hud.amount(n.getDouble("solar"))));
        }, ReadAccess.types(PANEL));
    }

    private static void voltage(darktire.gemma.api.tooltip.IGemmaTooltip tip, String key, int tier) {
        Object net = ReadAccess.get(ReadAccess.type("ic2.api.energy.EnergyNet"), "instance");
        Number power = MekanismPlugin.first(ReadAccess.call(net, "getPowerFromTier", tier));
        if (power != null) Hud.row(tip, key, tier, Hud.amount(power.doubleValue()));
        else Hud.row(tip, "ic2.tier", tier);
    }
}
