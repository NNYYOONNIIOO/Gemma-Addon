package io.github.gemmaaddon;

import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.DisplayData;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaPlugin;
import darktire.gemma.api.callback.CallbackType;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import darktire.gemma.api.tooltip.TooltipContent;
import darktire.gemma.api.tooltip.TooltipLayout;
import darktire.gemma.api.tooltip.TooltipItem;
import net.minecraft.block.Block;
import net.minecraft.block.BlockCauldron;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyInteger;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

@GemmaPlugin("farmers_future_delight")
public final class FarmersPlugin implements IGemmaPlugin {
    private static final String GROUP = "farmers_future_delight", BASE = "xy177.farmersfuturedelight.common.";
    private static final String COMPOST = BASE + "block.BlockComposter", CAULDRON = BASE + "block.BlockFutureCauldron";
    private static final String STOVE = BASE + "tile.TileEntityCookingFurnace";
    private static final String VILLAGERS = BASE + "registry.FFDVillagerTypes", JOBS = BASE + "registry.FFDProfessionWorkstations";
    private static final String RESTOCK = BASE + "registry.FFDVillagerRestocking";
    private static final String WATERLOGGED = "xy177.farmersfuturedelight.api.WaterloggedBlockApi";
    private static final ResourceLocation DATA = Hud.id(GROUP + "/probe");
    private IGemmaCommonRegistrar config;

    @Override public void register(IGemmaCommonRegistrar registrar) {
        config = registrar;
        Hud.options(registrar, GROUP, "village", "blocks", "waterlogged_labels");
        Hud.collectTargets(registrar, DATA, (ctx, target, n) -> {
            if (target != null && target.getClass() == EntityVillager.class
                    && ReadAccess.yes(ReadAccess.get(ReadAccess.type(BASE + "FFDConfig"), "modernVillagerSystem"))) {
                Hud.put(n, "job", ReadAccess.call(ReadAccess.type(VILLAGERS), "professionNameKey", target));
                // isManaged() can enable trades as a side effect. Only show already-managed levels.
                Class<?> restock = ReadAccess.type(RESTOCK);
                Object state = ReadAccess.call(restock, "getState", target);
                if (Boolean.FALSE.equals(ReadAccess.call(ReadAccess.type(JOBS), "isProfessionUnassigned", target))
                        && state instanceof NBTTagCompound && ((NBTTagCompound) state).getBoolean("enabled"))
                    Hud.put(n, "level", ReadAccess.call(restock, "getLevel", target));
                return;
            }
            IBlockState state = ctx.getBlockState();
            if (state == null || state.getBlock() == null) return;
            Block block = state.getBlock();
            if (ReadAccess.is(block, COMPOST) || ReadAccess.is(block, CAULDRON)) {
                Object prop = block instanceof BlockCauldron ? BlockCauldron.LEVEL : ReadAccess.get(block.getClass(), "LEVEL");
                if (prop instanceof PropertyInteger && state.getPropertyKeys().contains(prop)) {
                    int level = state.getValue((PropertyInteger)prop);
                    if (ReadAccess.is(block, COMPOST)) n.setInteger("compost", level);
                    else {
                        n.setInteger("cauldron", level);
                        n.setBoolean("lava", "LAVA".equals(ReadAccess.enumName(ReadAccess.call(block, "getContent"))));
                    }
                }
            }
            if (ReadAccess.is(ctx.getTileEntity(), STOVE)) {
                Hud.put(n, "cook", field(ctx.getTileEntity(), 2));
                Hud.put(n, "cookMax", field(ctx.getTileEntity(), 3));
                Hud.put(n, "fuel", field(ctx.getTileEntity(), 0));
            }
        }, targets());
    }

    private static Class<?>[] targets() { return ReadAccess.types(COMPOST, CAULDRON, STOVE, EntityVillager.class.getName()); }

    private static Object field(Object tile, int index) {
        Object value = ReadAccess.call(tile, "getField", index);
        return value != null ? value : ReadAccess.call(tile, "func_174887_a_", index);
    }

