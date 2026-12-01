package io.github.gemmaaddon;

import darktire.gemma.api.IGemmaDisplayProvider;
import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaConfigHandler;
import darktire.gemma.api.IGemmaPlugin;
import darktire.gemma.api.TargetContext;
import darktire.gemma.api.callback.CallbackType;
import darktire.gemma.api.storage.StorageChannel;
import darktire.gemma.api.storage.StorageMode;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import darktire.gemma.api.tooltip.IGemmaTooltip;
import darktire.gemma.api.tooltip.TooltipContent;
import net.minecraft.block.Block;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.fml.common.registry.ForgeRegistries;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static io.github.gemmaaddon.ReadAccess.call;
import static io.github.gemmaaddon.ReadAccess.get;
import static io.github.gemmaaddon.ReadAccess.is;
import static io.github.gemmaaddon.ReadAccess.type;
import static io.github.gemmaaddon.ReadAccess.types;

@GemmaPlugin(CreateRetroPlugin.GROUP)
public final class CreateRetroPlugin implements IGemmaPlugin {
    static final String GROUP = "cogworkbridge";
    static final String ROOT = "com.cogwork.cogworkbridge.";
    private static final String CONTENT = ROOT + "content.";
    private static final String KINETIC = ROOT + "kinetic.KineticTileEntity";
    private static final String ENGINE = CONTENT + "kinetics.steam.SteamEngineTileEntity";
    private static final String TANK = CONTENT + "fluids.FluidTankTileEntity";
    private static final String BURNER = CONTENT + "processing.burner.BlazeBurnerTileEntity";
    private static final String BACKTANK = CONTENT + "equipment.BacktankTileEntity";
    private static final String DEPLOYER = CONTENT + "kinetics.deployer.DeployerTileEntity";
    private static final String CHUTE = CONTENT + "logistics.chute.ChuteTileEntity";
    private static final String FUNNEL = CONTENT + "logistics.funnel.FunnelTileEntity";
    private static final String DETECTOR = CONTENT + "redstone.DetectorTileEntity";
    private static final String LEVER = CONTENT + "redstone.AnalogLeverTileEntity";
    private static final String WHISTLE = CONTENT + "fluids.whistle.SteamWhistleTileEntity";
    private static final String WHISTLE_EXTENSION = CONTENT + "fluids.whistle.WhistleExtensionTileEntity";
    private static final String PORT = CONTENT + "logistics.port.PackagePortTileEntity";
    private static final String PANEL = CONTENT + "logistics.factory.FactoryPanelTileEntity";
    private static final String RAIL_OBSERVER = CONTENT + "trains.track.RailwayTargetTile$Observer";
    private static final String PISTON = CONTENT + "contraptions.piston.MechanicalPistonBlock";
    private static final String POLE = CONTENT + "contraptions.piston.PistonPoleBlock";
    private static final String PLACARD = CONTENT + "redstone.PlacardTileEntity";
    private static final String TABLE = CONTENT + "logistics.table.TableClothTileEntity";
    private static final String PARCEL = CONTENT + "logistics.packagebox.PackageEntity";
    private static final String BLUEPRINT = CONTENT + "equipment.BlueprintEntity";
    private static final ResourceLocation TILE_DATA = Hud.id(GROUP + "/tile");
    private static final ResourceLocation POLE_DATA = Hud.id(GROUP + "/pole");
    private static final ResourceLocation SHOWCASE_DATA = Hud.id(GROUP + "/showcase");
    private static final ResourceLocation ENTITY_DATA = Hud.id(GROUP + "/entity");
    private static final ResourceLocation GOGGLES = new ResourceLocation(GROUP, "goggles");
    private final Class<?>[] goggles = types(KINETIC, ENGINE, TANK, DEPLOYER, CHUTE, FUNNEL, DETECTOR,
            LEVER, WHISTLE, WHISTLE_EXTENSION, PORT);
    private final Class<?>[] filters = types(DEPLOYER, CHUTE, FUNNEL, DETECTOR, PANEL, RAIL_OBSERVER,
            CONTENT + "logistics.hatch.ItemHatchTileEntity", CONTENT + "kinetics.saw.MechanicalSawTileEntity",
            CONTENT + "fluids.SmartFluidPipeTileEntity", CONTENT + "contraptions.controls.ContraptionControlsTileEntity");
    private final CreateRetroContraptions contraptions = new CreateRetroContraptions();
    private IGemmaConfigHandler config;

