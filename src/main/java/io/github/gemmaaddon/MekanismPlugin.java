package io.github.gemmaaddon;

import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaPlugin;
import darktire.gemma.api.TargetContext;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.fml.relauncher.Side;

import java.util.Locale;
import java.util.Map;

@GemmaPlugin("mekanism")
public final class MekanismPlugin implements IGemmaPlugin {
    private static final String GROUP = "mekanism", EXTRAS = "mekanism_extras", MORE = "mekceumoremachine";
    private static final ResourceLocation DATA = Hud.id("mekanism/details");
    private static final String CORE = "mekanism.common.", GEN = "mekanism.generators.common.tile.";
    private static final String SECURITY = CORE + "security.ISecurityTile", SECURITY_UTIL = CORE + "util.SecurityUtils";
    private static final String REDSTONE = CORE + "base.IRedstoneControl", UPGRADE = CORE + "base.IUpgradeTile";
    private static final String BOX = CORE + "tile.TileEntityCardboardBox", GENERATOR = GEN + "TileEntityGenerator";
    private static final String ELECTRIC = CORE + "tile.prefab.TileEntityOperationalMachine";
    private static final String MACHINE = CORE + "tile.prefab.TileEntityEffectsBlock";
    private static final String FISSION = GEN + "fission.TileEntityFissionReactorPort";
    private static final String FUSION = GEN + "reactor.TileEntityReactorPort";
    private static final String INDUCTION = CORE + "tile.multiblock.TileEntityInductionPort";
    private static final String EXTRA_INDUCTION = "com.jerry.mekextras.common.tile.multiblock.TileEntityExtraInductionPort";
    private static final String EXTRA_REACTOR = "com.jerry.mekextras.common.tile.multiblock.TileEntityExtraReactorPort";
    private static final String WASTE = "mekceumoremachine.common.tile.machine.TileEntityTierRadioactiveWasteBarrel";
    private static final String RADIATION = CORE + "lib.radiation.RadiationUtil";
    private IGemmaCommonRegistrar config;
    private Class<?>[] targets;
    private final MekTelemetry telemetry = new MekTelemetry();

    @Override public void register(IGemmaCommonRegistrar registrar) {
        config = registrar;
        Class<?>[] standard = ReadAccess.types(SECURITY, REDSTONE, UPGRADE, BOX, GENERATOR, ELECTRIC, MACHINE,
                FISSION, FUSION, INDUCTION, EXTRA_INDUCTION, EXTRA_REACTOR, WASTE,
                GEN + "turbine.TileEntityTurbineCasing", CORE + "tile.prefab.TileEntityContainerBlock");
        java.util.Set<Class<?>> combined = new java.util.LinkedHashSet<>(java.util.Arrays.asList(standard));
        combined.addAll(java.util.Arrays.asList(MekTelemetry.specialTargets()));
        targets = combined.toArray(new Class<?>[0]);
        telemetry.register(registrar);
        Hud.options(registrar, GROUP, "cardboard", "port", "security", "redstone", "generation", "usage", "upgrades");
        if (ReadAccess.type(EXTRA_INDUCTION) != null) Hud.options(registrar, EXTRAS, "port");
        if (ReadAccess.type(WASTE) != null) Hud.options(registrar, MORE, "waste_decay");
        Hud.upgradeHold(registrar, GROUP, "upgrades");
        Hud.collectTiles(registrar, DATA, MekanismPlugin::read, targets);
    }

