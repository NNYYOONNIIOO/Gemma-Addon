package io.github.gemmaaddon;

import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaConfigHandler;
import darktire.gemma.api.callback.CallbackType;
import darktire.gemma.api.event.GemmaTargetEvent;
import darktire.gemma.api.event.GemmaTooltipEvent;
import darktire.gemma.api.storage.StorageView;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import darktire.gemma.api.tooltip.TooltipContent;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidTankProperties;
import net.minecraftforge.items.IItemHandler;

import java.lang.reflect.Constructor;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

import static io.github.gemmaaddon.CreateRetroPlugin.GROUP;
import static io.github.gemmaaddon.CreateRetroPlugin.ROOT;
import static io.github.gemmaaddon.ReadAccess.call;
import static io.github.gemmaaddon.ReadAccess.type;

final class CreateRetroContraptions {
    private static final String ENTITY = ROOT + "content.contraptions.bearing.BearingContraptionEntity";
    private static final String STORAGE = ROOT + "content.logistics.transport.ContraptionItemStorage";
    private static final String TANK = ROOT + "content.fluids.FluidTankTileEntity";
    private static final String PICKER = ROOT + "client.ContraptionInteractionClientEvents";
    private static final ResourceLocation DATA = Hud.id(GROUP + "/contraption");
    private static final int MAX_TANKS = 18;
    private final Class<?> entityType = type(ENTITY);
    private final Class<?> tankType = type(TANK);
    private Constructor<?> inventoryConstructor;
    private Entity selected;
    private IBlockState selectedState;

    void register(IGemmaCommonRegistrar registrar) {
        if (entityType == null) return;
        Hud.options(registrar, GROUP, "contraption_block", "contraption_inventory", "contraption_fluids");
        Class<?> storage = type(STORAGE);
        if (storage != null) {
            try {
                inventoryConstructor = storage.getConstructor(entityType);
            } catch (ReflectiveOperationException | LinkageError ignored) {
                // Earlier builds may expose a different storage wrapper.
            }
        }
        Hud.collectTargets(registrar, DATA, (ctx, entity, data) -> read(entity, data), entityType);
    }

    void registerClient(IGemmaClientRegistrar registrar, IGemmaConfigHandler config) {
        if (entityType == null) return;
        Hud.show(registrar, GROUP, "contraption_inventory", DATA, 122,
                (n, tip) -> MachineHud.contents(n, tip, "items"), entityType);
        Hud.show(registrar, GROUP, "contraption_fluids", DATA, 123, (n, tip) -> {
            NBTTagList tanks = n.getTagList("tanks", 10);
            for (int i = 0; i < tanks.tagCount(); i++) {
                NBTTagCompound tag = tanks.getCompoundTagAt(i);
                FluidStack fluid = FluidStack.loadFluidStackFromNBT(tag.getCompoundTag("fluid"));
                long capacity = tag.getLong("capacity");
                if (capacity > 0) tip.addLine(TooltipContent.storage(StorageView.fluid(fluid, fluid == null ? 0 : fluid.amount, capacity)));
            }
        }, entityType);
        registrar.registerCallback(CallbackType.TARGET, Hud.id(GROUP + "/contraption_target"), 50, event -> {
            selected = null;
            selectedState = null;
            if (config.isEnabled(Hud.option(GROUP, "contraption_block"))
                    || config.isEnabled(Hud.option(GROUP, "contraption_inventory"))
                    || config.isEnabled(Hud.option(GROUP, "contraption_fluids"))) pick(event);
        });
        registrar.registerCallback(CallbackType.TOOLTIP_COLLECTED, Hud.id(GROUP + "/contraption_title"), 50, event -> {
            if (config.isEnabled(Hud.option(GROUP, "contraption_block"))) replaceTitle(event);
        });
    }