    @Override public void register(IGemmaCommonRegistrar registrar) {
        config = registrar;
        Hud.options(registrar, GROUP, "goggles", "burner", "backtank", "filter", "placard", "table_cloth", "package_contents", "blueprint");
        Hud.childOption(registrar, GROUP, "goggles_required", "goggles", false, "config.provider.gemma_addon.cogworkbridge.goggles_required");
        Hud.childOption(registrar, GROUP, "goggles_details", "goggles", false, "config.provider.gemma_addon.cogworkbridge.goggles_details");
        Hud.childOption(registrar, GROUP, "filter_details", "filter", true, "config.provider.gemma_addon.cogworkbridge.filter_details");
        Hud.collectTiles(registrar, TILE_DATA, CreateRetroPlugin::readGoggles, goggles);
        Hud.collectTiles(registrar, Hud.id(GROUP + "/filter"), CreateRetroPlugin::readFilter, filters);
        Hud.collectTiles(registrar, Hud.id(GROUP + "/burner"), (ctx, tile, data) -> readBurner(tile, data), types(BURNER));
        Hud.collectTiles(registrar, Hud.id(GROUP + "/backtank"), (ctx, tile, data) -> {
            Hud.put(data, "air", call(tile, "getAir"));
            Hud.put(data, "capacity", call(tile, "maxAir"));
        }, types(BACKTANK));
        Hud.collectTargets(registrar, POLE_DATA, (ctx, block, data) -> readPole(ctx, data), types(POLE));
        Hud.collectTiles(registrar, SHOWCASE_DATA, (ctx, tile, data) -> {
            if (is(tile, PLACARD)) writeStack(data, "placard", call(tile, "getItem"));
            if (is(tile, TABLE)) {
                Object displayed = call(tile, "items");
                if (displayed instanceof List<?>) {
                    NBTTagList contents = new NBTTagList();
                    for (Object item : (List<?>) displayed) if (item instanceof ItemStack) Hud.stack(contents, (ItemStack) item);
                    data.setTag("displayed", contents);
                }
                if (ReadAccess.yes(call(tile, "isShop"))) {
                    writeStack(data, "price", call(tile, "price"));
                    Hud.put(data, "priceCount", call(tile, "priceCount"));
                }
            }
        }, types(PLACARD, TABLE));
        Hud.collectTargets(registrar, ENTITY_DATA, (ctx, entity, data) -> readEntity(entity, data), types(PARCEL, BLUEPRINT));
        Class<?> tank = type(TANK);
        if (tank != null) registrar.registerStorageProvider(Hud.id(GROUP + "/boiler_fluids"), tank,
                StorageMode.REPLACE, StorageChannel.FLUID, (ctx, target) ->
                        ReadAccess.yes(call(target, "isBoiler")) ? Collections.emptyList() : null);
        contraptions.register(registrar);
    }

