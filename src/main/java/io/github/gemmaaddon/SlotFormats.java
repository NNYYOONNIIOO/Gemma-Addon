package io.github.gemmaaddon;

import com.google.gson.JsonPrimitive;
import darktire.gemma.addons.capability.ResolvedSlotStyle;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.impl.ConfigHandler;
import darktire.gemma.api.storage.StorageSlotType;
import darktire.gemma.api.storage.StorageView;
import darktire.gemma.config.ConfigOption;
import darktire.gemma.config.ConfigOverlay;
import darktire.gemma.config.ConfigValues;
import darktire.gemma.data.SparseDocument;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.Loader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Client format overrides use the same draft and save lifecycle as other Gemma options. */
public final class SlotFormats {
    private static final String EDITOR_ID = "gemma:providers.storage.slots.slot_type_formats";
    private static final String DISPLAY_LABEL = "gemma_addon.config.slot_formats";
    private static final String OVERRIDE_MARKER = "gemmaAddonFormatOverride";
    static final String AMOUNT = "AMOUNT", PERCENT = "PERCENT";

    private SlotFormats() { }

    static void register(IGemmaCommonRegistrar registrar) {
        ConfigHandler handler = ConfigHandler.INSTANCE;
        registrar.addConfig(new ResourceLocation(EDITOR_ID), Collections.<String>emptyList(), DISPLAY_LABEL);
        editor().childOf(handler.builtin.SLOTS);
        if (Loader.isModLoaded("appliedenergistics2")) type(registrar, "ae_energy", "slot.ae_energy", "AE", 0xFFAB7DFF);
        if (Loader.isModLoaded("ic2")) type(registrar, "eu_energy", "slot.eu_energy", "EU", 0xFFDB544D);
        if (Loader.isModLoaded("mekanism")) type(registrar, "mek_energy", "slot.mek_energy", "J", 0xFF8FC2EC);
        if (Loader.isModLoaded("nuclearcraft")) {
            type(registrar, "nc_energy", "machine.energy", "RF", 0xFFFF754E);
            type(registrar, "nc_heat", "nc.heat", "", 0xFFD77547);
            type(registrar, "machine_fluid", "machine.empty_fluid", "mB", 0xFF6685B7);
        }
        if (Loader.isModLoaded("mythicbotany") || Loader.isModLoaded("packaged_botania")) {
            type(registrar, "infuser.crafting_mana", "infuser.crafting_mana", "Mana", 0xFF00C6FF);
        }
        if (Loader.isModLoaded("mythicbotany")) type(registrar, "ritual_progress", "ritual.progress", "tick", 0xFF49BC74);
        if (Loader.isModLoaded("packaged_botania")) type(registrar, "water", "water", "mB", 0xFF3F76E4);
        if (Loader.isModLoaded("thaumicwonders")) type(registrar, "tw_flux", "wonders.flux", "", 0xFF874FC4);
        if (Loader.isModLoaded("avaritia") || Loader.isModLoaded("denseneutroncollectors")) {
            type(registrar, "neutron_collection", "neutron.collection", "", 0xFF998ABB);
        }
        if (Loader.isModLoaded("avaritia")) type(registrar, "neutron_compression", "neutron.compression", "", 0xFF998ABB);
    }

    private static void type(IGemmaCommonRegistrar registrar, String id, String label, String unit, int color) {
        registrar.registerStorageSlotType(StorageSlotType.of(Hud.id(id)).label("gemma_addon.hud." + label)
                .preview(32000, 50000, unit).color(color));
    }

    public static boolean isEditor(ConfigOption<?> option) { return option != null && EDITOR_ID.equals(option.id()); }
    static ConfigOption<?> editor() { return ConfigHandler.INSTANCE.option(EDITOR_ID); }

    public static List<ConfigOption<?>> navigationOptions(List<ConfigOption<?>> options) {
        ConfigOption<?> editor = editor();
        ConfigOption<?> legacy = ConfigHandler.INSTANCE.builtin.SLOT_FORMAT;
        if (editor == null || !options.contains(editor) || !options.contains(legacy)) return options;
        List<ConfigOption<?>> result = new ArrayList<>(options);
        result.remove(editor);
        result.set(result.indexOf(legacy), editor);
        return result;
    }

