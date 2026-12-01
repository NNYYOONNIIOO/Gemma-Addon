package io.github.gemmaaddon;

import darktire.gemma.api.storage.StorageView;
import darktire.gemma.api.tooltip.IGemmaContent;
import darktire.gemma.api.tooltip.IGemmaTooltip;
import darktire.gemma.api.tooltip.TooltipContent;
import darktire.gemma.api.tooltip.TooltipLayout;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.text.ITextComponent;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidTank;
import net.minecraftforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

final class MachineHud {
    private static final int ITEMS_PER_ROW = 9;

    private MachineHud() {}

    static boolean finite(Object n) { return n instanceof Number && Double.isFinite(((Number) n).doubleValue()); }

    static Object value(Object self, String method, String... fields) {
        Object got = ReadAccess.call(self, method);
        return got != null ? got : ReadAccess.get(self, fields);
    }

    static void putCycle(NBTTagCompound out, String key, Object current, Object maximum) {
        if (finite(current) && finite(maximum) && ((Number) maximum).longValue() > 0) {
            long max = ((Number) maximum).longValue();
            out.setLong(key, Math.max(0, Math.min(max, ((Number) current).longValue())));
            out.setLong(key + "Max", max);
        }
    }

    static void putFraction(NBTTagCompound out, Object current, Object maximum) {
        if (finite(current) && finite(maximum) && ((Number) maximum).doubleValue() > 0) {
            out.setDouble("work", Math.max(0, Math.min(1, ((Number) current).doubleValue() / ((Number) maximum).doubleValue())));
        }
    }

    static void progress(NBTTagCompound data, IGemmaTooltip tip) {
        if (data.hasKey("work", 99)) {
            Hud.row(tip, "machine.progress_percent", Hud.amount(data.getDouble("work") * 100));
        }
    }

    static void contents(NBTTagCompound data, IGemmaTooltip tip, String... inventories) {
        List<IGemmaContent> icons = new ArrayList<>(ITEMS_PER_ROW);
        for (String inventory : inventories) {
            NBTTagList stacks = data.getTagList(inventory, 10);
            for (int i = 0; i < stacks.tagCount(); i++) {
                ItemStack stack = new ItemStack(stacks.getCompoundTagAt(i));
                if (stack.isEmpty()) continue;
                icons.add(TooltipContent.item(stack, 1.0F));
                if (icons.size() == ITEMS_PER_ROW) {
                    tip.addLine(TooltipLayout.row(icons.toArray(new IGemmaContent[0])).gap(0));
                    icons.clear();
                }
            }
        }
        if (!icons.isEmpty()) tip.addLine(TooltipLayout.row(icons.toArray(new IGemmaContent[0])).gap(0));
    }

    static void drawUsage(NBTTagCompound data, IGemmaTooltip tip, String unit) {
        if (data.hasKey("draw", 99)) tip.addLine(Hud.text("machine.draw", Hud.POWER_CONSUMPTION, Hud.amount(data.getDouble("draw")), unit));
    }

    static void upgrades(NBTTagCompound data, IGemmaTooltip tip) {
        upgrades(data, tip, "upgradeItems");
    }

    static void upgrades(NBTTagCompound data, IGemmaTooltip tip, String slot) {
        Hud.countedStacks(tip, data, slot, "machine.upgrade.label");
    }

    static void installedUpgrade(IGemmaTooltip tip, ItemStack icon, ITextComponent fallbackName, long count) {
        String label = "machine.upgrade.label";
        tip.addLine(icon.isEmpty() ? Hud.itemRow(label, icon, fallbackName, count) : Hud.countedItemRow(label, icon, count));
    }

    static void inventory(NBTTagList out, Object input) {
        if (input instanceof IItemHandler) {
            IItemHandler handler = (IItemHandler)input;
            for (int i = 0; i < handler.getSlots() && out.tagCount() < 18; i++) Hud.stack(out, handler.getStackInSlot(i));
        } else {
            forEachStack(input, stack -> Hud.stack(out, stack));
        }
    }

    static void groupedUpgrades(NBTTagCompound out, Object input) {
        List<ItemStack> groups = new ArrayList<>();
        forEachStack(input, stack -> {
            if (stack == null || stack.isEmpty()) return;
            for (ItemStack group : groups) {
                if (ItemStack.areItemsEqual(group, stack) && ItemStack.areItemStackTagsEqual(group, stack)) {
                    group.grow(stack.getCount());
                    return;
                }
            }
            if (groups.size() < 18) groups.add(stack.copy());
        });
        if (groups.isEmpty()) return;
        NBTTagList rows = new NBTTagList();
        for (ItemStack group : groups) {
            int count = group.getCount();
            group.setCount(1);
            NBTTagCompound row = group.writeToNBT(new NBTTagCompound());
            row.setLong("gemmaCount", count);
            rows.appendTag(row);
        }
        out.setTag("upgradeItems", rows);
    }

    private static void forEachStack(Object input, Consumer<ItemStack> accept) {
        if (input instanceof IItemHandler) {
            IItemHandler handler = (IItemHandler)input;
            for (int i = 0; i < handler.getSlots(); i++) accept.accept(handler.getStackInSlot(i));
        } else if (input instanceof Iterable) {
            for (Object stack : (Iterable<?>)input) if (stack instanceof ItemStack) accept.accept((ItemStack)stack);
        } else if (input instanceof ItemStack[]) {
            for (ItemStack stack : (ItemStack[])input) accept.accept(stack);
        }
    }

    static void drawFluids(IGemmaTooltip tip, NBTTagCompound n) {
        NBTTagList fluids = n.getTagList("fluids", 10);
        for (int i = 0; i < fluids.tagCount(); i++) {
            NBTTagCompound tank = fluids.getCompoundTagAt(i);
            long max = tank.getLong("max"), amount = tank.getLong("amount");
            if (max <= 0) continue;
            FluidStack fluid = FluidStack.loadFluidStackFromNBT(tank.getCompoundTag("fluid"));
            if (fluid != null) tip.addLine(TooltipContent.storage(StorageView.fluid(fluid, amount, max)));
            else tip.addLine(Hud.slot("machine_fluid", "machine.empty_fluid", "mB", 0xFF6685B7, 0, max));
        }
    }

    static void fluid(NBTTagList out, Object o) {
        fluid(out, o, null);
    }

    static void fluid(NBTTagList out, Object o, String role) {
        if (!(o instanceof IFluidTank) || out.tagCount() >= 12) return;
        IFluidTank tank = (IFluidTank) o;
        if (tank.getCapacity() <= 0) return;
        NBTTagCompound n = new NBTTagCompound();
        n.setLong("max", tank.getCapacity());
        n.setLong("amount", tank.getFluidAmount());
        if (role != null) n.setString("role", role);
        FluidStack fluid = tank.getFluid();
        if (fluid != null && fluid.amount > 0) n.setTag("fluid", fluid.writeToNBT(new NBTTagCompound()));
        out.appendTag(n);
    }
}