    @Override public void registerClient(IGemmaClientRegistrar registrar) {
        Hud.register(registrar, GROUP, "goggles", 112, (ctx, display, tip) -> {
            if (!showGoggles(ctx)) return;
            NBTTagCompound n = Hud.data(display, TILE_DATA);
            if (n != null) drawGoggles(tip, n);
        }, goggles);
        Class<?> pole = type(POLE);
        if (pole != null) registrar.registerDisplayProvider(IGemmaDisplayProvider.builder(Hud.id(GROUP + "/goggles_pole"))
                .enableKey(Hud.option(GROUP, "goggles")).priority(112).tooltip((ctx, display, tip) -> {
                    if (!showGoggles(ctx)) return;
                    NBTTagCompound n = Hud.data(display, POLE_DATA);
                    if (n != null) Hud.row(tip, "create.pole", n.getInteger("length"));
                }).build(), pole);
        Hud.register(registrar, GROUP, "filter", 119, (ctx, display, tip) -> {
            if (config.isEnabled(Hud.option(GROUP, "filter_details")) && (ctx == null || !ctx.showDetails())) return;
            NBTTagCompound n = Hud.data(display, Hud.id(GROUP + "/filter"));
            if (n == null) return;
            Hud.stacks(tip, n, "items", "create.filter", false);
            FluidStack fluid = FluidStack.loadFluidStackFromNBT(n.getCompoundTag("fluid"));
            if (fluid != null) Hud.row(tip, "create.filter_fluid", fluid.getLocalizedName());
        }, filters);
        Hud.show(registrar, GROUP, "burner", Hud.id(GROUP + "/burner"), 110, CreateRetroPlugin::drawBurner, types(BURNER));
        Hud.show(registrar, GROUP, "backtank", Hud.id(GROUP + "/backtank"), 111, (n, tip) -> {
            long capacity = n.getLong("capacity");
            if (capacity > 0) tip.addLine(Hud.slot("create/air", "create.air", "", 0xFF55C9EB, n.getLong("air"), capacity));
        }, types(BACKTANK));
        Hud.show(registrar, GROUP, "placard", SHOWCASE_DATA, 106,
                (n, tip) -> preview(tip, n, "placard", "create.placard"), types(PLACARD));
        registrar.registerCallback(CallbackType.TOOLTIP_COLLECTED, Hud.id(GROUP + "/placard_icon"), 40, event -> {
            if (!config.isEnabled(Hud.option(GROUP, "placard"))) return;
            NBTTagCompound n = Hud.data(event.getDisplayData(), SHOWCASE_DATA);
            if (n == null || !n.hasKey("placard", 10)) return;
            ItemStack item = new ItemStack(n.getCompoundTag("placard"));
            if (!item.isEmpty()) event.getTooltip().replaceLine("gemma:target_image", TooltipContent.item(item, 1F).message(null));
        });
        Hud.show(registrar, GROUP, "table_cloth", SHOWCASE_DATA, 107, (n, tip) -> {
            MachineHud.contents(n, tip, "displayed");
            ItemStack price = new ItemStack(n.getCompoundTag("price"));
            if (!price.isEmpty()) tip.addLine(Hud.itemRow("create.price", price, price.getTextComponent(), n.getLong("priceCount")));
        }, types(TABLE));
        Hud.show(registrar, GROUP, "package_contents", ENTITY_DATA, 107, (n, tip) -> {
            if (n.hasKey("address", 8)) Hud.row(tip, "create.address", n.getString("address"));
            MachineHud.contents(n, tip, "contents");
        }, types(PARCEL));
        Hud.show(registrar, GROUP, "blueprint", ENTITY_DATA, 107,
                (n, tip) -> Hud.stacks(tip, n, "results", "create.blueprint", true), types(BLUEPRINT));
        contraptions.registerClient(registrar, config);
    }

    private boolean showGoggles(TargetContext context) {
        if (config.isEnabled(Hud.option(GROUP, "goggles_details")) && (context == null || !context.showDetails())) return false;
        if (!config.isEnabled(Hud.option(GROUP, "goggles_required"))) return true;
        Item gogglesItem = ForgeRegistries.ITEMS.getValue(GOGGLES);
        return gogglesItem != null && context != null && context.getPlayer() != null
                && context.getPlayer().getItemStackFromSlot(EntityEquipmentSlot.HEAD).getItem() == gogglesItem;
    }

