package io.github.gemmaaddon;

import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.implementations.IUpgradeableHost;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEItemStack;
import appeng.helpers.DualityInterface;
import appeng.tile.crafting.TileMolecularAssembler;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import darktire.gemma.api.tooltip.IGemmaTooltip;
import darktire.gemma.api.tooltip.TooltipContent;
import darktire.gemma.api.tooltip.TooltipLayout;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.items.IItemHandler;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Only the installed encoded patterns, not configured stock or the machine's ingredient slots. */
final class Ae2PatternDetails {
    private static final int MAX_ROWS = 9, MAX_SLOTS = 256, MAX_ITEM_TAG_BYTES = 512;

    private Ae2PatternDetails() {}

    static void read(World world, Object target, DualityInterface duality, NBTTagCompound data) {
        IItemHandler primary = patternSlots(target, duality);
        Object extended = duality == null ? null : ReadAccess.call(target, "getExtendedDuality");
        IItemHandler secondary = extended instanceof DualityInterface && extended != duality
                ? ((DualityInterface)extended).getPatterns() : null;
        List<Integer> slots = occupied(primary);
        List<Integer> extraSlots = secondary == primary ? Collections.emptyList() : occupied(secondary);
        NBTTagList patterns = new NBTTagList();
        int mainLimit = extraSlots.isEmpty() ? MAX_ROWS : Math.max((MAX_ROWS + 1) / 2, MAX_ROWS - extraSlots.size());
        append(world, primary, slots, false, mainLimit, patterns);
        append(world, secondary, extraSlots, true, MAX_ROWS, patterns);
        if (!patterns.isEmpty()) data.setTag("patterns", patterns);
        int more = slots.size() + extraSlots.size() - patterns.tagCount();
        if (more > 0) data.setInteger("patternsMore", more);
    }

    private static List<Integer> occupied(IItemHandler slots) {
        if (slots == null) return Collections.emptyList();
        List<Integer> found = new ArrayList<>();
        for (int i = 0, end = Math.min(MAX_SLOTS, slots.getSlots()); i < end; i++) {
            ItemStack stack = slots.getStackInSlot(i);
            if (!stack.isEmpty() && stack.getItem() instanceof ICraftingPatternItem) found.add(i);
        }
        return found;
    }

    private static void append(World world, IItemHandler slots, List<Integer> occupied, boolean extended,
                               int limit, NBTTagList patterns) {
        for (int slot : occupied) {
            if (patterns.tagCount() >= limit) return;
            ItemStack pattern = slots.getStackInSlot(slot);
            NBTTagCompound row = new NBTTagCompound();
            row.setInteger("slot", slot + 1);
            if (extended) row.setBoolean("extended", true);
            NBTTagCompound output = outputPreview(world, pattern, row);
            // Unreadable patterns still occupy a slot. Don't send the encoded recipe NBT.
            if (output == null) output = preview(pattern, false);
            if (output != null) {
                row.setTag("item", output);
                patterns.appendTag(row);
            }
        }
    }

    private static IItemHandler patternSlots(Object target, DualityInterface duality) {
        if (target instanceof TileMolecularAssembler) {
            Object pattern = ReadAccess.get(target, "patternInv");
            return pattern instanceof IItemHandler ? (IItemHandler)pattern : null;
        }
        if (target instanceof IUpgradeableHost) {
            IUpgradeableHost host = (IUpgradeableHost)target;
            IItemHandler slots = host.getInventoryByName("patterns");
            if (slots == null && duality != null) slots = host.getInventoryByName("item_patterns");
            if (slots == null && duality != null) slots = duality.getPatterns();
            if (slots == null) slots = host.getInventoryByName("pattern");
            return slots;
        }
        Object slots = ReadAccess.call(target, "getInventoryByName", "patterns");
        if (!(slots instanceof IItemHandler)) slots = ReadAccess.call(target, "getInventoryByName", "pattern");
        return slots instanceof IItemHandler ? (IItemHandler)slots : null;
    }

    private static NBTTagCompound outputPreview(World world, ItemStack pattern, NBTTagCompound row) {
        if (world == null) return null;
        try {
            ICraftingPatternDetails details = ((ICraftingPatternItem)pattern.getItem()).getPatternForItem(pattern, world);
            if (details == null) return null;
            NBTTagCompound first = null;
            int others = 0;
            for (IAEItemStack output : details.getOutputs()) {
                if (output == null || output.getStackSize() <= 0) continue;
                if (first != null) { others++; continue; }
                first = preview(output.createItemStack(), true);
                if (first != null) row.setLong("count", output.getStackSize());
            }
            if (others > 0) row.setInteger("byproducts", others);
            return first;
        } catch (RuntimeException | LinkageError unreadable) {
            row.removeTag("count");
            return null;
        }
    }

    private static NBTTagCompound preview(ItemStack stack, boolean withTag) {
        if (stack.isEmpty()) return null;
        ResourceLocation id = stack.getItem().getRegistryName();
        if (id == null) return null;
        NBTTagCompound entry = new NBTTagCompound();
        entry.setString("id", id.toString());
        entry.setByte("Count", (byte)1);
        entry.setShort("Damage", (short)stack.getItemDamage());
        NBTTagCompound tag = stack.getTagCompound();
        if (withTag && tag != null && fitsPreview(tag)) entry.setTag("tag", tag.copy());
        return entry;
    }

    private static boolean fitsPreview(NBTTagCompound tag) {
        // Small item metadata (e.g. the fluid in an AE2FC packet) is useful for its name and icon.
        // Stop writing at the budget instead of copying or compressing arbitrary item data.
        try (DataOutputStream out = new DataOutputStream(new OutputStream() {
            private int remaining = MAX_ITEM_TAG_BYTES;
            private void consume(int size) throws IOException { if ((remaining -= size) < 0) throw new IOException(); }
            @Override public void write(int value) throws IOException { consume(1); }
            @Override public void write(byte[] bytes, int offset, int size) throws IOException { consume(size); }
        })) {
            CompressedStreamTools.write(tag, out);
            return true;
        } catch (IOException tooLarge) {
            return false;
        }
    }

    static void show(NBTTagCompound data, IGemmaTooltip tip) {
        NBTTagList patterns = data.getTagList("patterns", 10);
        for (int i = 0; i < patterns.tagCount(); i++) {
            NBTTagCompound row = patterns.getCompoundTagAt(i);
            ItemStack stack = new ItemStack(row.getCompoundTag("item"));
            if (stack.isEmpty()) continue;
            TooltipContent name = row.hasKey("count", 99)
                    ? Hud.text("ae2.pattern.counted_item", Role.TITLE, stack.getTextComponent(), Hud.number(row.getLong("count")))
                    : TooltipContent.text(stack.getTextComponent(), Role.TITLE);
            TooltipContent label = Hud.text(row.getBoolean("extended") ? "ae2.pattern.extended_slot" : "ae2.pattern.slot",
                    Role.TITLE, row.getInteger("slot"));
            TooltipContent icon = TooltipContent.item(stack, 0.75F);
            int others = row.getInteger("byproducts");
            tip.addLine((others > 0 ? TooltipLayout.row(label, icon, name, Hud.text("ae2.pattern.byproducts", Role.INFO, others))
                    : TooltipLayout.row(label, icon, name)).gap(3));
        }
        if (data.getInteger("patternsMore") > 0) Hud.row(tip, "ae2.pattern.more", data.getInteger("patternsMore"));
    }
}
