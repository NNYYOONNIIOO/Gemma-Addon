package io.github.gemmaaddon;

import darktire.gemma.addons.capability.ResolvedSlotStyle;
import darktire.gemma.addons.capability.StorageSlotRegistry;
import darktire.gemma.addons.capability.StorageSlotStyles;
import darktire.gemma.addons.mekanism.GasIdentity;
import darktire.gemma.api.impl.ConfigHandler;
import darktire.gemma.api.impl.ModuleRegistrar;
import darktire.gemma.api.storage.StorageSlotType;
import darktire.gemma.api.storage.StorageView;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import darktire.gemma.config.ConfigOption;
import darktire.gemma.config.ConfigOverlay;
import darktire.gemma.config.ConfigValues;
import darktire.gemma.gui.TextLayout;
import darktire.gemma.overlay.HudRenderContext;
import darktire.gemma.overlay.content.Element;
import darktire.gemma.overlay.theme.HudTheme;
import darktire.gemma.overlay.theme.HudThemeManager;
import darktire.gemma.overlay.theme.NamespaceColors;
import io.github.gemmaaddon.SlotFormats.Category;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntSupplier;

@SideOnly(Side.CLIENT)
public final class SlotFormatScreen extends GuiScreen {
    private static final String GEMMA_CONFIG_UI = "darktire.gemma.gui.screens.config.";
    private static final String TITLE = "gemma_addon.config.slot_formats";
    private static final int LIST_TOP = 54, ROW_HEIGHT = 32, DONE = 0, CANCEL = 1, RESET = 2;
    private final GuiScreen parent;
    private final ConfigOverlay draft;
    private final ConfigOption<?> option;
    private final ConfigOption<?> fallback = ConfigHandler.INSTANCE.builtin.SLOT_FORMAT;
    private final StorageSlotRegistry registry = ModuleRegistrar.instance().storageSlotTypes;
    private final Runnable restoreOverrides, restoreFallback;
    private final List<Row> rows = new ArrayList<>(), shown = new ArrayList<>();
    private GuiTextField search;
    private GuiButton resetButton;
    private int left, right, visibleRows, offset;
    private boolean returning;

    public static boolean open(GuiScreen parent, ConfigOption<?> option) {
        if (!SlotFormats.isEditor(option)) return false;
        Object draft = ReadAccess.get(parent, "draft");
        Object interaction = ReadAccess.get(parent, "interaction");
        Class<?> mode = ReadAccess.type(GEMMA_CONFIG_UI + "ConfigInteraction$Mode");
        Object editing = ReadAccess.get(mode, "LIST_EDITING");
        if (!(draft instanceof ConfigOverlay) || editing == null || interaction == null) return false;
        SlotFormatScreen child = new SlotFormatScreen(parent, (ConfigOverlay)draft, option);
        ReadAccess.call(parent, "releasePointer");
        ReadAccess.call(interaction, "enter", editing);
        Minecraft.getMinecraft().displayGuiScreen(child);
        return true;
    }

    public static String buttonLabel() { return I18n.format("gemma_addon.config.slot_formats.open"); }

    private SlotFormatScreen(GuiScreen parent, ConfigOverlay draft, ConfigOption<?> option) {
        this.parent = parent;
        this.draft = draft;
        this.option = option;
        restoreOverrides = draft.checkpoint(option);
        restoreFallback = draft.checkpoint(fallback);
        for (Category category : Category.values()) rows.add(new Row(category));
    }

    @Override public void initGui() {
        Keyboard.enableRepeatEvents(true);
        int panelWidth = Math.min(width - 26, 510);
        left = (width - panelWidth) / 2;
        right = left + panelWidth;
        visibleRows = Math.max(1, (height - LIST_TOP - 34) / ROW_HEIGHT);
        String query = search == null ? "" : search.getText();
        initControls(panelWidth - 4);
        search.setMaxStringLength(128);
        search.setText(query);
        filter();
    }