    private static void readGoggles(TargetContext ctx, TileEntity tile, NBTTagCompound data) {
        Object kinetic = is(tile, ENGINE) ? loadedTile(tile.getWorld(), call(tile, "shaftPos")) : tile;
        if (is(kinetic, KINETIC)) {
            Hud.put(data, "rpm", call(kinetic, "getSpeed"));
            Hud.put(data, "overstressed", call(kinetic, "isOverstressed"));
            Hud.put(data, "stress", call(kinetic, "getNetworkStress"));
            Hud.put(data, "capacity", call(kinetic, "getNetworkCapacity"));
            if (positive(call(kinetic, "getStressImpact"))) Hud.put(data, "impact", call(kinetic, "stressForNetwork"));
            if (ReadAccess.yes(call(kinetic, "isSource"))) {
                Object speed = call(kinetic, "generatedSpeed"), perRpm = call(kinetic, "stressCapacity");
                if (speed instanceof Number && perRpm instanceof Number)
                    Hud.put(data, "source", Math.abs(((Number) speed).doubleValue()) * ((Number) perRpm).doubleValue());
            }
        }
        if (is(tile, TANK) && ReadAccess.yes(call(tile, "isBoiler"))) {
            Object root = call(tile, "getControllerTile");
            Hud.put(data, "boiler", call(root, "getBoilerEfficiency"));
            Hud.put(data, "width", call(root, "getWidth"));
            Hud.put(data, "height", call(root, "getHeight"));
            Hud.put(data, "water", call(root, "getBoilerWaterRate"));
            Hud.put(data, "heat", call(root, "getBoilerHeat"));
            Hud.put(data, "passive", call(root, "hasPassiveBoilerHeat"));
        }
        if (is(tile, FUNNEL)) Hud.put(data, "extracting", call(tile, "isExtracting"));
        if (is(tile, DETECTOR)) {
            Hud.put(data, "observed", call(tile, "getAmount"));
            Hud.put(data, "observedMax", call(tile, "getMaximum"));
        }
        if (is(tile, LEVER)) Hud.put(data, "signal", call(tile, "value"));
        if (is(tile, PORT)) writeAddress(data, call(tile, "address"));
        if (is(tile, DEPLOYER)) {
            enumValue(data, "deployer", call(tile, "getMode"));
            writeStack(data, "held", call(tile, "getHeldItem"));
        }
        if (is(tile, CHUTE)) {
            Hud.put(data, "pull", call(tile, "getPullForce"));
            Hud.put(data, "push", call(tile, "getPushForce"));
            Hud.put(data, "motion", call(tile, "getItemMotion"));
            writeStack(data, "carried", call(tile, "getItem"));
        }
        Object whistle = is(tile, WHISTLE_EXTENSION) ? loadedTile(tile.getWorld(), call(type(CONTENT + "fluids.whistle.WhistleExtensionBlock"),
                "root", tile.getWorld(), tile.getPos())) : tile;
        if (is(whistle, WHISTLE)) Hud.put(data, "pitch", call(whistle, "pitch"));
    }

    private static void drawGoggles(IGemmaTooltip tip, NBTTagCompound n) {
        if (n.hasKey("rpm", 99)) Hud.row(tip, "create.speed", Hud.amount(Math.abs(n.getDouble("rpm"))));
        if (n.hasKey("stress", 99) && n.hasKey("capacity", 99)) {
            double used = n.getDouble("stress"), capacity = n.getDouble("capacity");
            Hud.row(tip, "create.stress", Hud.amount(used), Hud.amount(capacity));
            if (capacity > 0) Hud.row(tip, "create.remaining_stress", Hud.amount(Math.max(0, capacity - used)));
        }
        if (n.hasKey("impact", 99)) tip.addLine(Hud.text("create.impact", Hud.POWER_CONSUMPTION, Hud.amount(n.getDouble("impact"))));
        if (n.hasKey("source", 99)) tip.addLine(Hud.text("create.source", Hud.POWER_GENERATION, Hud.amount(n.getDouble("source"))));
        if (n.getBoolean("overstressed")) tip.addLine(Hud.text("create.overstressed", Role.DANGER));
        if (n.hasKey("boiler", 99)) {
            Hud.row(tip, "create.boiler", Hud.amount(n.getDouble("boiler") * 100));
            Hud.row(tip, "create.boiler_size", n.getInteger("width"), n.getInteger("height"));
            Hud.row(tip, "create.boiler_water", Hud.amount(n.getDouble("water")));
            Hud.row(tip, "create.boiler_heat", n.getBoolean("passive") ? Hud.tr("create.boiler_passive") : n.getInteger("heat"));
        }
        if (n.hasKey("deployer", 8)) Hud.row(tip, "create.deployer", Hud.tr("create.deployer." + n.getString("deployer")));
        preview(tip, n, "held", "create.held");
        if (n.hasKey("extracting", 99)) tip.addLine(Hud.text(n.getBoolean("extracting") ? "create.extracting" : "create.inserting", Role.TITLE));
        if (n.hasKey("observed", 99) && n.hasKey("observedMax", 99)) Hud.row(tip, "create.observed", n.getInteger("observed"), n.getInteger("observedMax"));
        if (n.hasKey("signal", 99)) Hud.row(tip, "create.signal", n.getInteger("signal"));
        if (n.hasKey("address", 8)) Hud.row(tip, "create.address", n.getString("address"));
        if (n.hasKey("motion", 99)) {
            double pull = n.getDouble("pull"), push = n.getDouble("push"), motion = n.getDouble("motion");
            if (pull != 0) Hud.row(tip, pull > 0 ? "create.chute.pull_up" : "create.chute.push_down");
            if (push != 0) Hud.row(tip, push > 0 ? "create.chute.push_up" : "create.chute.pull_down");
            Hud.row(tip, motion < 0 ? "create.chute.down" : motion > 0 ? "create.chute.up" : "create.chute.idle");
            Hud.addStack(tip, "create.carried", new ItemStack(n.getCompoundTag("carried")));
        }
        if (n.hasKey("pitch", 99)) {
            String[] notes = Hud.lang("gui.cogworkbridge.goggles.whistle_notes").getUnformattedText().split(";");
            if (notes.length > 1) Hud.row(tip, "create.pitch", notes[Math.floorMod(n.getInteger("pitch"), notes.length)]);
        }
    }

