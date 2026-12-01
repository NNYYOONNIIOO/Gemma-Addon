package io.github.gemmaaddon;

import com.valkyrieofnight.et.base.tile.ETControllerEConsumer;
import com.valkyrieofnight.et.base.tile.ETControllerEProducer;
import com.valkyrieofnight.et.m_multiblocks.m_lightningrod.tile.TileContLightningBase;
import com.valkyrieofnight.et.m_multiblocks.m_nanobot.applicator.AttributeApplicatorFlight;
import com.valkyrieofnight.et.m_multiblocks.m_nanobot.applicator.AttributeApplicatorFlightSpeed;
import com.valkyrieofnight.et.m_multiblocks.m_nanobot.applicator.AttributeApplicatorPotion;
import com.valkyrieofnight.et.m_multiblocks.m_nanobot.applicator.AttributeApplicatorWalkSpeed;
import com.valkyrieofnight.et.m_multiblocks.m_nanobot.applicator.IAttributeApplicator;
import com.valkyrieofnight.et.m_multiblocks.m_nanobot.tile.NBBContBase;
import com.valkyrieofnight.et.m_multiblocks.m_solar.tile.TileContSolarBase;
import com.valkyrieofnight.et.m_multiblocks.m_voidminer.tile.TileContVoidMinerBase;
import com.valkyrieofnight.et.api.m_multiblocks.m_components.m_modifiers.ETModifierAttributes;
import com.valkyrieofnight.vliblegacy.item.weighted.WeightedStackBase;
import com.valkyrieofnight.vliblegacy.modifier.ModifierHandler;
import com.valkyrieofnight.vliblegacy.modifier.attribute.AttributeID;
import com.valkyrieofnight.vliblegacy.multiblock.tile.IMultiblockController;
import com.valkyrieofnight.vliblegacy.tile.Owner;
import com.valkyrieofnight.vliblegacy.tile.progress.ITileProgress;
import com.valkyrieofnight.vliblegacy.tile.progress.ProgressTracker;
import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaPlugin;
import darktire.gemma.api.TargetContext;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.potion.Potion;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.ITextComponent;
import net.minecraftforge.fml.relauncher.ReflectionHelper;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

@GemmaPlugin("environmentaltech")
public final class EnvironmentalTechPlugin implements IGemmaPlugin {
    private static final String GROUP = "environmentaltech";
    private static final ResourceLocation DATA = Hud.id(GROUP + "/controller");
    private static final Class<?>[] TARGETS = { ETControllerEConsumer.class, ETControllerEProducer.class };

    @Override
    public void register(IGemmaCommonRegistrar registrar) {
        Hud.splitOptions(registrar, GROUP, "output", "generation");
        Hud.options(registrar, GROUP, "formed", "owner", "consumption", "output", "speed", "working", "nanobot_effects");
        Hud.collectTiles(registrar, DATA, EnvironmentalTechPlugin::read, TARGETS);
    }

    @Override
    public void registerClient(IGemmaClientRegistrar registrar) {
        Hud.show(registrar, GROUP, "formed", DATA, 100, (data, tooltip) -> {
            boolean formed = data.getBoolean("formed");
            tooltip.addLine(Hud.text(formed ? "et.formed" : "et.unformed", formed ? Role.SUCCESS : Role.WARNING));
        }, TARGETS);
        Hud.show(registrar, GROUP, "owner", DATA, 101, (data, tooltip) -> {
            String owner = data.getString("owner");
            if (!owner.isEmpty()) tooltip.addLine(Hud.text("et.owner", Role.TITLE, owner));
            else tooltip.addLine(Hud.text(data.getBoolean("hasOwner") ? "et.owner_unknown" : "et.no_owner", Role.INFO));
        }, TARGETS);
        Hud.show(registrar, GROUP, "consumption", DATA, 102, (data, tooltip) -> {
            if (data.hasKey("cost", 99)) tooltip.addLine(Hud.text("et.cost", Hud.POWER_CONSUMPTION, Hud.number(data.getInteger("cost"))));
        }, TARGETS);
        Hud.show(registrar, GROUP, "generation", DATA, 103, (data, tooltip) -> {
            if (data.hasKey("energyOut", 99)) tooltip.addLine(Hud.text("et.energy_out", Hud.POWER_GENERATION, Hud.number(data.getInteger("energyOut"))));
        }, TARGETS);
        Hud.show(registrar, GROUP, "output", DATA, 103, (data, tooltip) -> {
            if (data.hasKey("maxPulse", 99)) tooltip.addLine(Hud.text("et.pulse_out", Hud.POWER_GENERATION,
                    Hud.number(data.getInteger("minPulse")), Hud.number(data.getInteger("maxPulse")), data.getInteger("chance")));
            if (data.hasKey("maxItems", 99)) {
                int max = data.getInteger("maxItems");
                tooltip.addLine(Hud.text(max > 1 ? "et.item_range" : "et.item_out", Role.TITLE, max));
            }
        }, TARGETS);
        Hud.show(registrar, GROUP, "speed", DATA, 104, (data, tooltip) -> {
            if (data.getInteger("duration") > 0) tooltip.addLine(Hud.text("et.duration", Role.TITLE, Hud.number(data.getInteger("duration"))));
            if (data.hasKey("minInterval", 99)) tooltip.addLine(Hud.text("et.interval", Role.TITLE,
                    Hud.number(data.getInteger("minInterval")), Hud.number(data.getInteger("maxInterval"))));
        }, TARGETS);
        Hud.show(registrar, GROUP, "working", DATA, 105, (data, tooltip) -> {
            if (!data.hasKey("working", 99)) return;
            boolean working = data.getBoolean("working");
            tooltip.addLine(Hud.text(working ? "et.working" : "et.idle", working ? Role.SUCCESS : Role.INFO));
            if (data.hasKey("voidPath", 99) && !data.getBoolean("voidPath"))
                tooltip.addLine(Hud.text("et.void_blocked", Role.WARNING));
        }, TARGETS);
        Hud.show(registrar, GROUP, "nanobot_effects", DATA, 122, (data, tooltip) -> {
            NBTTagList effects = data.getTagList("effects", 10);
            for (int i = 0; i < effects.tagCount(); i++) {
                NBTTagCompound effect = effects.getCompoundTagAt(i);
                ITextComponent label = Hud.lang(effect.getString("label"));
                if (effect.hasKey("level", 99)) Hud.row(tooltip, "et.effect", label, effect.getInteger("level"));
                else if (effect.hasKey("speedBonus", 99)) Hud.row(tooltip, "et.effect_speed", label,
                        Hud.amount(effect.getDouble("speedBonus")));
                else Hud.row(tooltip, "et.effect_enabled", label);
            }
        }, NBBContBase.class);
    }

