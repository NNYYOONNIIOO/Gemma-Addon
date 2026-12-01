package io.github.gemmaaddon;

import darktire.gemma.api.DisplayData;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaDrawContext;
import darktire.gemma.api.IGemmaTooltipRenderer;
import darktire.gemma.api.TargetContext;
import darktire.gemma.api.impl.ConfigHandler;
import darktire.gemma.api.storage.StorageView;
import darktire.gemma.api.tooltip.IGemmaGraphics;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import darktire.gemma.api.tooltip.IGemmaTooltip;
import darktire.gemma.api.tooltip.TooltipContent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.ITextComponent;
import net.minecraftforge.fluids.FluidStack;

import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;

/** One shared capacity bar with a separate colour/texture and volume for each liquid. */
final class TinkersTankHud implements IGemmaTooltipRenderer<TinkersTankHud.Tank> {
    private static final ResourceLocation RENDERER = Hud.id("tconstruct/shared_tank");
    private static final int BAR_HEIGHT = 10, SWATCH = 8, LABEL_X = SWATCH + 4;

    static void register(IGemmaClientRegistrar registrar) {
        registrar.registerTooltipRenderer(RENDERER, Tank.class, new TinkersTankHud());
    }

    static void draw(NBTTagCompound data, IGemmaTooltip tip, boolean split) {
        int capacity = data.getInteger("capacity");
        if (capacity <= 0) return;
        boolean percent = SlotFormats.PERCENT.equals(SlotFormats.mode(ConfigHandler.INSTANCE, SlotFormats.Category.FLUID));
        Tank tank = new Tank(capacity, data.getInteger("total"), percent);
        NBTTagList list = data.getTagList("fluids", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            FluidStack stack = FluidStack.loadFluidStackFromNBT(list.getCompoundTagAt(i));
            if (stack == null || stack.amount <= 0) continue;
            tank.fluids.add(stack);
            tank.labels.add(percent
                    ? Hud.tr("smeltery.fluid_amount_percent", stack.getLocalizedName(), Hud.amount(stack.amount * 100D / capacity))
                    : Hud.tr("smeltery.fluid_amount", stack.getLocalizedName(), Hud.number(stack.amount)));
        }
        if (split && !tank.fluids.isEmpty()) {
            tip.addLine(TooltipContent.text(tank.caption, Role.FOREGROUND));
            for (int i = 0; i < tank.fluids.size(); i++) {
                FluidStack fluid = tank.fluids.get(i);
                tip.addLine(TooltipContent.storage(StorageView.fluid(fluid, fluid.amount, capacity).at(i)
                        .withText(tank.labels.get(i).getUnformattedText())));
            }
        } else {
            tip.addLine(TooltipContent.renderer(RENDERER, tank, RENDERER.toString()));
        }
        if (data.getInteger("extra") > 0) Hud.row(tip, "smeltery.more_fluids", data.getInteger("extra"));
    }

    @Override public Dimension getSize(Tank tank, TargetContext context, DisplayData display) {
        FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        int width = Math.max(96, font.getStringWidth(tank.caption.getFormattedText()));
        for (ITextComponent label : tank.labels) width = Math.max(width, LABEL_X + font.getStringWidth(label.getFormattedText()));
        int barBottom = font.FONT_HEIGHT + 2 + BAR_HEIGHT;
        return new Dimension(width, tank.labels.isEmpty() ? barBottom : barBottom + 2 + tank.labels.size() * (font.FONT_HEIGHT + 1));
    }

    @Override public void draw(Tank tank, IGemmaDrawContext context) {
        IGemmaGraphics g = context.getGraphics();
        int fontHeight = Minecraft.getMinecraft().fontRenderer.FONT_HEIGHT;
        int width = getSize(tank, context.getAccessor(), context.getDisplayData()).width, inner = width - 2;
        int top = fontHeight + 2, rowY = top + BAR_HEIGHT + 2;
        g.text(tank.caption, 0, 0, Role.FOREGROUND);
        fill(g, 0, top, width, BAR_HEIGHT, Role.OUTLINE);
        fill(g, 1, top + 1, inner, BAR_HEIGHT - 2, Role.SURFACE_CONTAINER_HIGHEST);
        long cumulative = 0;
        int used = 0;
        for (int i = 0; i < tank.fluids.size(); i++) {
            FluidStack fluid = tank.fluids.get(i);
            cumulative += fluid.amount;
            int next = pixels(cumulative, tank.capacity, inner);
            if (next > used) g.fluid(fluid, 1 + used, top + 1, next - used, BAR_HEIGHT - 2);
            used = next;
            g.fluid(fluid, 0, rowY, SWATCH, SWATCH);
            g.text(tank.labels.get(i), LABEL_X, rowY, Role.FOREGROUND);
            rowY += fontHeight + 1;
        }
        int filled = pixels(tank.total, tank.capacity, inner);
        if (filled > used) fill(g, 1 + used, top + 1, filled - used, BAR_HEIGHT - 2, Role.OUTLINE_VARIANT);
    }

    @Override public String getNarration(Tank tank) {
        StringBuilder text = new StringBuilder(tank.caption.getUnformattedText());
        for (ITextComponent label : tank.labels) text.append("; ").append(label.getUnformattedText());
        return text.toString();
    }

    private static int pixels(long amount, int capacity, int width) {
        return (int)Math.round(width * (Math.min((long)capacity, amount) / (double)capacity));
    }

    private static void fill(IGemmaGraphics graphics, int x, int y, int width, int height, Role role) {
        int color = graphics.color(role);
        graphics.rectangle(x, y, width, height, color, color);
    }

    static final class Tank {
        final int capacity, total;
        final ITextComponent caption;
        final List<FluidStack> fluids = new ArrayList<>();
        final List<ITextComponent> labels = new ArrayList<>();

        Tank(int capacity, int total, boolean percent) {
            this.capacity = capacity;
            this.total = Math.max(0, total);
            caption = percent ? Hud.tr("smeltery.fluid_total_percent", Hud.amount(this.total * 100D / capacity))
                    : Hud.tr("smeltery.fluid_total", Hud.number(this.total), Hud.number(capacity));
        }
    }
}
