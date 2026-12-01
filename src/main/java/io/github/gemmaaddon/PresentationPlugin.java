package io.github.gemmaaddon;

import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaPlugin;
import darktire.gemma.api.callback.CallbackType;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import darktire.gemma.api.tooltip.TooltipContent;
import darktire.gemma.api.tooltip.TooltipItem;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityMinecartTNT;
import net.minecraft.entity.item.EntityTNTPrimed;
import net.minecraft.item.ItemStack;
import net.minecraft.item.EnumRarity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.text.NumberFormat;

@GemmaPlugin("minecraft")
public final class PresentationPlugin implements IGemmaPlugin {
    private static final String GROUP = "vanilla";
    private static final ResourceLocation PRECISION = new ResourceLocation(Hud.option(GROUP, "fuse_decimals"));
    private IGemmaCommonRegistrar config;

    @Override public void register(IGemmaCommonRegistrar registrar) {
        config = registrar;
        SlotFormats.register(registrar);
        Hud.options(registrar, GROUP, "explosion_fuse", "colored_title");
        registrar.addConfig(PRECISION, 2, 0, 2);
    }

    @Override @SideOnly(Side.CLIENT) public void registerClient(IGemmaClientRegistrar registrar) {
        AddonClient.init();
        registrar.registerCallback(CallbackType.TOOLTIP_COLLECTED, Hud.id("presentation/colored_title"), -1000, event -> {
            if (!config.isEnabled(Hud.option(GROUP, "colored_title")) || event.getDisplayData().getBlock() == null) return;
            ItemStack stack = event.getDisplayData().getStack();
            TooltipItem title = event.getTooltip().findItem("gemma:title");
            if (stack.isEmpty() || title == null) return;
            String name = stack.getDisplayName().split("\\R", 2)[0];
            String plain = TextFormatting.getTextWithoutFormattingCodes(name);
            if (plain == null || plain.isEmpty()) return;
            if (name.equals(plain)) {
                if (stack.getItem().getForgeRarity(stack) == EnumRarity.COMMON) return;
                TextFormatting color = stack.getItem().getForgeRarity(stack).getColor();
                if (color == null || !color.isColor()) return;
                name = color + name;
            }
            // Gemma's built-in title is a formatted Element, not necessarily a TooltipContent leaf.
            Object existing = title.getDisplay() instanceof TooltipContent
                    ? ((TooltipContent)title.getDisplay()).getText() : ReadAccess.call(title.getDisplay(), "getText");
            String rendered = existing instanceof net.minecraft.util.text.ITextComponent
                    ? ((net.minecraft.util.text.ITextComponent)existing).getFormattedText()
                    : existing instanceof String ? (String)existing : null;
            if (rendered == null || rendered.contains(name)) return;
            int start = rendered.indexOf(plain);
            // Preserve titles supplied by other providers and leave the icon and face suffix in place.
            if (start < 0 || (!TextFormatting.getTextWithoutFormattingCodes(rendered).equals(plain)
                    && !rendered.substring(start + plain.length()).startsWith(" "))) return;
            String restored = rendered.substring(0, start) + name + TextFormatting.RESET + rendered.substring(start + plain.length());
            title.setDisplay(TooltipContent.text(new TextComponentString(restored), Role.TITLE));
        });
        Hud.register(registrar, GROUP, "explosion_fuse", -100, (context, display, tooltip) -> {
            Entity entity = display.getEntity();
            int ticks;
            if (entity instanceof EntityTNTPrimed) ticks = ((EntityTNTPrimed) entity).getFuse();
            else if (entity instanceof EntityMinecartTNT) ticks = ((EntityMinecartTNT) entity).getFuseTicks();
            else return;
            if (ticks < 0) return;
            int digits = Math.max(0, Math.min(2, config.getConfig(PRECISION, 2)));
            NumberFormat number = NumberFormat.getNumberInstance();
            number.setMinimumFractionDigits(digits);
            number.setMaximumFractionDigits(digits);
            tooltip.addLine(Hud.text("fuse.remaining", ticks <= 20 ? Role.DANGER : Role.TITLE, number.format(ticks / 20.0)));
        }, EntityTNTPrimed.class, EntityMinecartTNT.class);
    }
}