    private void pick(GemmaTargetEvent event) {
        if (event.getCustomTarget() != null || event.getViewpoint() != event.getPlayer()) return;
        Object result = call(type(PICKER), "currentHit");
        Object entity = call(result, "entity"), blockHit = call(result, "hit");
        if (!entityType.isInstance(entity) || ((Entity) entity).world != event.getWorld()) return;
        Object hit = call(blockHit, "worldHit");
        if (!(hit instanceof Vec3d)) return;
        Vec3d point = (Vec3d) hit;
        RayTraceResult previous = event.getTarget();
        if (previous != null && previous.typeOfHit != RayTraceResult.Type.MISS && previous.entityHit != entity && previous.hitVec != null) {
            Vec3d eyes = event.getViewpoint().getPositionEyes(1F);
            if (eyes.squareDistanceTo(previous.hitVec) + 0.01 < eyes.squareDistanceTo(point)) return;
        }
        Object state = call(call(blockHit, "snapshot"), "state");
        selectedState = state instanceof IBlockState ? (IBlockState) state : null;
        selected = (Entity) entity;
        event.setTarget(new RayTraceResult(selected, point));
    }

    private void replaceTitle(GemmaTooltipEvent event) {
        if (selected == null || selectedState == null || event.isPreview() || event.getContext() == null
                || event.getContext().getEntity() != selected) return;
        Block block = selectedState.getBlock();
        ItemStack item = new ItemStack(block, 1, block.damageDropped(selectedState));
        String name = item.isEmpty() ? block.getLocalizedName() : item.getDisplayName();
        event.getTooltip().replaceLine("gemma:title", TooltipContent.text(new TextComponentString(name.split("\\R", 2)[0]), Role.TITLE));
        if (!item.isEmpty()) event.getTooltip().replaceLine("gemma:target_image", TooltipContent.item(item, 1F).message(null));
    }

    private void read(Object entity, NBTTagCompound data) {
        if (!entityType.isInstance(entity) || !((Entity) entity).isEntityAlive()) return;
        if (Boolean.FALSE.equals(call(entity, "isRailwayPortalDataReady"))) return;
        if (inventoryConstructor != null) {
            try {
                IItemHandler inventory = (IItemHandler) inventoryConstructor.newInstance(entity);
                NBTTagList items = CreateRetroPlugin.readItems(inventory);
                if (!items.isEmpty()) data.setTag("items", items);
            } catch (ReflectiveOperationException | LinkageError ignored) { }
        }
        Object blocks = call(call(entity, "getContraption"), "blocks");
        Object local = call(entity, "getContraptionLocalWorld");
        if (blocks instanceof Map<?, ?> && local instanceof World) {
            NBTTagList fluids = readFluids(entity, (World) local, (Map<?, ?>) blocks);
            if (!fluids.isEmpty()) data.setTag("tanks", fluids);
        }
    }

    private NBTTagList readFluids(Object entity, World local, Map<?, ?> blocks) {
        NBTTagList result = new NBTTagList();
        Set<IFluidHandler> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Object snapshot : blocks.values()) {
            if (result.tagCount() >= MAX_TANKS) break;
            Object position = call(entity, "localPos", snapshot);
            TileEntity tile = position instanceof BlockPos ? local.getTileEntity((BlockPos) position) : null;
            if (tankType != null && tankType.isInstance(tile)) {
                if (ReadAccess.yes(call(tile, "isBoiler"))) continue;
                Object root = call(tile, "getControllerTile");
                if (!(root instanceof TileEntity)) continue;
                tile = (TileEntity) root;
            }
            if (tile == null || tile.isInvalid()) continue;
            IFluidHandler handler = tile.getCapability(CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY, null);
            if (handler == null || !seen.add(handler)) continue;
            for (IFluidTankProperties properties : handler.getTankProperties()) {
                if (result.tagCount() >= MAX_TANKS) break;
                if (properties.getCapacity() <= 0) continue;
                NBTTagCompound n = new NBTTagCompound();
                n.setInteger("capacity", properties.getCapacity());
                FluidStack fluid = properties.getContents();
                if (fluid != null && fluid.amount > 0) n.setTag("fluid", fluid.writeToNBT(new NBTTagCompound()));
                result.appendTag(n);
            }
        }
        return result;
    }
}