    @Override public void registerClient(IGemmaClientRegistrar registrar) {
        telemetry.registerClient(registrar);
        Hud.show(registrar, GROUP, "cardboard", DATA, 88, (n, tip) -> {
            if (!n.hasKey("boxData", 99)) return;
            tip.addLine(darktire.gemma.api.tooltip.TooltipContent.text(Hud.colored(
                    Hud.tr("mek.box.tiledata", Hud.tr(n.getBoolean("boxData") ? "common.yes" : "common.no")),
                    TextFormatting.BLUE), Role.TITLE));
            if (!n.hasKey("boxBlock")) return;
            NBTTagList wrap = n.getTagList("boxItem", 10);
            ItemStack item = wrap.isEmpty() ? ItemStack.EMPTY : new ItemStack(wrap.getCompoundTagAt(0));
            if (item.isEmpty()) Hud.row(tip, "mek.box.block", n.getString("boxBlock"));
            else tip.addLine(Hud.itemRow("mek.box.block.label", item, item.getTextComponent(), null));
            Hud.row(tip, "mek.box.meta", n.getInteger("boxMeta"));
            if (n.hasKey("boxTile")) Hud.row(tip, "mek.box.tile", n.getString("boxTile"));
        }, targets);
        Hud.show(registrar, GROUP, "port", DATA, 90, (n, tip) -> {
            if (n.hasKey("port") && !n.getBoolean("extraPort")) Hud.row(tip, "mek.port", Hud.tr("mek.port." + n.getString("port")));
        }, targets);
        Hud.show(registrar, EXTRAS, "port", DATA, 90, (n, tip) -> {
            if (n.getBoolean("extraPort")) Hud.row(tip, "mek.port", Hud.tr("mek.port." + n.getString("port")));
        }, ReadAccess.types(EXTRA_INDUCTION, EXTRA_REACTOR));
        Hud.show(registrar, GROUP, "security", DATA, 91, (n, tip) -> {
            if (!n.hasKey("security")) return;
            String state = n.getString("security");
            TextFormatting color = "public".equals(state) ? TextFormatting.GREEN : "private".equals(state) ? TextFormatting.RED : TextFormatting.GOLD;
            Hud.row(tip, "mek.security", Hud.colored(Hud.tr("mek.security." + state), color));
        }, targets);
        Hud.show(registrar, GROUP, "redstone", DATA, 92, (n, tip) -> {
            if (n.hasKey("redstone")) Hud.row(tip, "common.redstone", Hud.tr("mek.redstone." + n.getString("redstone")));
        }, targets);
        Hud.show(registrar, GROUP, "generation", DATA, 94, (n, tip) -> {
            if (n.hasKey("generation", 99)) tip.addLine(Hud.text("mek.generation", Hud.POWER_GENERATION, MekTelemetry.formatEnergy(n.getDouble("generation"))));
        }, targets);
        Hud.show(registrar, GROUP, "usage", DATA, 95, (n, tip) -> {
            if (n.hasKey("usage", 99)) tip.addLine(Hud.text("mek.usage", Hud.POWER_CONSUMPTION,
                    MekTelemetry.formatEnergy(n.getDouble("usage"))));
        }, targets);
        Hud.showUpgrades(registrar, config, GROUP, "upgrades", DATA, 96, (n, tip) -> {
            NBTTagList list = n.getTagList("upgrades", 10);
            for (int i = 0; i < list.tagCount(); i++) {
                NBTTagCompound row = list.getCompoundTagAt(i);
                ItemStack icon = new ItemStack(row.getCompoundTag("icon"));
                MachineHud.installedUpgrade(tip, icon, Hud.lang(row.getString("key")), row.getInteger("count"));
            }
        }, targets);
        Hud.show(registrar, MORE, "waste_decay", DATA, 96, (n, tip) -> {
            if (n.hasKey("wasteAmount", 99)) Hud.row(tip, "mek.waste", n.getInteger("wasteAmount"), n.getInteger("wasteInterval"));
        }, ReadAccess.types(WASTE));
    }

