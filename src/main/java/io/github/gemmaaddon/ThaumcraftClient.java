package io.github.gemmaaddon;

import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.TargetContext;
import darktire.gemma.api.callback.CallbackType;
import darktire.gemma.api.storage.StorageView;
import darktire.gemma.api.tooltip.ConditionalDisplay;
import darktire.gemma.api.tooltip.IGemmaContent;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import darktire.gemma.api.tooltip.IGemmaTooltip;
import darktire.gemma.api.tooltip.TextureRegion;
import darktire.gemma.api.tooltip.TooltipContent;
import darktire.gemma.api.tooltip.TooltipItem;
import darktire.gemma.api.tooltip.TooltipLayout;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.resources.IResource;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import thaumcraft.api.aspects.Aspect;
import thaumcraft.api.aspects.AspectHelper;
import thaumcraft.api.aspects.AspectList;
import thaumcraft.api.capabilities.IPlayerKnowledge;
import thaumcraft.api.capabilities.ThaumcraftCapabilities;
import thaumcraft.api.research.ScanningManager;
import thaumcraft.common.lib.research.ScanGeneric;
import thaumcraft.common.tiles.crafting.TileInfusionMatrix;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class ThaumcraftClient {
    private static final ResourceLocation INFUSION = new ResourceLocation("gemma:thaumcraft/infusion");
    private static final ResourceLocation ESSENTIA = new ResourceLocation("gemma:thaumcraft/essentia");
    private static final ResourceLocation ASPECT_ICON = new ResourceLocation("gemma:thaumcraft/aspect_icon");
    private static final String STABILITY = "gemma.thaumcraft.stability";
    private static final String RECOVERY = "gemma.thaumcraft.stability_recovery";
    private static final ScanGeneric GENERIC_SCAN = new ScanGeneric();
    private final Map<ResourceLocation, Aspect> essentiaTypes;
    private final Set<ResourceLocation> loadedTextures = new HashSet<>();

    private ThaumcraftClient(Map<ResourceLocation, Aspect> essentiaTypes) {
        this.essentiaTypes = essentiaTypes;
    }

    static void register(IGemmaClientRegistrar registrar, Map<ResourceLocation, Aspect> essentiaTypes) {
        ThaumcraftClient client = new ThaumcraftClient(essentiaTypes);
        Hud.register(registrar, ThaumcraftPlugin.GROUP, ThaumcraftPlugin.SCANNED_ASPECTS, 110,
                (context, display, tooltip) -> client.appendScannedAspects(context, tooltip), Block.class, Entity.class);
        registrar.registerCallback(CallbackType.TOOLTIP_COLLECTED, Hud.id("thaumcraft/corrections"), 100, event -> {
            List<TooltipItem> rows = event.getTooltip().getItems();
            if (event.getContext().getTileEntity() instanceof TileInfusionMatrix) prioritizeStability(rows);
            for (TooltipItem row : rows) {
                if (row.getProvider() != null && row.getProvider().getUid().getNamespace().equals("gemma")
                        && row.getProvider().getUid().getPath().startsWith("thaumcraft/")) client.recolor(row);
            }
        });
    }

    private void appendScannedAspects(TargetContext context, IGemmaTooltip tooltip) {
        AspectList aspects = scannedAspects(context);
        if (aspects == null) return;

        boolean started = false;
        for (Aspect aspect : aspects.getAspectsSortedByName()) {
            if (aspect == null) continue;
            int amount = aspects.getAmount(aspect);
            if (amount <= 0) continue;
            if (!started) {
                tooltip.addLine(Hud.text("thaumcraft.scanned_aspects", Role.TITLE));
                started = true;
            }
            String key = "tc.aspect." + aspect.getTag();
            ITextComponent name = I18n.hasKey(key) ? Hud.lang(key) : new TextComponentString(aspect.getName());
            TooltipContent text = TooltipContent.text(Hud.lang("gemma.thaumcraft.aspect_amount", name, amount), Role.NORMAL);
            if (aspect.getImage() == null) tooltip.addLine(text);
            else tooltip.addLine(TooltipLayout.row(TooltipContent.image(ensureTexture(aspect), 12, 12), text).gap(3));
        }
    }

    private static AspectList scannedAspects(TargetContext context) {
        EntityPlayer player = context.getPlayer();
        if (player == null) return null;
        IPlayerKnowledge knowledge = ThaumcraftCapabilities.getKnowledge(player);
        if (knowledge == null) return null;

        Object target = context.getEntity();
        if (target == null && context.getBlock() != null) target = context.getPosition();
        if (target == null) return null;

        // Use the Thaumometer's target conversion and generic scan key, including its item metadata rules.
        Object scanned = target instanceof Entity && !(target instanceof EntityItem)
                ? target : ScanningManager.getItemFromParms(player, target);
        String key = GENERIC_SCAN.getResearchKey(player, scanned);
        if (key == null || !knowledge.isResearchKnown(key)) return null;
        return scanned instanceof Entity ? AspectHelper.getEntityAspects((Entity) scanned)
                : AspectHelper.getObjectAspects((ItemStack) scanned);
    }

    static void prioritizeStability(List<TooltipItem> rows) {
        int first = 0;
        int stability = -1;
        for (int i = 0; i < rows.size(); i++) {
            TooltipItem row = rows.get(i);
            if (row.getTags().contains("gemma:title")) first = i + 1;
            if (!Hud.from(row, INFUSION)) continue;
            IGemmaContent leaf = row.getDisplay();
            while (leaf instanceof ConditionalDisplay) leaf = ((ConditionalDisplay) leaf).getDisplay();
            if (!(leaf instanceof TooltipContent) || !(((TooltipContent) leaf).getText() instanceof TextComponentTranslation)) continue;
            String key = ((TextComponentTranslation) ((TooltipContent) leaf).getText()).getKey();
            if (STABILITY.equals(key)) {
                stability = i;
            } else if (RECOVERY.equals(key) && row.getDisplay() instanceof ConditionalDisplay
                    && ((ConditionalDisplay) row.getDisplay()).isDetails()) {
                // Keep recovery visible without the details key as before.
                row.setDisplay(((ConditionalDisplay) row.getDisplay()).getDisplay());
            }
        }
        if (stability >= 0 && stability != first) rows.add(first > stability ? first - 1 : first, rows.remove(stability));
    }

    private void recolor(TooltipItem node) {
        IGemmaContent content = node.getDisplay();
        IGemmaContent replacement = tint(content);
        if (replacement != content) node.setDisplay(replacement);
    }

    private IGemmaContent tint(IGemmaContent content) {
        if (content instanceof ConditionalDisplay) {
            ConditionalDisplay conditional = (ConditionalDisplay) content;
            IGemmaContent leaf = tint(conditional.getDisplay());
            return leaf == conditional.getDisplay() ? content : conditional.withDisplay(leaf);
        }
        if (content instanceof TooltipLayout) {
            for (List<TooltipItem> row : ((TooltipLayout) content).getRows()) {
                for (TooltipItem node : row) recolor(node);
            }
        } else if (content instanceof TooltipContent) {
            TooltipContent node = (TooltipContent) content;
            Object value = node.getParameters();
            if (ASPECT_ICON.equals(node.getRenderer()) && value instanceof String) {
                Aspect aspect = Aspect.getAspect((String) value);
                if (aspect != null && aspect.getImage() != null)
                    return TooltipContent.image(ensureTexture(aspect), 12, 12).message(node.getMessage());
            } else if (value instanceof TooltipContent.Storage) {
                TooltipContent.Storage storage = (TooltipContent.Storage) value;
                if (ESSENTIA.equals(storage.source)) {
                    return TooltipContent.storage(storage.display, storage.source,
                            (group, view) -> tint(storage.content.apply(group, view)));
                }
            } else if (value instanceof StorageView) {
                StorageView storage = (StorageView) value;
                Aspect aspect = essentiaTypes.get(storage.getTypeId());
                if (aspect != null) {
                    ensureTexture(aspect);
                    return TooltipContent.storage(storage.withType(ThaumcraftPlugin.tintedSlot(aspect)));
                }
            }
        }
        return content;
    }

    private TextureRegion ensureTexture(Aspect aspect) {
        TextureRegion region = ThaumcraftPlugin.tintedIcon(aspect);
        if (loadedTextures.add(region.texture)) {
            Minecraft.getMinecraft().getTextureManager().loadTexture(region.texture,
                    new AspectTexture(aspect.getImage(), aspect.getColor()));
        }
        return region;
    }

    /** The texture manager reloads these when the active resource packs change. */
    private static final class AspectTexture extends AbstractTexture {
        private final ResourceLocation source;
        private final int color;

        AspectTexture(ResourceLocation source, int color) {
            this.source = source;
            this.color = color;
        }

        @Override
        public void loadTexture(IResourceManager manager) throws IOException {
            deleteGlTexture();
            try (IResource resource = manager.getResource(source)) {
                BufferedImage original = TextureUtil.readBufferedImage(resource.getInputStream());
                int width = original.getWidth();
                int height = original.getHeight();
                int[] pixels = original.getRGB(0, 0, width, height, null, 0, width);
                for (int i = 0; i < pixels.length; i++) pixels[i] = tintPixel(pixels[i], color);
                BufferedImage tinted = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
                tinted.setRGB(0, 0, width, height, pixels, 0, width);
                TextureUtil.uploadTextureImageAllocate(getGlTextureId(), tinted, false, false);
            }
        }
    }

    static int tintPixel(int pixel, int color) {
        int red = ((pixel >>> 16) & 255) * ((color >>> 16) & 255) / 255;
        int green = ((pixel >>> 8) & 255) * ((color >>> 8) & 255) / 255;
        int blue = (pixel & 255) * (color & 255) / 255;
        return (pixel & 0xFF000000) | (red << 16) | (green << 8) | blue;
    }
}