    private static void readFilter(TargetContext context, TileEntity tile, NBTTagCompound data) {
        NBTTagList items = new NBTTagList();
        if (is(tile, PANEL)) {
            for (int i = 0; i < 4; i++) {
                Object filter = call(tile, "filter", i);
                if (filter instanceof ItemStack) Hud.stack(items, (ItemStack) filter);
            }
        } else {
            Object filter = call(tile, is(tile, RAIL_OBSERVER) ? "filter" : "getFilter");
            if (filter instanceof ItemStack) Hud.stack(items, (ItemStack) filter);
            if (filter instanceof FluidStack) data.setTag("fluid", ((FluidStack) filter).writeToNBT(new NBTTagCompound()));
        }
        if (!items.isEmpty()) data.setTag("items", items);
    }

    private static void readBurner(TileEntity tile, NBTTagCompound data) {
        enumValue(data, "heat", call(tile, "getHeatLevel"));
        Hud.put(data, "creative", get(tile, "creativeFuel"));
        Hud.put(data, "remaining", get(tile, "remainingFuel"));
    }

    private static void drawBurner(NBTTagCompound n, IGemmaTooltip tip) {
        if (n.hasKey("heat", 8)) {
            String heat = n.getString("heat");
            Role role = heat.equals("seething") ? Role.DANGER : heat.equals("kindled") ? Role.WARNING : Role.TITLE;
            tip.addLine(Hud.text("create.burner_heat", role, Hud.tr("create.burner." + heat)));
        }
        if (n.getBoolean("creative")) Hud.row(tip, "create.burner_infinite");
        else if (n.getInteger("remaining") > 0) Hud.row(tip, "create.burner_fuel", Hud.amount(n.getInteger("remaining") / 20.0));
    }

