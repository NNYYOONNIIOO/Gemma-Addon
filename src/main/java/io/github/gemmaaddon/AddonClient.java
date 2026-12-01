package io.github.gemmaaddon;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.ModContainer;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.input.Mouse;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntSupplier;

@SideOnly(Side.CLIENT)
final class AddonClient {
    private static final String CONFIG = "darktire.gemma.gui.screens.config.";
    private static final String LIST_COUNT = "config.list.count";
    private static final String CONTROL = "key.categories.", TAB = "itemGroup.";
    private static final int ADD = 0, DONE = 1, CLEAR = 487, LIMIT = 128;
    private static final int LIST_TOP = 64, LIST_ROW = 22, FOOTER = 104;
    private static final int CLEAR_Y_FROM_BOTTOM = 76;
    private static boolean initialized;
    private Map<String, String> listCountLanguage;
    private String listCountFormat;
    private static final Map<String, String[]> NAMES = new LinkedHashMap<>();
    static {
        NAMES.put("astralsorcery", new String[]{"astralsorcery", "AstralSorcery"});
        NAMES.put("botania", new String[]{"botania"});
        NAMES.put("mekanism", new String[]{"mekanism", "tabMekanism"});
        NAMES.put("thaumcraft", new String[]{"thaumcraft"});
        NAMES.put("botaniverse", new String[]{"botaniverse"});
        NAMES.put("ae2uel", new String[]{"appliedenergistics2", "ae2"});
        NAMES.put("ae2_utilix", new String[]{"ae2_utilix"});
        NAMES.put("environmentaltech", new String[]{"environmentaltech", "environmentaltech.et_legacy"});
        NAMES.put("mythicbotany", new String[]{"mythicbotany"});
        NAMES.put("advanced_botany", new String[]{"advanced_botany", "tabAB"});
        NAMES.put("deepmoblearning", new String[]{"deepmoblearning"});
        NAMES.put("fluxnetworks", new String[]{"fluxnetworks"});
        NAMES.put("ic2", new String[]{"ic2"});
        NAMES.put("advanced_solar_panels", new String[]{"advanced_solar_panels", "AdvancedSolarPanel"});
        NAMES.put("super_solar_panels", new String[]{"super_solar_panels", "SSPSourceTab"});
        NAMES.put("thaumicwonders", new String[]{"thaumicwonders"});
        NAMES.put("packaged_botania", new String[]{"packaged_botania"});
        NAMES.put("farmers_future_delight", new String[]{"farmers_future_delight"});
        NAMES.put("toilet_logistics", new String[]{"toilet_logistics"});
        NAMES.put("mekanism_extras", new String[]{"mekanism_extras"});
        NAMES.put("mekceumoremachine", new String[]{"mekceumoremachine", "tabmekaceumoremachine"});
        NAMES.put("thermalexpansion", new String[]{"thermalexpansion", "thermalexpansion.creativeTab"});
        for (String mod : new String[]{"avaritia", "denseneutroncollectors", "randomthings", "tiab", "botania_applie",
                "tconstruct", "nuclearcraft", "mekanismmultiblockmachine", "ae2stuff", "threng", "cogworkbridge"}) {
            NAMES.put(mod, new String[]{mod});
        }
    }

    static void init() {
        if (initialized) return;
        initialized = true;
        MinecraftForge.EVENT_BUS.register(new AddonClient());
    }

    @SubscribeEvent public void open(GuiOpenEvent event) {
        GuiScreen screen = event.getGui();
        if (screen == null || !screen.getClass().getName().startsWith(CONFIG)) return;
        localizeSidebar();
    }