    private void initControls(int searchWidth) {
        int searchX = left + 2, searchY = 30, searchHeight = 20;
        int buttonWidth = Math.min(100, (searchWidth - 12) / 3), buttonY = height - 26;
        int doneX = right - 2 - buttonWidth, cancelX = doneX - buttonWidth - 6;
        String doneLabel = I18n.format("gui.done"), cancelLabel = I18n.format("gui.cancel");
        String resetLabel = I18n.format("config.reset");
        buttonList.clear();
        try {
            Constructor<? extends GuiTextField> input = gemmaWidget("ConfigTextField", GuiTextField.class,
                    int.class, FontRenderer.class, int.class, int.class, int.class, int.class, IntSupplier.class, ConfigValues.class);
            Constructor<? extends GuiButton> button = gemmaWidget("ConfigButton", GuiButton.class,
                    int.class, int.class, int.class, int.class, int.class, String.class, IntSupplier.class, ConfigValues.class);
            IntSupplier accent = () -> NamespaceColors.INSTANCE.get(option.namespace(), HudThemeManager.INSTANCE.active(draft)) & 0xFFFFFF;
            search = input.newInstance(2, fontRenderer, searchX, searchY, searchWidth, searchHeight, accent, draft);
            GuiButton done = button.newInstance(DONE, doneX, buttonY, buttonWidth, 20, doneLabel, accent, draft);
            GuiButton cancel = button.newInstance(CANCEL, cancelX, buttonY, buttonWidth, 20, cancelLabel, accent, draft);
            resetButton = button.newInstance(RESET, searchX, buttonY, buttonWidth, 20, resetLabel, accent, draft);
            buttonList.add(cancel);
            buttonList.add(done);
        } catch (ReflectiveOperationException | LinkageError | ClassCastException ignored) {
            // Keep the editor usable if a Gemma update changes these internal constructors.
            search = new GuiTextField(2, fontRenderer, searchX, searchY, searchWidth, searchHeight);
            buttonList.add(new GuiButton(CANCEL, cancelX, buttonY, buttonWidth, 20, cancelLabel));
            buttonList.add(new GuiButton(DONE, doneX, buttonY, buttonWidth, 20, doneLabel));
            resetButton = new GuiButton(RESET, searchX, buttonY, buttonWidth, 20, resetLabel);
        }
        resetButton.enabled = editable();
        buttonList.add(resetButton);
    }

    // Gemma's own config widgets are package-private.
    private static <T> Constructor<? extends T> gemmaWidget(String name, Class<T> base, Class<?>... parameters)
            throws ReflectiveOperationException {
        Constructor<? extends T> constructor = Class.forName(GEMMA_CONFIG_UI + name, false, SlotFormatScreen.class.getClassLoader())
                .asSubclass(base).getDeclaredConstructor(parameters);
        constructor.setAccessible(true);
        return constructor;
    }

    @Override public void updateScreen() { search.updateCursorCounter(); }
    @Override public boolean doesGuiPauseGame() { return false; }