    private static void readEntity(Object entity, NBTTagCompound data) {
        if (entity instanceof EntityItem && is(entity, PARCEL)) {
            ItemStack box = ((EntityItem) entity).getItem();
            // PackageItem declares a client tooltip method. Read its saved data without reflecting on that class.
            NBTTagCompound root = box.getTagCompound();
            if (root == null) return;
            NBTTagCompound parcel = root.getCompoundTag("CogworkBridgePackage");
            writeAddress(data, parcel.getString("Address"));
            NBTTagList contents = parcel.getCompoundTag("Contents").getTagList("Items", 10);
            NBTTagList items = new NBTTagList();
            for (int i = 0; i < Math.min(9, contents.tagCount()); i++) {
                Hud.stack(items, new ItemStack(contents.getCompoundTagAt(i)));
            }
            if (!items.isEmpty()) data.setTag("contents", items);
        }
        if (entity instanceof Entity && is(entity, BLUEPRINT)) {
            Object size = call(entity, "size");
            if (!(size instanceof Number)) return;
            int width = Math.max(1, Math.min(3, ((Number) size).intValue()));
            NBTTagList results = new NBTTagList();
            for (int i = 0; i < width * width; i++) {
                // Slot 9 is the display icon and may be overridden independently of the recipe.
                Object value = call(entity, "grid", i);
                if (!(value instanceof InventoryCrafting)) continue;
                InventoryCrafting grid = (InventoryCrafting) value;
                IRecipe recipe = CraftingManager.findMatchingRecipe(grid, ((Entity) entity).world);
                if (recipe != null) Hud.stack(results, recipe.getCraftingResult(grid));
            }
            if (!results.isEmpty()) data.setTag("results", results);
        }
    }

    static NBTTagList readItems(IItemHandler inventory) {
        NBTTagList items = new NBTTagList();
        int slots = inventory.getSlots();
        for (int i = 0; i < slots && items.tagCount() < 18; i++) Hud.stack(items, inventory.getStackInSlot(i));
        return items;
    }

    private static void readPole(TargetContext ctx, NBTTagCompound data) {
        IBlockState state = ctx.getBlockState();
        EnumFacing.Axis axis = facingAxis(state);
        if (axis == null || ReadAccess.yes(call(state.getBlock(), "isHead"))) return;
        World world = ctx.getWorld();
        EnumFacing outward = EnumFacing.getFacingFromAxis(EnumFacing.AxisDirection.POSITIVE, axis);
        int poles = 1;
        boolean connects = false;
        for (EnumFacing direction : new EnumFacing[]{outward, outward.getOpposite()}) {
            for (int distance = 1; distance <= 64; distance++) {
                BlockPos pos = ctx.getPosition().offset(direction, distance);
                if (!world.isBlockLoaded(pos)) break;
                IBlockState neighbor = world.getBlockState(pos);
                Block block = neighbor.getBlock();
                if (is(block, POLE) && facingAxis(neighbor) == axis && !ReadAccess.yes(call(block, "isHead"))) {
                    poles++;
                    continue;
                }
                if (is(block, PISTON) && facingAxis(neighbor) == axis) connects = true;
                break;
            }
        }
        if (connects) data.setInteger("length", poles);
    }

    private static EnumFacing.Axis facingAxis(IBlockState state) {
        if (state != null) for (Map.Entry<IProperty<?>, Comparable<?>> property : state.getProperties().entrySet()) {
            if (property.getKey().getName().equals("facing") && property.getValue() instanceof EnumFacing)
                return ((EnumFacing) property.getValue()).getAxis();
        }
        return null;
    }

    private static TileEntity loadedTile(World world, Object pos) {
        return world != null && pos instanceof BlockPos && world.isBlockLoaded((BlockPos) pos)
                ? world.getTileEntity((BlockPos) pos) : null;
    }

    private static boolean positive(Object value) {
        return value instanceof Number && ((Number) value).doubleValue() > 0;
    }

    private static void enumValue(NBTTagCompound data, String key, Object value) {
        if (value instanceof Enum<?>) data.setString(key, ((Enum<?>) value).name().toLowerCase(Locale.ROOT));
    }

    private static void writeStack(NBTTagCompound data, String key, Object value) {
        if (value instanceof ItemStack && !((ItemStack) value).isEmpty()) data.setTag(key, ((ItemStack) value).serializeNBT());
    }

    private static void preview(IGemmaTooltip tip, NBTTagCompound data, String key, String label) {
        ItemStack item = new ItemStack(data.getCompoundTag(key));
        if (!item.isEmpty()) tip.addLine(Hud.itemRow(label, item, item.getTextComponent(), null));
    }

    private static void writeAddress(NBTTagCompound data, Object value) {
        if (!(value instanceof String)) return;
        String address = (String) value;
        if (!address.isEmpty()) data.setString("address", address.substring(0, Math.min(address.length(), 128)));
    }
}
