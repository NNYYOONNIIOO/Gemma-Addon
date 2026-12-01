package io.github.gemmaaddon;

import darktire.gemma.addons.capability.StorageFormatting;
import darktire.gemma.api.DisplayData;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.TargetContext;
import darktire.gemma.api.IGemmaDisplayProvider;
import darktire.gemma.api.IGemmaServerDataProvider;
import darktire.gemma.api.impl.ConfigHandler;
import darktire.gemma.api.storage.StorageSlotType;
import darktire.gemma.api.storage.StorageView;
import darktire.gemma.config.ConfigOption;
import darktire.gemma.api.tooltip.IGemmaContent;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import darktire.gemma.api.tooltip.IGemmaTooltip;
import darktire.gemma.api.tooltip.LayoutParams;
import darktire.gemma.api.tooltip.TooltipContent;
import darktire.gemma.api.tooltip.TooltipItem;
import darktire.gemma.api.tooltip.TooltipLayout;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.common.config.Property;

import javax.annotation.Nullable;
import java.text.NumberFormat;

public final class Hud {
    static final Role POWER_CONSUMPTION = Role.DANGER;
    static final Role POWER_GENERATION = Role.SUCCESS;

    private Hud() { }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(GemmaAddon.MOD_ID, path);
    }

    public static String option(String group, String feature) {
        return "gemma:providers." + group + "." + feature;
    }

    public static void options(IGemmaCommonRegistrar registrar, String group, String... features) {
        for (String feature : features) {
            registrar.addConfig(new ResourceLocation(option(group, feature)), true,
                    "config.provider.gemma_addon." + group + "." + feature);
        }
    }

    static void splitOptions(IGemmaCommonRegistrar registrar, String group, String previous, String... features) {
        ConfigHandler handler = ConfigHandler.INSTANCE;
        // Gemma has already opened the local config for plugin registration.
        Object source = ReadAccess.get(handler, "registrationSource");
        Configuration file = source instanceof Configuration ? (Configuration)source : null;
        String category = "gemma.providers." + group;
        Property legacy = file != null && file.hasKey(category, previous) ? file.getCategory(category).get(previous) : null;
        boolean migrateDisabled = legacy != null && legacy.isBooleanValue() && !legacy.getBoolean();
        for (String feature : features) {
            boolean inherit = migrateDisabled && !file.hasKey(category, feature);
            options(registrar, group, feature);
            if (inherit) {
                ConfigOption<?> option = handler.option(option(group, feature));
                handler.restore(option, false);
            }
        }
    }

    static void upgradeHold(IGemmaCommonRegistrar registrar, String group, String parent) {
        childOption(registrar, group, parent + "_hold", parent, true, "config.provider.gemma_addon.upgrades_hold");
    }

    static void childOption(IGemmaCommonRegistrar registrar, String group, String child, String parent, boolean value, String label) {
        String id = option(group, child);
        registrar.addConfig(new ResourceLocation(id), value, label);
        // The registration API does not expose Gemma's native config dependencies.
        Object handler = ReadAccess.get(ReadAccess.type("darktire.gemma.api.impl.ConfigHandler"), "INSTANCE");
        Object master = ReadAccess.call(handler, "option", option(group, parent));
        if (master != null) ReadAccess.call(ReadAccess.call(handler, "option", id), "childOf", master);
    }

    public static <T> void collect(IGemmaCommonRegistrar registrar, ResourceLocation key, Class<T> type,
                                   Snapshot<T> reader) {
        collectTiles(registrar, key, (context, tile, data) -> {
            if (type.isInstance(tile)) reader.read(context, type.cast(tile), data);
        }, type);
    }

    public static void collectTiles(IGemmaCommonRegistrar registrar, ResourceLocation key,
                                    Snapshot<TileEntity> reader, Class<?>... types) {
        IGemmaServerDataProvider provider = IGemmaServerDataProvider.builder(key)
                .getNBTData((context, packet) -> {
                    TileEntity target = context.getTileEntity();
                    if (target == null) return;
                    NBTTagCompound data = new NBTTagCompound();
                    reader.read(context, target, data);
                    if (!data.isEmpty()) packet.setTag(key.toString(), data);
                }).build();
        for (Class<?> type : types) registrar.registerServerDataProvider(provider, type);
    }

    public static void collectTargets(IGemmaCommonRegistrar registrar, ResourceLocation key,
                                      Snapshot<Object> reader, Class<?>... types) {
        IGemmaServerDataProvider provider = IGemmaServerDataProvider.builder(key).getNBTData((context, packet) -> {
            Object target = context.getTarget();
            if (target == null) return;
            NBTTagCompound data = new NBTTagCompound();
            reader.read(context, target, data);
            if (!data.isEmpty()) packet.setTag(key.toString(), data);
        }).build();
        for (Class<?> type : types) registrar.registerServerDataProvider(provider, type);
    }

    public static void register(IGemmaClientRegistrar registrar, String group, String feature,
                                int priority, Display writer, Class<?>... types) {
        IGemmaDisplayProvider provider = IGemmaDisplayProvider.builder(id(group + "/" + feature))
                .enableKey(option(group, feature)).priority(priority).tooltip(writer::write).build();
        for (Class<?> type : types) registrar.registerDisplayProvider(provider, type);
    }

    @FunctionalInterface public interface Display {
        void write(TargetContext context, DisplayData display, IGemmaTooltip tooltip);
    }

    public static void row(IGemmaTooltip tip, String key, Object... args) {
        tip.addLine(text(key, Role.TITLE, args));
    }

    public static ITextComponent colored(ITextComponent text, TextFormatting color) {
        text.getStyle().setColor(color);
        return text;
    }

    public static ITextComponent lang(String key, Object... args) { return new TextComponentTranslation(key, args); }

    public static void state(IGemmaTooltip tip, String key, boolean enabled) {
        row(tip, key, colored(tr(enabled ? "common.on" : "common.off"), enabled ? TextFormatting.GREEN : TextFormatting.GRAY));
    }

    static void statusLine(IGemmaTooltip tip, boolean active, String activeKey, String inactiveKey) {
        tip.addLine(text(active ? activeKey : inactiveKey, active ? Role.SUCCESS : Role.TITLE));
    }

    public static void put(NBTTagCompound data, String key, Object value) {
        if (value instanceof Number && Double.isFinite(((Number) value).doubleValue())) data.setDouble(key, ((Number) value).doubleValue());
        else if (value instanceof Boolean) data.setBoolean(key, (Boolean) value);
        else if (value instanceof String && !((String)value).isEmpty()) data.setString(key, (String)value);
    }

    public static void stack(NBTTagList list, ItemStack stack) {
        if (stack != null && !stack.isEmpty() && list.tagCount() < 18) list.appendTag(stack.writeToNBT(new NBTTagCompound()));
    }

    public static void stacks(IGemmaTooltip tip, NBTTagCompound data, String slot, String label, boolean showCount) {
        NBTTagList stacks = data.getTagList(slot, 10);
        for (int i = 0; i < stacks.tagCount(); i++) {
            NBTTagCompound tag = stacks.getCompoundTagAt(i);
            ItemStack stack = new ItemStack(tag);
            if (stack.isEmpty()) continue;
            long count = stackCount(tag, stack);
            tip.addLine(itemRow(label, stack, stack.getTextComponent(), showCount ? count : null));
        }
    }

    static void countedStacks(IGemmaTooltip tip, NBTTagCompound data, String slot, String label) {
        NBTTagList stacks = data.getTagList(slot, 10);
        for (int i = 0; i < stacks.tagCount(); i++) {
            NBTTagCompound tag = stacks.getCompoundTagAt(i);
            ItemStack stack = new ItemStack(tag);
            if (!stack.isEmpty()) tip.addLine(countedItemRow(label, stack, stackCount(tag, stack)));
        }
    }

    static long stackCount(NBTTagCompound tag, ItemStack stack) {
        return tag.hasKey("gemmaCount", 99) ? tag.getLong("gemmaCount") : stack.getCount();
    }

    static TooltipLayout countedItemRow(String label, ItemStack stack, long count) {
        return TooltipLayout.row(text(label, Role.TITLE), countedItem(stack, count)).gap(3);
    }

    static TooltipLayout countedItem(ItemStack stack, long count) {
        ItemStack icon = stack.copy();
        icon.setCount(1);
        // Long AE counts use the same compact format as Gemma inventory badges when they exceed four digits.
        String quantity = count < 10000 ? Long.toString(count) : StorageFormatting.amount(count, false);
        TooltipItem badge = new TooltipItem(TooltipContent.text(quantity, Role.AMOUNT).message(null))
                .layout(LayoutParams.DEFAULT.scale(0.75D));
        return TooltipLayout.overlay(
                TooltipContent.item(icon, 1F).message(number(count) + " × " + icon.getDisplayName()),
                TooltipLayout.rowItems(badge))
                .align(LayoutParams.Alignment.END, LayoutParams.Alignment.END);
    }

    public static String amount(double value) {
        NumberFormat nf = NumberFormat.getNumberInstance();
        nf.setMaximumFractionDigits(2);
        return nf.format(value);
    }

    public static IGemmaContent manaTask(String task, long amount, long capacity) {
        return TooltipContent.storage(StorageView.slot(id(task), amount, capacity).withColor(0xFF00C6FF)
                .withLabel("gemma_addon.hud." + task).withUnit("Mana"));
    }

    public static void platform(IGemmaTooltip tip, boolean complete) {
        tip.addLine(TooltipContent.text(lang("gemma.botania.terra.platform." + complete), complete ? Role.SUCCESS : Role.WARNING));
    }

    public static void spark(IGemmaTooltip tip, boolean attached) {
        tip.addLine(TooltipContent.text(lang("gemma.botania.terra.spark." + attached), attached ? Role.SUCCESS : Role.WARNING));
    }

    public static IGemmaContent slot(String id, String label, String unit, int color, long amount, long capacity) {
        return TooltipContent.storage(StorageView.slot(Hud.id(id), amount, capacity).withLabel("gemma_addon.hud." + label)
                .withUnit(unit).withColor(color));
    }

    public static void show(IGemmaClientRegistrar registrar, String group, String feature,
                            ResourceLocation snapshot, int priority, Rows writer, Class<?>... types) {
        IGemmaDisplayProvider provider = IGemmaDisplayProvider.builder(id(group + "/" + feature))
                .enableKey(option(group, feature)).priority(priority)
                .tooltip((context, display, tooltip) -> {
                    NBTTagCompound data = data(display, snapshot);
                    if (data != null) writer.write(data, tooltip);
                }).build();
        for (Class<?> type : types) registrar.registerDisplayProvider(provider, type);
    }

    static void showUpgrades(IGemmaClientRegistrar registrar, IGemmaCommonRegistrar config, String group, String feature,
                             ResourceLocation snapshot, int priority, Rows writer, Class<?>... types) {
        String holdOption = option(group, feature + "_hold");
        register(registrar, group, feature, priority, (context, display, tooltip) -> {
            if (config.isEnabled(holdOption) && (context == null || !context.showDetails())) return;
            NBTTagCompound data = data(display, snapshot);
            if (data != null) writer.write(data, tooltip);
        }, types);
    }

    public static NBTTagCompound data(DisplayData display, ResourceLocation key) {
        NBTTagCompound data = display.getServerData();
        return data.hasKey(key.toString(), 10) ? data.getCompoundTag(key.toString()) : null;
    }

    public static boolean from(TooltipItem row, ResourceLocation provider) {
        return row.getProvider() != null && provider.equals(row.getProvider().getUid());
    }

    public static TextComponentTranslation tr(String key, Object... args) {
        return new TextComponentTranslation("gemma_addon.hud." + key, args);
    }

    public static TooltipContent text(String key, Role role, Object... args) {
        return TooltipContent.text(tr(key, args), role);
    }

    public static IGemmaContent mana(long amount, long capacity) {
        return TooltipContent.storage(StorageView.slot(new ResourceLocation("botania", "mana"), amount, capacity)
                .withLabel("gemma_addon.hud.mana").withUnit("Mana").withColor(0xFF00C6FF));
    }

    public static IGemmaContent progress(int progress, int total) {
        return TooltipContent.storage(StorageView.slot(StorageSlotType.PROGRESS, progress, total)
                .withLabel("gemma_addon.hud.progress").withColor(0xFF49BC74));
    }

    public static void addStack(IGemmaTooltip tooltip, String label, ItemStack stack) {
        if (stack.isEmpty()) return;
        tooltip.addLine(itemRow(label, stack, stack.getTextComponent(), (long) stack.getCount()));
    }

    static TooltipLayout itemRow(String label, ItemStack icon, ITextComponent name, @Nullable Long count) {
        TooltipContent heading = text(label, Role.TITLE);
        TooltipContent value = count == null ? TooltipContent.text(name, Role.TITLE)
                : text("item.counted", Role.TITLE, name, number(count));
        if (icon.isEmpty()) return TooltipLayout.row(heading, value).gap(3);
        return TooltipLayout.row(heading, TooltipContent.item(icon, 0.75F), value).gap(3);
    }

    public static String number(long amount) {
        return NumberFormat.getIntegerInstance().format(amount);
    }

    @FunctionalInterface
    public interface Snapshot<T> {
        void read(TargetContext context, T target, NBTTagCompound data);
    }

    @FunctionalInterface
    public interface Rows {
        void write(NBTTagCompound data, IGemmaTooltip tooltip);
    }
}