    enum Category {
        ENERGY, GAS, FLUID, MANA, ESSENTIA, STARLIGHT, FLUX, HEAT, PROGRESS, OTHER;

        final String id = name().toLowerCase(Locale.ROOT);
    }

    private static Category category(StorageView view) {
        Category type = category(view.getTypeId().getPath(), view.getUnit());
        return type == Category.OTHER && view.getFluid() != null ? Category.FLUID : type;
    }

    // The registry identifies individual resources for rendering. Collapse those IDs only for the format setting.
    private static Category category(String path, String unit) {
        if (path.startsWith("gas/") || path.endsWith("_gas")) return Category.GAS;
        if (path.startsWith("essentia/") || path.startsWith("thaumcraft/essentia/") || path.endsWith("_essentia")) {
            return Category.ESSENTIA;
        }
        if (path.startsWith("fluid/") || path.endsWith("_fluid") || path.startsWith("ae2_utilix/tank_")
                || path.equals("water") || unit.equals("mB")) return Category.FLUID;
        if (path.equals("mana") || path.endsWith("_mana") || unit.equalsIgnoreCase("mana")) return Category.MANA;
        if (path.equals("starlight")) return Category.STARLIGHT;
        if (path.equals("tw_flux")) return Category.FLUX;
        if (path.equals("heat") || path.endsWith("_heat")) return Category.HEAT;
        if (path.equals("progress") || path.endsWith("_progress") || path.equals("neutron_collection")
                || path.equals("neutron_compression")) return Category.PROGRESS;
        if (path.equals("energy") || path.endsWith("_energy")) return Category.ENERGY;
        switch (unit) {
            case "FE": case "RF": case "EU": case "AE": case "J": case "IF": case "MJ":
                return Category.ENERGY;
            default:
                return Category.OTHER;
        }
    }

    public static SparseDocument apply(StorageView view, ConfigValues config, SparseDocument user) {
        if (view.getKind() != StorageView.Kind.SLOT) return user;
        String mode = mode(config, category(view));
        return mode == null ? user : user.with(new JsonPrimitive(mode), "format", "mode")
                .with(new JsonPrimitive(true), OVERRIDE_MARKER);
    }

    static String mode(ConfigValues config, Category category) {
        ConfigOption<?> option = editor();
        return option == null ? null : mode(entries(config, option), category);
    }

    private static String mode(List<String> entries, Category category) {
        String key = category.id + "=";
        String inherited = null;
        boolean conflict = false;
        for (String entry : entries) {
            int split = entry.indexOf('=');
            if (split < 1) continue;
            String value = entry.substring(split + 1);
            if (!AMOUNT.equals(value) && !PERCENT.equals(value)) continue;
            if (entry.startsWith(key)) return value;

            // Earlier builds stored namespace:resource IDs. Promote only non-conflicting choices.
            int namespace = entry.indexOf(':');
            if (namespace > 0 && namespace + 1 < split
                    && category(entry.substring(namespace + 1, split), "") == category) {
                conflict |= inherited != null && !value.equals(inherited);
                inherited = value;
            }
        }
        return conflict ? null : inherited;
    }

    public static String explicitText(StorageView view, ResolvedSlotStyle style) {
        String custom = view.getText();
        if (custom == null) return null;
        // An opted-in percentage also applies to providers with custom amount/unit formatting.
        return style.percent && style.document().get(OVERRIDE_MARKER) != null ? null : custom;
    }

    static void saveMode(ConfigOverlay config, ConfigOption<?> option, Category category, String mode) {
        List<String> previous = entries(config, option);
        List<String> formats = new ArrayList<>();
        for (Category candidate : Category.values()) {
            String value = candidate == category ? mode : mode(previous, candidate);
            if (value != null) formats.add(candidate.id + "=" + value);
        }
        config.restore(option, formats);
    }

    @SuppressWarnings("unchecked")
    private static List<String> entries(ConfigValues config, ConfigOption<?> option) {
        Object entries = config.get(option);
        return entries instanceof List ? (List<String>)entries : Collections.emptyList();
    }
}
