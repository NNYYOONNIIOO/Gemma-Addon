package io.github.gemmaaddon;

import mythicbotany.registry.ModBlocks;
import mythicbotany.rune.RuneRitualRecipe;
import mythicbotany.rune.RuneRitualRegistry;
import mythicbotany.rune.TileCentralRuneHolder;
import mythicbotany.rune.TileRuneHolder;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.ReflectionHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Read-only counterpart to Legacy 1.0.6's ritual starter. */
final class RitualPreview {
    private RitualPreview() { }

    static void writePreview(World world, TileCentralRuneHolder master, NBTTagCompound data) {
        RuneRitualRecipe recipe = value(Access.ACTIVE_RECIPE, master);
        boolean running = recipe != null;
        if (!running) {
            ItemStack focus = value(Access.CENTER, master);
            ItemStack output = value(Access.OUTPUT, master);
            if (focus.isEmpty() || !output.isEmpty()) return;
            recipe = readyRecipe(world, master, focus);
        }
        if (recipe == null) return;
        data.setInteger("ritualTotal", recipe.getTicks());
        data.setInteger("ritualProgress", running ? value(Access.PROGRESS, master) : 0);
        NBTTagList outputs = new NBTTagList();
        for (ItemStack result : recipe.getOutputs()) {
            if (!result.isEmpty()) outputs.appendTag(result.writeToNBT(new NBTTagCompound()));
        }
        if (outputs.tagCount() > 0) data.setTag("outputs", outputs);
    }

    private static RuneRitualRecipe readyRecipe(World world, TileCentralRuneHolder master, ItemStack focus) {
        for (RuneRitualRecipe recipe : RuneRitualRegistry.getRecipes()) {
            if (!recipe.matchesCenter(focus)) continue;
            for (int scale = 1; scale <= 2; scale++) {
                for (int transform = 0; transform < 8; transform++) {
                    if (layoutMatches(world, master.getPos(), recipe, transform, scale, true)) {
                        return hasMaterials(master, recipe) ? recipe : null;
                    }
                }
            }
        }
        return null;
    }

    static Set<BlockPos> centersOf(World world, BlockPos holder) {
        List<RuneRitualRecipe> recipes = RuneRitualRegistry.getRecipes();
        Set<BlockPos> offsets = new LinkedHashSet<>();
        for (RuneRitualRecipe recipe : recipes) {
            for (RuneRitualRecipe.RunePosition rune : recipe.getRunes()) {
                for (int scale = 1; scale <= 2; scale++) {
                    for (int transform = 0; transform < 8; transform++) {
                        offsets.add(runeOffset(rune, transform, scale));
                    }
                }
            }
        }
        Set<BlockPos> centers = new TreeSet<>();
        for (BlockPos offset : offsets) {
            if (BlockPos.ORIGIN.equals(offset)) continue;
            BlockPos center = holder.subtract(offset);
            if (!world.isBlockLoaded(center) || world.getBlockState(center).getBlock() != ModBlocks.centralRuneHolder) continue;
            TileEntity tile = world.getTileEntity(center);
            if (tile instanceof TileCentralRuneHolder && belongsTo(world, (TileCentralRuneHolder) tile, holder, recipes)) {
                centers.add(center);
            }
        }
        return centers;
    }

    private static boolean belongsTo(World world, TileCentralRuneHolder master, BlockPos holder,
                                     List<RuneRitualRecipe> recipes) {
        BlockPos center = master.getPos();
        RuneRitualRecipe active = value(Access.ACTIVE_RECIPE, master);
        if (active != null) {
            int transform = value(Access.ROTATION, master);
            int scale = value(Access.SCALE, master);
            return contains(active, holder.subtract(center), transform, scale)
                    && layoutMatches(world, center, active, transform, scale, false);
        }
        ItemStack focus = value(Access.CENTER, master);
        BlockPos relative = holder.subtract(center);
        for (RuneRitualRecipe recipe : recipes) {
            if (!focus.isEmpty() && !recipe.matchesCenter(focus)) continue;
            for (int scale = 1; scale <= 2; scale++) {
                for (int transform = 0; transform < 8; transform++) {
                    if (contains(recipe, relative, transform, scale)
                            && layoutMatches(world, center, recipe, transform, scale, false)) return true;
                }
            }
        }
        return false;
    }

    private static boolean contains(RuneRitualRecipe recipe, BlockPos relative, int transform, int scale) {
        for (RuneRitualRecipe.RunePosition rune : recipe.getRunes()) {
            if (runeOffset(rune, transform, scale).equals(relative)) return true;
        }
        return false;
    }

    private static boolean layoutMatches(World world, BlockPos center, RuneRitualRecipe recipe,
                                         int transform, int scale, boolean checkRunes) {
        for (RuneRitualRecipe.RunePosition rune : recipe.getRunes()) {
            BlockPos position = center.add(runeOffset(rune, transform, scale));
            if (!world.isBlockLoaded(position) || world.getBlockState(position).getBlock() != ModBlocks.runeHolder) return false;
            TileEntity holder = world.getTileEntity(position);
            if (!(holder instanceof TileRuneHolder)) return false;
            if (checkRunes && !RuneRitualRecipe.matches(rune.getRune(), ((TileRuneHolder) holder).getRune())) return false;
        }
        return true;
    }

    private static BlockPos runeOffset(RuneRitualRecipe.RunePosition rune, int transform, int scale) {
        return new BlockPos(rune.getX(transform) / scale, 0, rune.getZ(transform) / scale);
    }

    private static boolean hasMaterials(TileCentralRuneHolder master, RuneRitualRecipe recipe) {
        try {
            return Access.FIND_INPUTS.invoke(master, recipe) != null
                    && Boolean.TRUE.equals(Access.HAS_SPECIAL_INPUTS.invoke(master, recipe.getSpecialInputs()));
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Cannot inspect MythicBotany ritual inputs", exception);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T value(Field field, TileCentralRuneHolder master) {
        try {
            return (T) field.get(master);
        } catch (IllegalAccessException exception) {
            throw new IllegalStateException("Cannot inspect MythicBotany ritual state", exception);
        }
    }

    private static final class Access {
        private static final Field CENTER = field("center");
        private static final Field OUTPUT = field("output");
        private static final Field ACTIVE_RECIPE = field("activeRecipe");
        private static final Field PROGRESS = field("progress");
        private static final Field ROTATION = field("rotation");
        private static final Field SCALE = field("runeCoordinateScale");
        private static final Method FIND_INPUTS = method("findInputs", RuneRitualRecipe.class);
        private static final Method HAS_SPECIAL_INPUTS = method("hasSpecialInputs", List.class);

        private static Field field(String name) {
            return ReflectionHelper.findField(TileCentralRuneHolder.class, name);
        }

        private static Method method(String name, Class<?> parameter) {
            return ReflectionHelper.findMethod(TileCentralRuneHolder.class, name, null, parameter);
        }
    }
}