    private static String normalized(String word) { return word.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", ""); }

    @SuppressWarnings("unchecked")
    private static Map<String, String> clientTranslations() {
        Object locale = ReadAccess.get(I18n.class, "i18nLocale", "field_135054_a");
        Object raw = ReadAccess.get(locale, "properties", "field_135032_a");
        return raw instanceof Map ? (Map<String, String>)raw : null;
    }

    static void localizeSidebar() {
        Map<String, String> lang = clientTranslations();
        if (lang == null) return;
        Set<String> categories = new LinkedHashSet<>();
        for (KeyBinding key : Minecraft.getMinecraft().gameSettings.keyBindings) categories.add(key.getKeyCategory());
        Map<String, Set<CreativeTabs>> tabsByNamespace = new LinkedHashMap<>();
        Map<CreativeTabs, Set<String>> namespacesByTab = new LinkedHashMap<>();
        for (Item item : Item.REGISTRY) {
            ResourceLocation id = item.getRegistryName();
            if (id == null) continue;
            for (CreativeTabs tab : item.getCreativeTabs()) {
                if (tab == null || tab == CreativeTabs.SEARCH) continue;
                tabsByNamespace.computeIfAbsent(id.getNamespace(), k -> new LinkedHashSet<>()).add(tab);
                namespacesByTab.computeIfAbsent(tab, k -> new LinkedHashSet<>()).add(id.getNamespace());
            }
        }
        Set<String> knownTabNames = new LinkedHashSet<>();
        for (String[] aliases : NAMES.values()) for (String alias : aliases) knownTabNames.add(normalized(alias));
        Map<String, ModContainer> mods = new LinkedHashMap<>();
        for (ModContainer mod : Loader.instance().getModList()) {
            mods.put(mod.getModId().toLowerCase(Locale.ROOT), mod);
        }
        for (Map.Entry<String, String[]> entry : NAMES.entrySet()) {
            String mod = entry.getKey();
            String[] aliases = entry.getValue();
            String label = controlLabel(aliases, categories, lang);
            if (label.isEmpty()) {
                Set<CreativeTabs> tabs = new LinkedHashSet<>(tabsByNamespace.getOrDefault(mod, Collections.emptySet()));
                tabs.addAll(tabsByNamespace.getOrDefault(aliases[0], Collections.emptySet()));
                label = creativeLabel(mod, aliases, tabs, namespacesByTab, knownTabNames, lang);
            }
            if (label.isEmpty()) label = modName(mod, aliases, mods);
            lang.put("config.category.providers." + mod, label);
        }
    }

    private static String controlLabel(String[] aliases, Set<String> categories, Map<String, String> lang) {
        for (String alias : aliases) {
            String exact = CONTROL + alias;
            String label = categories.contains(exact) ? localized(lang, exact) : "";
            if (!label.isEmpty()) return label;
            for (String key : categories) {
                String name = key.startsWith(CONTROL) ? key.substring(CONTROL.length()) : key;
                if (!normalized(name).equals(normalized(alias))) continue;
                label = localized(lang, key);
                if (!label.isEmpty()) return label;
            }
        }
        return "";
    }

    private static String creativeLabel(String mod, String[] aliases, Set<CreativeTabs> tabs,
                                        Map<CreativeTabs, Set<String>> namespacesByTab, Set<String> knownTabNames,
                                        Map<String, String> lang) {
        // Aliases identify real tabs, not language keys. IC2 and ic2 are distinct translation keys.
        for (String alias : aliases) for (CreativeTabs tab : tabs) {
            if (!normalized(tab.getTabLabel()).equals(normalized(alias))) continue;
            String label = localized(lang, TAB + tab.getTabLabel());
            if (!label.isEmpty()) return label;
        }
        for (CreativeTabs tab : tabs) {
            String tabLabel = tab.getTabLabel();
            // Thermal Series tabs are shared even when only one mod contributes to a particular tab.
            if (tabLabel.startsWith("thermalseries.")) continue;
            // An addon can insert its items into another mod's tab without owning its name.
            if (knownTabNames.contains(normalized(tabLabel)) || namespacesByTab.get(tab).stream()
                    .anyMatch(namespace -> !namespace.equals(mod) && !namespace.equals(aliases[0]))) continue;
            String label = localized(lang, TAB + tabLabel);
            if (!label.isEmpty()) return label;
        }
        return "";
    }

    private static String modName(String group, String[] aliases, Map<String, ModContainer> mods) {
        ModContainer mod = mods.get(group);
        if (mod == null) {
            for (String alias : aliases) {
                mod = mods.get(alias.toLowerCase(Locale.ROOT));
                if (mod != null) break;
            }
        }
        return mod == null || mod.getName().trim().isEmpty() ? group : mod.getName();
    }

    private static String localized(Map<String, String> lang, String key) {
        String value = lang.get(key);
        return value == null || value.trim().isEmpty() ? "" : value;
    }

    private static boolean aeEnergyList(GuiScreen screen) {
        if (!screen.getClass().getName().equals(CONFIG + "ConfigListScreen")) return false;
        Object option = ReadAccess.get(screen, "option");
        return Hud.option("ae2uel", "energy_blocks").equals(ReadAccess.call(option, "id"));
    }

    @SuppressWarnings("unchecked")
    @SubscribeEvent public void drawList(GuiScreenEvent.DrawScreenEvent.Pre event) {
        GuiScreen screen = event.getGui();
        if (!aeEnergyList(screen) || !ReadAccess.yes(ReadAccess.call(screen, "editable"))) return;
        Object raw = ReadAccess.call(screen, "values");
        if (!(raw instanceof List)) return;
        List<String> entries = (List<String>)raw;
        boolean rebuild = false;
        int visibleRows = Math.max(1, (screen.height - LIST_TOP - FOOTER) / LIST_ROW);
        if (!Integer.valueOf(visibleRows).equals(ReadAccess.get(screen, "visibleRows"))) {
            setListInt(screen, "visibleRows", visibleRows);
            ReadAccess.call(screen, "reveal");
            rebuild = true;
        }
        if (entries.isEmpty() || (entries.size() < LIMIT && validBlockId(entries.get(entries.size() - 1)))) {
            List<String> extended = new ArrayList<>(entries);
            extended.add("");
            ReadAccess.call(screen, "set", extended);
            rebuild = true;
        }
        if (rebuild) ReadAccess.call(screen, "rebuild");
        Object buttons = ReadAccess.get(screen, "buttonList", "field_146292_n");
        if (!(buttons instanceof List)) return;
        List<GuiButton> list = (List<GuiButton>)buttons;
        GuiButton add = list.stream().filter(button -> button.id == ADD).findFirst().orElse(null);
        if (add == null) return;
        // Use the original action row for Clear. The native count has its own space to the
        // right of that row and the native help and footer stay below both buttons.
        int clearY = screen.height - CLEAR_Y_FROM_BOTTOM;
        add.y = clearY - LIST_ROW;
        if (list.stream().noneMatch(button -> button.id == CLEAR)) list.add(clearButton(screen, add, clearY));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void drawListCount(GuiScreenEvent.DrawScreenEvent.Pre event) {
        restoreListCount();
        if (!aeEnergyList(event.getGui())) return;
        Object draft = ReadAccess.call(event.getGui(), "values");
        Map<String, String> lang = clientTranslations();
        if (!(draft instanceof List) || lang == null || !lang.containsKey(LIST_COUNT)) return;
        long entries = ((List<?>)draft).stream().filter(AddonClient::filledEntry).count();
        // Keep Gemma's renderedSize (and thus its text fields and scrolling) intact. The
        // native label is the only caller of this translation during this screen's draw.
        String label = I18n.format(LIST_COUNT, entries).replace("%", "%%");
        listCountLanguage = lang;
        listCountFormat = lang.put(LIST_COUNT, label);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void afterListDraw(GuiScreenEvent.DrawScreenEvent.Post event) { restoreListCount(); }

    @SubscribeEvent public void afterFrame(TickEvent.RenderTickEvent event) {
        // Also restore the translation if another handler canceled the screen draw.
        if (event.phase == TickEvent.Phase.END) restoreListCount();
    }

    private void restoreListCount() {
        if (listCountLanguage == null) return;
        listCountLanguage.put(LIST_COUNT, listCountFormat);
        listCountLanguage = null;
        listCountFormat = null;
    }

    private static GuiButton clearButton(GuiScreen screen, GuiButton add, int y) {
        String title = I18n.format("gemma_addon.config.clear");
        Object config = ReadAccess.get(screen, "config");
        Class<?> configValues = ReadAccess.type("darktire.gemma.config.ConfigValues");
        if (config != null && configValues != null) {
            try {
                Constructor<?> constructor = add.getClass().getDeclaredConstructor(int.class, int.class, int.class,
                        int.class, int.class, String.class, IntSupplier.class, configValues);
                constructor.setAccessible(true);
                IntSupplier color = () -> (Integer)ReadAccess.call(screen, "themeColor");
                return (GuiButton)constructor.newInstance(CLEAR, add.x, y, add.width, add.height, title, color, config);
            } catch (ReflectiveOperationException ignored) { }
        }
        return new GuiButton(CLEAR, add.x, y, add.width, add.height, title);
    }

    private static void setListInt(GuiScreen screen, String member, int value) {
        Field field = ReadAccess.field(screen.getClass(), member);
        if (field == null) return;
        try { field.setInt(screen, value); }
        catch (IllegalAccessException ignored) { }
    }

    static boolean validBlockId(String value) { return value != null && value.trim().matches("[a-z0-9_.-]+:[a-z0-9_./-]+"); }

    // ConfigListScreen handles its own button clicks, bypassing ActionPerformedEvent.
    @SubscribeEvent public void clickListActions(GuiScreenEvent.MouseInputEvent.Pre event) {
        GuiScreen screen = event.getGui();
        if (!aeEnergyList(screen) || !ReadAccess.yes(ReadAccess.call(screen, "editable"))
                || Mouse.getEventButton() != 0 || !Mouse.getEventButtonState()) return;
        Minecraft mc = Minecraft.getMinecraft();
        int x = Mouse.getEventX() * screen.width / mc.displayWidth;
        int y = screen.height - Mouse.getEventY() * screen.height / mc.displayHeight - 1;
        Object buttons = ReadAccess.get(screen, "buttonList", "field_146292_n");
        if (!(buttons instanceof List)) return;
        for (Object button : (List<?>)buttons) if (button instanceof GuiButton) {
            GuiButton b = (GuiButton)button;
            if (!b.enabled || !b.visible || x < b.x || x >= b.x + b.width || y < b.y || y >= b.y + b.height) continue;
            if (b.id == DONE) {
                cleanList(screen);
                return;
            }
            if (b.id == CLEAR) {
                b.playPressSound(mc.getSoundHandler());
                clearList(screen);
                event.setCanceled(true);
                return;
            }
        }
    }

    private static void clearList(GuiScreen screen) {
        ReadAccess.call(screen, "set", Collections.singletonList(""));
        setListInt(screen, "scroll", 0);
        setListInt(screen, "focusedRow", -1);
        ReadAccess.call(screen, "rebuild");
    }

    private static boolean filledEntry(Object entry) {
        return entry instanceof String && !((String)entry).trim().isEmpty();
    }

    private static void cleanList(GuiScreen screen) {
        Object raw = ReadAccess.call(screen, "values");
        if (!(raw instanceof List)) return;
        List<String> keep = new ArrayList<>();
        for (Object e : (List<?>)raw) if (filledEntry(e)) keep.add(((String)e).trim());
        ReadAccess.call(screen, "set", keep);
    }

}