    @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        HudTheme theme = HudThemeManager.INSTANCE.active(draft);
        drawCenteredString(fontRenderer, I18n.format(TITLE), width / 2, 9, color(theme, Role.TITLE));
        drawCenteredString(fontRenderer, I18n.format("gemma_addon.config.slot_formats.hint"), width / 2, 20, color(theme, Role.FOREGROUND));
        search.drawTextBox();
        if (search.getText().isEmpty() && !search.isFocused()) {
            fontRenderer.drawString(I18n.format("gemma_addon.config.slot_formats.search"), search.x + 4,
                    TextLayout.centeredY(search.y, search.height), color(theme, Role.ON_SURFACE_VARIANT));
        }
        if (shown.isEmpty()) drawCenteredString(fontRenderer, I18n.format("gemma_addon.config.slot_formats.empty"), width / 2,
                LIST_TOP + 12, color(theme, Role.FOREGROUND));
        for (int i = 0; i < visibleRows && i + offset < shown.size(); i++) {
            int y = LIST_TOP + ROW_HEIGHT * i;
            drawRow(shown.get(i + offset), theme, y, hitList(mouseX, mouseY) && mouseY >= y && mouseY < y + ROW_HEIGHT);
        }
        if (shown.size() > visibleRows) {
            int height = visibleRows * ROW_HEIGHT;
            int thumb = Math.max(9, height * visibleRows / shown.size());
            int y = LIST_TOP + offset * (height - thumb) / (shown.size() - visibleRows);
            drawRect(right - 3, LIST_TOP, right, LIST_TOP + height, theme.color(Role.SURFACE_CONTAINER_LOW));
            drawRect(right - 3, y, right, y + thumb, theme.color(Role.OUTLINE));
        }
        resetButton.enabled = editable();
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void drawRow(Row row, HudTheme theme, int y, boolean hover) {
        drawRect(left, y, right - 5, y + ROW_HEIGHT - 2,
                theme.color(hover ? Role.SURFACE_CONTAINER_HIGH : Role.SURFACE_CONTAINER_LOW));
        int titleWidth = Math.max(30, (right - left) * 2 / 5);
        int previewX = left + titleWidth + 12;
        int textColor = color(theme, editable() ? Role.FOREGROUND : Role.DISABLED);
        fontRenderer.drawString(ellipsize(row.title, titleWidth), left + 6, y + 5, textColor);
        row.prepare(draft, registry, theme);
        String modeText = row.percent ? "config.value.PERCENT" : "config.value.AMOUNT";
        fontRenderer.drawString(ellipsize(I18n.format(modeText), titleWidth), left + 6, y + 17, color(theme, Role.ON_SURFACE_VARIANT));
        int available = right - previewX - 12;
        int naturalWidth = Math.max(available, row.preview.getWidth());
        int naturalHeight = row.preview.getHeight();
        if (naturalWidth <= 0 || naturalHeight <= 0 || available <= 0) return;
        double scale = Math.min(1, Math.min((double)available / naturalWidth, 24.0 / naturalHeight));
        HudRenderContext context = new HudRenderContext(theme, 1.0);
        context.push(previewX, y + (ROW_HEIGHT - 2 - (int)Math.ceil(naturalHeight * scale)) / 2);
        try {
            context.scale(scale, scale);
            row.preview.render(context, 0, 0, naturalWidth, naturalHeight);
        } finally {
            context.pop();
        }
    }

    private String ellipsize(String value, int width) {
        return fontRenderer.getStringWidth(value) <= width ? value
                : fontRenderer.trimStringToWidth(value, Math.max(0, width - fontRenderer.getStringWidth("…"))) + "…";
    }

    private static int color(HudTheme theme, Role role) { return theme.color(role) & 0xFFFFFF; }

    private void filter() {
        String query = search.getText().trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for (Row row : rows) if (row.searchText.contains(query)) shown.add(row);
        scroll(0);
    }

    private void scroll(int delta) { offset = Math.max(0, Math.min(offset + delta, shown.size() - visibleRows)); }
    private boolean hitList(int x, int y) {
        return x >= left && x < right - 5 && y >= LIST_TOP && y < LIST_TOP + visibleRows * ROW_HEIGHT;
    }

    private boolean editable() {
        return !draft.isOverridden(option) && Boolean.TRUE.equals(draft.get(ConfigHandler.INSTANCE.builtin.SLOTS));
    }

    @Override protected void mouseClicked(int mouseX, int mouseY, int button) throws IOException {
        search.mouseClicked(mouseX, mouseY, button);
        if (button == 0 && hitList(mouseX, mouseY)) {
            int index = offset + (mouseY - LIST_TOP) / ROW_HEIGHT;
            if (index < shown.size()) toggle(shown.get(index));
            return;
        }
        super.mouseClicked(mouseX, mouseY, button);
    }