    private static void read(TargetContext ctx, TileEntity tile, NBTTagCompound out) {
        tile = MekTelemetry.mainTile(tile);
        if (tile == null) return;
        if (ReadAccess.is(tile, BOX)) readBox(tile, out);
        if (ReadAccess.is(tile, CORE + "tile.multiblock.TileEntitySPSPort")) {
            Object mode = ReadAccess.get(tile, "outputMode");
            if (mode instanceof Boolean) out.setString("port", ReadAccess.yes(mode) ? "output" : "input");
        }
        if (ReadAccess.is(tile, FISSION)) enumTag(out, "port", ReadAccess.call(tile, "getMode"));
        if (ReadAccess.is(tile, INDUCTION) || ReadAccess.is(tile, EXTRA_INDUCTION)) {
            Object mode = ReadAccess.get(tile, "mode");
            if (mode instanceof Boolean) out.setString("port", ReadAccess.yes(mode) ? "output" : "input");
        }
        if (ReadAccess.is(tile, FUSION) || ReadAccess.is(tile, EXTRA_REACTOR)) {
            Object mode = ReadAccess.call(tile, "isOutputMode");
            if (!(mode instanceof Boolean)) mode = ReadAccess.get(tile, "fluidEject", "outputMode");
            if (!(mode instanceof Boolean)) mode = ReadAccess.call(tile, "getActive");
            if (mode instanceof Boolean) out.setString("port", ReadAccess.yes(mode) ? "output" : "input");
        }
        if (out.hasKey("port") && (ReadAccess.is(tile, EXTRA_INDUCTION) || ReadAccess.is(tile, EXTRA_REACTOR))) out.setBoolean("extraPort", true);
        if (ReadAccess.is(tile, SECURITY)) {
            enumTag(out, "security", ReadAccess.call(ReadAccess.type(SECURITY_UTIL), "getSecurity", tile, Side.SERVER));
        }
        if (ReadAccess.is(tile, REDSTONE)) enumTag(out, "redstone", ReadAccess.call(tile, "getControlType"));
        if (ReadAccess.is(tile, UPGRADE) && ctx.getPlayer() != null && (!ReadAccess.is(tile, SECURITY)
                || ReadAccess.yes(ReadAccess.call(ReadAccess.type(SECURITY_UTIL), "canAccess", ctx.getPlayer(), tile)))) readUpgrades(tile, out);
        if (ReadAccess.is(tile, WASTE)) readWaste(tile, out);
        Number generation = generation(tile);
        if (generation != null) Hud.put(out, "generation", Math.max(0, generation.doubleValue()));
        else if (!ReadAccess.is(tile, GENERATOR)) {
            Number usage = first(ReadAccess.call(tile, "getEnergyUsed"), ReadAccess.call(tile, "getLastUsage"), ReadAccess.call(tile, "getLastEnergyUsed"),
                    ReadAccess.get(tile, "clientEnergyUsed", "lastUsage", "energyUsed"));
            if (usage == null && ReadAccess.is(tile, ELECTRIC)) {
                Object active = ReadAccess.call(tile, "getActive");
                Number nominal = first(ReadAccess.get(tile, "energyPerTick"), ReadAccess.call(tile, "getEnergyPerTick"));
                if (active instanceof Boolean && nominal != null) usage = ReadAccess.yes(active) ? nominal : 0;
            }
            if (usage != null) Hud.put(out, "usage", Math.max(0, usage.doubleValue()));
        }
    }

    private static Number generation(TileEntity tile) {
        if (ReadAccess.is(tile, GEN + "TileEntitySolarGenerator") || ReadAccess.is(tile, GEN + "TileEntityWindGenerator")
                || ReadAccess.is(tile, "mekanism.multiblockmachine.common.tile.generator.TileEntityLargeWindGenerator")
                || ReadAccess.is(tile, MekTelemetry.TIER_WIND)) {
            if (!ReadAccess.yes(ReadAccess.call(tile, "getActive"))) return 0;
            return first(ReadAccess.get(tile, "productionThisTick"), ReadAccess.call(tile, "getEnergyAdd"), ReadAccess.call(tile, "getProduction"));
        }
        if (ReadAccess.is(tile, GEN + "TileEntityHeatGenerator")) return first(ReadAccess.get(tile, "producingEnergy"));
        if (ReadAccess.is(tile, GEN + "TileEntityGasGenerator") || ReadAccess.is(tile, "mekanism.multiblockmachine.common.tile.generator.TileEntityLargeGasGenerator")) {
            Number rate = first(ReadAccess.get(tile, "generationRate")), used = first(ReadAccess.get(tile, "clientUsed"));
            Number burn = first(ReadAccess.get(tile, "maxBurnTicks"));
            if (rate != null && used != null && burn != null) return rate.doubleValue() * used.doubleValue() * burn.intValue();
        }
        if (ReadAccess.is(tile, GEN + "TileEntityBioGenerator")) {
            if (!ReadAccess.yes(ReadAccess.call(tile, "getActive"))) return 0;
            Object cfg = ReadAccess.call(ReadAccess.type("mekanism.common.config.MekanismConfig"), "current");
            return first(ReadAccess.call(ReadAccess.get(ReadAccess.get(cfg, "generators"), "bioGeneration"), "val"));
        }
        if (ReadAccess.is(tile, GEN + "turbine.TileEntityTurbineCasing")) {
            Object structure = ReadAccess.get(tile, "structure");
            if (structure == null || Boolean.FALSE.equals(ReadAccess.call(structure, "isFormed"))) return 0;
            Number flow = first(ReadAccess.get(structure, "clientFlow"));
            Number blades = first(ReadAccess.get(structure, "blades")), coils = first(ReadAccess.get(structure, "coils"));
            Object cfg = ReadAccess.call(ReadAccess.type("mekanism.common.config.MekanismConfig"), "current");
            Number energy = first(ReadAccess.call(ReadAccess.get(ReadAccess.get(cfg, "general"), "maxEnergyPerSteam"), "val"));
            Number perCoil = first(ReadAccess.call(ReadAccess.get(ReadAccess.get(cfg, "generators"), "turbineBladesPerCoil"), "val"));
            Number max = first(ReadAccess.get(ReadAccess.type("mekanism.generators.common.content.turbine.TurbineUpdateProtocol"), "MAX_BLADES"));
            if (flow != null && blades != null && coils != null && energy != null && perCoil != null && max != null && max.intValue() > 0)
                return flow.doubleValue() * energy.doubleValue() / max.intValue() * Math.min(blades.intValue(), coils.intValue() * perCoil.intValue());
        }
        return null;
    }

