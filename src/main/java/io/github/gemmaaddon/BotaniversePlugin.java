package io.github.gemmaaddon;

import com.aeternal.botaniverse.api.state.BotaniverseStateProps;
import com.aeternal.botaniverse.api.state.enums.MoreSpreaderVariant;
import com.aeternal.botaniverse.common.block.tile.TileMoreSpreader;
import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaPlugin;
import darktire.gemma.api.TargetContext;
import darktire.gemma.api.callback.CallbackType;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.relauncher.ReflectionHelper;
import vazkii.botania.api.mana.BurstProperties;
import vazkii.botania.api.mana.ILens;
import vazkii.botania.api.mana.ILensEffect;
import vazkii.botania.common.item.lens.ItemLens;
import vazkii.botania.common.item.lens.Lens;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

@GemmaPlugin("botaniverse")
public final class BotaniversePlugin implements IGemmaPlugin {
    private static final String GROUP = "botaniverse";
    private static final ResourceLocation DATA = Hud.id("botaniverse/spreader");
    private static final ResourceLocation OLD_BAR = new ResourceLocation("gemma:botaniverse/mana");
    private static final ResourceLocation OLD_AMOUNT = new ResourceLocation("gemma:botaniverse/mana_amount");
    private static final Set<String> BOTANIA_LENSES = new HashSet<>(Arrays.asList(
            "Lens", "LensBounce", "LensDamage", "LensEfficiency", "LensExplosive", "LensFire", "LensFirework",
            "LensFlare", "LensGravity", "LensInfluence", "LensLight", "LensMagnet", "LensMessenger", "LensMine",
            "LensPaint", "LensPhantom", "LensPiston", "LensPower", "LensRedirect", "LensSpeed", "LensStorm",
            "LensTime", "LensTripwire", "LensWarp", "LensWeight"));

    @Override
    public void register(IGemmaCommonRegistrar registrar) {
        Hud.options(registrar, GROUP, "spreader_binding", "spreader_redstone", "spreader_pulse", "spreader_mana");
        Hud.collect(registrar, DATA, TileMoreSpreader.class, BotaniversePlugin::read);
    }

    @Override
    public void registerClient(IGemmaClientRegistrar registrar) {
        Hud.show(registrar, GROUP, "spreader_binding", DATA, 100, (data, tooltip) -> {
            if (!data.hasKey("binding", 99)) {
                tooltip.addLine(Hud.text("spreader.unbound", Role.TITLE));
                return;
            }
            BlockPos pos = BlockPos.fromLong(data.getLong("binding"));
            tooltip.addLine(Hud.text("spreader.binding", Role.TITLE, pos.getX(), pos.getY(), pos.getZ()));
        }, TileMoreSpreader.class);
        Hud.show(registrar, GROUP, "spreader_redstone", DATA, 101, (data, tooltip) -> {
            if (data.hasKey("powered", 99)) tooltip.addLine(Hud.text(data.getBoolean("powered")
                    ? "spreader.powered" : "spreader.unpowered", Role.TITLE));
        }, TileMoreSpreader.class);
        Hud.show(registrar, GROUP, "spreader_pulse", DATA, 102, (data, tooltip) -> {
            if (data.getBoolean("unknownLens")) {
                tooltip.addLine(Hud.text("spreader.unknown_lens", Role.INFO));
            } else if (data.hasKey("payload", 99)) {
                tooltip.addLine(Hud.text("spreader.payload", Role.TITLE, Hud.number(data.getInteger("payload"))));
                tooltip.addLine(Hud.text("spreader.delay", Role.TITLE, data.getInteger("delay")));
                tooltip.addLine(Hud.text("spreader.loss", Role.TITLE, data.getFloat("loss")));
                tooltip.addLine(Hud.text("spreader.gravity", Role.TITLE, data.getFloat("gravity")));
                tooltip.addLine(Hud.text("spreader.speed", Role.TITLE, data.getFloat("speed")));
            }
        }, TileMoreSpreader.class);
        Hud.show(registrar, GROUP, "spreader_mana", DATA, 200, (data, tooltip) -> {
            if (data.getBoolean("creative")) tooltip.addLine(Hud.text("spreader.creative", Role.INFO));
            else if (data.getInteger("capacity") > 0)
                tooltip.addLine(Hud.mana(data.getInteger("mana"), data.getInteger("capacity")));
        }, TileMoreSpreader.class);
        registrar.registerCallback(CallbackType.TOOLTIP_COLLECTED, Hud.id("botaniverse/replace_mana"), 100, event -> {
            if (event.getContext().getTileEntity() instanceof TileMoreSpreader
                    && Hud.data(event.getDisplayData(), DATA) != null) {
                event.getTooltip().getItems().removeIf(row -> Hud.from(row, OLD_BAR) || Hud.from(row, OLD_AMOUNT));
            }
        });
    }