    private void toggle(Row row) {
        if (!editable()) return;
        row.prepare(draft, registry, HudThemeManager.INSTANCE.active(draft));
        String next = row.percent ? SlotFormats.AMOUNT : SlotFormats.PERCENT;
        SlotFormats.saveMode(draft, option, row.category, next);
    }

    @Override public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) scroll(wheel > 0 ? -3 : 3);
    }

    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) close(false);
        else if (key == Keyboard.KEY_PRIOR) scroll(-visibleRows);
        else if (key == Keyboard.KEY_NEXT) scroll(visibleRows);
        else if (search.textboxKeyTyped(character, key)) {
            offset = 0;
            filter();
        }
    }

    @Override protected void actionPerformed(GuiButton button) {
        if (button.id == RESET && editable()) {
            draft.restore(option, option.defaultValue);
            if (!draft.isOverridden(fallback)) draft.restore(fallback, fallback.defaultValue);
        } else if (button.id == DONE || button.id == CANCEL) {
            close(button.id == DONE);
        }
    }

    private void close(boolean accepted) {
        if (!accepted) {
            restoreOverrides.run();
            restoreFallback.run();
        }
        returning = true;
        Object interaction = ReadAccess.get(parent, "interaction");
        Object mode = ReadAccess.get(ReadAccess.type(GEMMA_CONFIG_UI + "ConfigInteraction$Mode"), "EDITING");
        ReadAccess.call(parent, "changed");
        ReadAccess.call(interaction, "enter", mode);
        mc.displayGuiScreen(parent);
    }

    @Override public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        if (!returning) ReadAccess.call(parent, "abandonModal");
    }

    private static final class Row {
        final Category category;
        final String title, searchText;
        final StorageView sample;
        HudTheme theme;
        long revision = -1;
        boolean percent;
        Element preview;

        Row(Category category) {
            this.category = category;
            String label = TITLE + ".category." + category.id;
            this.title = I18n.format(label);
            this.searchText = (title + " " + category.id).toLowerCase(Locale.ROOT);
            this.sample = example(category, label).at(0);
        }

        private static StorageView example(Category category, String label) {
            switch (category) {
                case ENERGY:
                    return StorageView.energy(64000, 100000, "FE");
                case GAS:
                    return StorageView.slot(GasIdentity.typeId("hydrogen"), 2400, 4000).withLabel(label).withUnit("mB");
                case FLUID:
                    return StorageView.fluid(new FluidStack(FluidRegistry.WATER, 1), 3000, 4000);
                case MANA:
                    return StorageView.slot(new ResourceLocation("botania", "mana"), 6400, 10000)
                            .withLabel(label).withUnit("Mana").withColor(0xFF00C6FF);
                case ESSENTIA:
                    return StorageView.slot(new ResourceLocation("thaumcraft", "essentia/praecantatio"), 32, 64).withLabel(label);
                case STARLIGHT:
                    return StorageView.slot(new ResourceLocation("astralsorcery", "starlight"), 6000, 8000).withLabel(label);
                case FLUX:
                    return StorageView.slot(Hud.id("tw_flux"), 32, 64).withLabel(label);
                case HEAT:
                    return StorageView.slot(Hud.id("nc_heat"), 6400, 10000).withLabel(label);
                case PROGRESS:
                    return StorageView.slot(StorageSlotType.PROGRESS, 45, 100).withLabel(label).withColor(0xFF49BC74);
                default:
                    return StorageView.slot(64, 100);
            }
        }

        void prepare(ConfigOverlay values, StorageSlotRegistry registry, HudTheme activeTheme) {
            if (preview != null && activeTheme == theme && values.revision() == revision) return;
            theme = activeTheme;
            revision = values.revision();
            ResolvedSlotStyle style = StorageSlotStyles.resolve(sample, registry, values, theme);
            percent = style.percent;
            preview = style.element(sample, "gemma_addon:slot_format_preview/" + category.id, false);
        }
    }
}