    private static void read(TargetContext context, TileEntity tile, NBTTagCompound data) {
        if (!(tile instanceof IMultiblockController) || !(tile instanceof ITileProgress)) return;
        IMultiblockController controller = (IMultiblockController) tile;
        ITileProgress timer = (ITileProgress) tile;
        boolean formed = controller.isFormed();
        data.setBoolean("formed", formed);
        Owner owner = controller.getOwner();
        boolean hasOwner = owner != null && owner.getOwnerUUID() != null && owner != Owner.NO_OWNER;
        data.setBoolean("hasOwner", hasOwner);
        if (hasOwner) {
            String username = owner.getUsername(context.getWorld());
            if (username != null && !username.isEmpty()) data.setString("owner", username);
        }
        ProgressTracker tracker = timer.getTracker();
        int duration = tracker != null && tracker.hasStarted() ? tracker.getDuration() : timer.getCurrentDuration();
        if (duration > 0 && !(tile instanceof TileContLightningBase)) data.setInteger("duration", duration);
        if (tile instanceof TileContVoidMinerBase) {
            TileContVoidMinerBase miner = (TileContVoidMinerBase) tile;
            data.setInteger("cost", miner.getEnergyCostPerTick());
            data.setBoolean("working", formed && miner.isProcessing());
            if (formed) {
                data.setBoolean("voidPath", miner.canSeeVoid());
                int maxItems = Access.maxMinerItems(miner);
                if (maxItems > 0) data.setInteger("maxItems", maxItems);
            }
        } else if (tile instanceof TileContSolarBase) {
            int rate = formed ? ((TileContSolarBase) tile).getTotalEnergyPerTick() : 0;
            data.setInteger("energyOut", rate);
            data.setBoolean("working", rate > 0);
        } else if (tile instanceof TileContLightningBase) {
            TileContLightningBase rod = (TileContLightningBase) tile;
            int max = Access.maxLightningPulse(rod);
            data.setInteger("minPulse", TileContLightningBase.getMinRFPulse(max));
            data.setInteger("maxPulse", max);
            data.setInteger("chance", rod.getChance());
            boolean running = formed && tracker != null && tracker.hasStarted();
            data.setBoolean("working", running);
            if (running && duration > 0) {
                data.setInteger("duration", duration);
            } else {
                int upper = context.getWorld().isThundering() ? rod.getThunderDurationMax() : rod.getNormalDurationMax();
                data.setInteger("minInterval", TileContLightningBase.getThunderDurationMin(upper));
                data.setInteger("maxInterval", upper);
            }
        } else if (tile instanceof NBBContBase) {
            data.setInteger("cost", ((NBBContBase) tile).getEnergyCostPerTick());
            data.setBoolean("working", formed && Access.nanobotsEnabled((NBBContBase) tile));
            if (formed) Access.readBeaconEffects((NBBContBase) tile, data);
        }
    }