    private static void readBox(TileEntity tile, NBTTagCompound out) {
        Object box = ReadAccess.get(tile, "storedData");
        Object wrapped = ReadAccess.get(box, "block");
        out.setBoolean("boxData", wrapped instanceof Block);
        if (!(wrapped instanceof Block)) return;
        Block block = (Block) wrapped;
        if (block.getRegistryName() == null) return;
        Number meta = first(ReadAccess.get(box, "meta"));
        int metadata = meta != null ? meta.intValue() : 0;
        out.setString("boxBlock", block.getRegistryName().toString());
        out.setInteger("boxMeta", metadata);
        Object tileTag = ReadAccess.get(box, "tileTag");
        if (tileTag instanceof NBTTagCompound) Hud.put(out, "boxTile", ((NBTTagCompound)tileTag).getString("id"));
        Item item = Item.getItemFromBlock(block);
        NBTTagList list = new NBTTagList();
        Hud.stack(list, new ItemStack(item, 1, metadata));
        if (!list.isEmpty()) out.setTag("boxItem", list);
    }

    private static void readUpgrades(TileEntity tile, NBTTagCompound out) {
        Object installed = ReadAccess.call(tile, "getInstalledUpgrades");
        if (!(installed instanceof Map)) installed = ReadAccess.call(ReadAccess.call(tile, "getComponent"), "getInstalledUpgrades");
        if (!(installed instanceof Map)) return;
        NBTTagList rows = new NBTTagList();
        for (Map.Entry<?, ?> entry : ((Map<?, ?>)installed).entrySet()) {
            if (rows.tagCount() >= 24 || !(entry.getValue() instanceof Number) || ((Number)entry.getValue()).intValue() <= 0) continue;
            Object upgrade = entry.getKey();
            Object key = ReadAccess.call(upgrade, "getNameTranslationKey");
            if (!(key instanceof String)) key = ReadAccess.call(upgrade, "getTranslationKey");
            if (!(key instanceof String)) key = ReadAccess.call(upgrade, "getLangEntry");
            if (!(key instanceof String)) key = ReadAccess.get(upgrade, "name");
            if (!(key instanceof String)) continue;
            if (!((String) key).contains(".")) key = "upgrade." + key;
            NBTTagCompound n = new NBTTagCompound();
            n.setString("key", (String)key);
            n.setInteger("count", ((Number)entry.getValue()).intValue());
            Object icon = ReadAccess.call(upgrade, "getStack", 1);
            if (!(icon instanceof ItemStack)) icon = ReadAccess.call(upgrade, "getStack");
            if (icon instanceof ItemStack && !((ItemStack)icon).isEmpty()) {
                n.setTag("icon", ((ItemStack)icon).writeToNBT(new NBTTagCompound()));
            }
            rows.appendTag(n);
        }
        if (!rows.isEmpty()) out.setTag("upgrades", rows);
    }

    private static void readWaste(TileEntity tile, NBTTagCompound out) {
        Class<?> radiation = ReadAccess.type(RADIATION);
        Number amount = first(ReadAccess.call(radiation, "getWasteBarrelDecayAmount"));
        Number interval = first(ReadAccess.call(radiation, "getWasteBarrelProcessTicks"));
        Number tier = first(ReadAccess.get(ReadAccess.get(tile, "tier"), "processes"));
        if (amount == null || interval == null || tier == null || interval.intValue() <= 0) return;
        Object rate = ReadAccess.call(tile.getClass(), "getTierDecayAmount", amount.intValue(), tier.intValue());
        if (rate instanceof Number) {
            out.setInteger("wasteAmount", ((Number)rate).intValue());
            out.setInteger("wasteInterval", interval.intValue());
        }
    }

    static Number first(Object... values) {
        for (Object value : values) if (value instanceof Number && Double.isFinite(((Number)value).doubleValue())) return (Number)value;
        return null;
    }

    static void enumTag(NBTTagCompound out, String key, Object mode) {
        String name = ReadAccess.enumName(mode);
        if (!name.isEmpty()) out.setString(key, name.toLowerCase(Locale.ROOT));
    }
}