    @Override public void registerClient(IGemmaClientRegistrar registrar) {
        // Gemma infers water from the block's default material, as Hwyla did. Leave the actual target unchanged.
        registrar.registerCallback(CallbackType.DISPLAY_PREPARED, Hud.id(GROUP + "/waterlogged_stack"), -1100, event -> {
            if (!config.isEnabled(Hud.option(GROUP, "waterlogged_labels"))) return;
            DisplayData display = event.getDisplayData();
            if (!hasWaterPlaceholder(display)) return;
            ItemStack stack = display.getBlock().getPickBlock(display.getBlockState(), event.getContext().getHitResult(),
                    event.getContext().getWorld(), event.getContext().getPosition(), event.getContext().getPlayer());
            // Some plants have no ItemBlock representation. Do not leave a fallback water bucket for them.
            event.setDisplayData(display.withStack(stack));
        });
        registrar.registerCallback(CallbackType.TOOLTIP_COLLECTED, Hud.id(GROUP + "/waterlogged_label"), -1100, event -> {
            if (!config.isEnabled(Hud.option(GROUP, "waterlogged_labels"))) return;
            DisplayData display = event.getDisplayData();
            if (!hasWaterPlaceholder(display)) return;
            TooltipItem title = event.getTooltip().findItem("gemma:title");
            if (title == null || title.getProvider() == null || !"gemma:object_name".equals(title.getProvider().getUid().toString())) return;
            Object old = ReadAccess.call(title.getDisplay(), "getText");
            String formatted = old instanceof ITextComponent ? ((ITextComponent) old).getFormattedText()
                    : old instanceof String ? (String) old : "";
            String water = new FluidStack(FluidRegistry.WATER, 1000).getLocalizedName();
            int start = formatted.indexOf(water);
            if (start < 0) return;
            ItemStack stack = display.getStack();
            String name = stack.isEmpty() ? display.getBlock().getLocalizedName() : stack.getDisplayName().split("\\R", 2)[0];
            String label = formatted.substring(0, start) + name + formatted.substring(start + water.length());
            title.setDisplay(TooltipContent.text(new TextComponentString(label), Role.TITLE));
            TooltipItem icon = event.getTooltip().findItem("gemma:target_image");
            if (icon == null) return;
            if (stack.isEmpty()) event.getTooltip().getItems().remove(icon);
            else icon.setDisplay(TooltipContent.item(stack, 1F).message(null));
        });
        Hud.show(registrar, GROUP, "blocks", DATA, 120, (n, t) -> {
            if (n.hasKey("compost", 99)) Hud.row(t, "ffd.compost", n.getInteger("compost"));
            if (n.hasKey("cauldron", 99)) {
                Object item = n.getBoolean("lava") ? Items.LAVA_BUCKET : ReadAccess.get(ReadAccess.type(BASE + "registry.FFDItems"), "POWDER_SNOW_BUCKET");
                if (item instanceof Item) {
                    ItemStack sample = new ItemStack((Item)item);
                    t.addLine(TooltipLayout.row(TooltipContent.item(sample, .75F),
                            Hud.text("ffd.cauldron", Role.TITLE, sample.getDisplayName(), n.getInteger("cauldron"))).gap(3));
                }
            }
            if (n.hasKey("cook", 99) && n.hasKey("cookMax", 99)) Hud.row(t, "ffd.progress", n.getInteger("cook"), n.getInteger("cookMax"));
            if (n.hasKey("fuel", 99)) Hud.row(t, "ffd.fuel", n.getInteger("fuel"));
        }, ReadAccess.types(COMPOST, CAULDRON, STOVE));
        Hud.show(registrar, GROUP, "village", DATA, 119, (n, t) -> {
            if (n.hasKey("job")) Hud.row(t, "ffd.profession", Hud.lang(n.getString("job")));
            if (n.hasKey("level", 99)) Hud.row(t, "ffd.level", Hud.lang("ffd.merchant.level." + Math.max(1, Math.min(5, n.getInteger("level")))));
        }, EntityVillager.class);
        registrar.registerCallback(CallbackType.TOOLTIP_COLLECTED, Hud.id(GROUP + "/replace_old_profession"), 5, event -> {
            if (!config.isEnabled(Hud.option(GROUP, "village"))) return;
            NBTTagCompound n = Hud.data(event.getDisplayData(), DATA);
            if (n != null && n.hasKey("job")) event.getTooltip().getItems().removeIf(row ->
                    row.getProvider() != null && row.getProvider().getClass().getName().endsWith(".VillagerProfessionProvider"));
        });
    }

    private static boolean hasWaterPlaceholder(DisplayData display) {
        Block block = display.getBlock();
        IBlockState state = display.getBlockState();
        if (block == null || state == null || block == Blocks.WATER || block == Blocks.FLOWING_WATER) return false;
        IBlockState defaults = block.getDefaultState();
        if (defaults.getMaterial() != Material.WATER) return false;
        Class<?> api = ReadAccess.type(WATERLOGGED);
        return ReadAccess.yes(ReadAccess.call(api, "isWaterlogged", state)) || ReadAccess.yes(ReadAccess.call(api, "isWaterlogged", defaults));
    }

}