    private static final class Access {
        private static final Field MODIFIERS = ReflectionHelper.findField(ETControllerEConsumer.class, "modifierHandler");
        private static final Field MAX_PULSE = ReflectionHelper.findField(TileContLightningBase.class, "maxFEPulse");

        private static final Field RESULTS = ReflectionHelper.findField(TileContVoidMinerBase.class, "possibleResults");
        private static final Field NANOBOTS_ENABLED = ReflectionHelper.findField(NBBContBase.class, "enabled");

        @SuppressWarnings({"rawtypes", "unchecked"})
        private static int maxMinerItems(TileContVoidMinerBase miner) {
            try {
                List<?> outputs = (List<?>) RESULTS.get(miner);
                if (outputs == null || outputs.isEmpty()) return 0;
                int stackLimit = 0;
                for (Object value : outputs) {
                    if (value instanceof WeightedStackBase) {
                        WeightedStackBase result = (WeightedStackBase) value;
                        if (result.getMainStack() != null && !result.getMainStack().isEmpty())
                            stackLimit = Math.max(stackLimit, result.getMainStack().getMaxStackSize());
                    }
                }
                ModifierHandler handler = (ModifierHandler) MODIFIERS.get(miner);
                Object value = handler.getAttributeFinalValue(ETModifierAttributes.EXTRA_BLOCKS.getAttributeID());
                int bonus = value == null ? 0 : (Integer) ETModifierAttributes.EXTRA_BLOCKS.getAttributeID()
                        .getCalculator().calculateModifiedValue(value, 0);
                return (int) Math.min(stackLimit, 1L + Math.max(0, bonus));
            } catch (IllegalAccessException exception) {
                throw new IllegalStateException("Cannot read Environmental Tech's miner modifiers", exception);
            }
        }

        @SuppressWarnings({"rawtypes", "unchecked"})
        private static void readBeaconEffects(NBBContBase tile, NBTTagCompound data) {
            try {
                ModifierHandler handler = (ModifierHandler) MODIFIERS.get(tile);
                Map<AttributeID, IAttributeApplicator> apps = tile.getBeaconInfo().getApplicatorRegistry().getAll();
                NBTTagList effects = new NBTTagList();
                for (Map.Entry<AttributeID, IAttributeApplicator> e : apps.entrySet()) {
                    AttributeID id = e.getKey();
                    if (!handler.hasAttribute(id) || effects.tagCount() >= 24) continue;
                    Object value = handler.getAttributeFinalValue(id);
                    IAttributeApplicator app = e.getValue();
                    NBTTagCompound effect = new NBTTagCompound();
                    if (app instanceof AttributeApplicatorPotion && value instanceof Integer) {
                        Potion potion = (Potion) ReadAccess.get(app, "potion");
                        if (potion == null) continue;
                        int raw = (Integer) value;
                        Number cap = ReadAccess.number(ReadAccess.get(app, "maxPotionLevel"));
                        if (cap != null) raw = Math.min(raw, cap.intValue());
                        Object calculated = id.getCalculator().calculateModifiedValue(raw, 0);
                        int level = calculated instanceof Number ? ((Number) calculated).intValue() : raw;
                        if (level <= 0) continue;
                        effect.setString("label", potion.getName());
                        effect.setInteger("level", level);
                    } else if (app instanceof AttributeApplicatorFlight && Boolean.TRUE.equals(value)) {
                        effect.setString("label", "gemma_addon.hud.et.effect.AttributeApplicatorFlight");
                    } else if (value instanceof Float && (app instanceof AttributeApplicatorFlightSpeed || app instanceof AttributeApplicatorWalkSpeed)) {
                        // ET adds the already-stacked modifier to 0.05 flight speed or 0.10 walk speed.
                        double boost = ((Float) value) * 100.0 / (app instanceof AttributeApplicatorFlightSpeed ? 0.05 : 0.10);
                        if (!Double.isFinite(boost) || boost <= 0) continue;
                        effect.setString("label", "gemma_addon.hud.et.effect." + app.getClass().getSimpleName());
                        effect.setDouble("speedBonus", boost);
                    } else continue;
                    effects.appendTag(effect);
                }
                if (!effects.isEmpty()) data.setTag("effects", effects);
            } catch (IllegalAccessException exception) {
                throw new IllegalStateException("Cannot read Environmental Tech's beacon effects", exception);
            }
        }

        private static boolean nanobotsEnabled(NBBContBase tile) {
            try {
                return NANOBOTS_ENABLED.getBoolean(tile);
            } catch (IllegalAccessException exception) {
                throw new IllegalStateException("Cannot read Environmental Tech's beacon status", exception);
            }
        }

        private static int maxLightningPulse(TileContLightningBase rod) {
            try {
                return MAX_PULSE.getInt(rod);
            } catch (IllegalAccessException exception) {
                throw new IllegalStateException("Cannot read Environmental Tech's lightning rod output", exception);
            }
        }
    }
}