    private static void read(TargetContext context, TileMoreSpreader tile, NBTTagCompound data) {
        BlockPos binding = tile.getBinding();
        if (binding != null) data.setLong("binding", binding.toLong());
        boolean allLoaded = true;
        boolean powered = false;
        for (EnumFacing side : EnumFacing.VALUES) {
            BlockPos neighbor = context.getPosition().offset(side);
            if (context.getWorld().isBlockLoaded(neighbor)) {
                powered |= context.getWorld().getRedstonePower(neighbor, side) > 0;
            } else {
                allLoaded = false;
            }
        }
        if (allLoaded || powered) data.setBoolean("powered", powered);
        MoreSpreaderVariant variant = context.getBlockState().getValue(BotaniverseStateProps.MORE_SPREADER_VARIANT);
        data.setInteger("mana", tile.getCurrentMana());
        data.setInteger("capacity", tile.getMaxMana());
        data.setBoolean("creative", variant == MoreSpreaderVariant.CREATIVE);

        // Inspect the parameters without simulating a burst or writing tile packet NBT.
        BurstProperties pulse = defaults(variant);
        if (Mapmaker.read(tile, pulse)) {
            writePulse(data, pulse);
        } else {
            ItemStack lens = tile.getItemHandler().getStackInSlot(0);
            if (lens.isEmpty() || !(lens.getItem() instanceof ILensEffect) || applyLens(lens.copy(), pulse, 0)) {
                writePulse(data, pulse);
            } else {
                data.setBoolean("unknownLens", true);
            }
        }
    }

    static BurstProperties defaults(MoreSpreaderVariant variant) {
        switch (variant) {
            case NILFHEIM: return new BurstProperties(2400, 20, 120F, 0F, 4F, 0);
            case MUSPELHEIM: return new BurstProperties(9600, 20, 480F, 0F, 4F, 0);
            case ALFHEIM: return new BurstProperties(38400, 20, 1920F, 0F, 4F, 0);
            case ASGARD: return new BurstProperties(153600, 20, 7680F, 0F, 4F, 0);
            case CREATIVE: return new BurstProperties(107374182, 20, 15F, 0F, 20F, 0);
            default: throw new AssertionError(variant);
        }
    }

    private static boolean applyLens(ItemStack stack, BurstProperties pulse, int depth) {
        if (depth >= 8 || stack.getItem().getClass() != ItemLens.class) return false;
        Lens effect = ItemLens.getLens(stack.getItemDamage());
        if (!effect.getClass().getPackage().equals(Lens.class.getPackage())
                || !BOTANIA_LENSES.contains(effect.getClass().getSimpleName())) return false;
        effect.apply(stack, pulse);
        ItemStack next = ((ItemLens) stack.getItem()).getCompositeLens(stack);
        return next.isEmpty() || !(next.getItem() instanceof ILens) || applyLens(next, pulse, depth + 1);
    }

    private static void writePulse(NBTTagCompound data, BurstProperties pulse) {
        data.setInteger("payload", pulse.maxMana);
        data.setInteger("delay", pulse.ticksBeforeManaLoss);
        data.setFloat("loss", pulse.manaLossPerTick);
        data.setFloat("gravity", pulse.gravity);
        data.setFloat("speed", pulse.motionModifier);
    }

    private static final class Mapmaker {
        private static final Field OVERRIDE = field("mapmakerOverride");
        private static final Field PAYLOAD = field("mmForcedManaPayload");
        private static final Field DELAY = field("mmForcedTicksBeforeManaLoss");
        private static final Field LOSS = field("mmForcedManaLossPerTick");
        private static final Field GRAVITY = field("mmForcedGravity");
        private static final Field SPEED = field("mmForcedVelocityMultiplier");

        private static Field field(String name) {
            return ReflectionHelper.findField(TileMoreSpreader.class, name);
        }

        private static boolean read(TileMoreSpreader tile, BurstProperties pulse) {
            try {
                if (!OVERRIDE.getBoolean(tile)) return false;
                pulse.maxMana = PAYLOAD.getInt(tile);
                pulse.ticksBeforeManaLoss = DELAY.getInt(tile);
                pulse.manaLossPerTick = LOSS.getFloat(tile);
                pulse.gravity = GRAVITY.getFloat(tile);
                pulse.motionModifier = SPEED.getFloat(tile);
                return true;
            } catch (IllegalAccessException exception) {
                throw new IllegalStateException("Cannot read Botaniverse's mapmaker spreader parameters", exception);
            }
        }
    }
}
