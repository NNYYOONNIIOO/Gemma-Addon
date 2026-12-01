package io.github.gemmaaddon;

import com.mojang.authlib.GameProfile;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.TargetContext;
import darktire.gemma.api.callback.CallbackType;
import darktire.gemma.api.storage.StorageChannel;
import darktire.gemma.api.storage.StorageView;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import darktire.gemma.api.tooltip.IGemmaTooltip;
import darktire.gemma.api.tooltip.TooltipContent;
import darktire.gemma.api.tooltip.TooltipItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.relauncher.Side;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static io.github.gemmaaddon.MachineHud.finite;
import static io.github.gemmaaddon.MachineHud.value;
import static io.github.gemmaaddon.ReadAccess.call;
import static io.github.gemmaaddon.ReadAccess.get;
import static io.github.gemmaaddon.ReadAccess.is;
import static io.github.gemmaaddon.ReadAccess.type;

/** Shared snapshots of a Mekanism master or assembled structure, not of the particular proxy side hit. */
final class MekTelemetry {
    private static final String GROUP = "mekanism", LARGE_GROUP = "mekanismmultiblockmachine", EXTRAS = "mekanism_extras";
    private static final String CORE = "mekanism.common.", GEN = "mekanism.generators.common.", LARGE = "mekanism.multiblockmachine.common.tile.";
    private static final String BOUNDING = CORE + "tile.TileEntityBoundingBlock", SEC = CORE + "security.ISecurityTile";
    private static final String SECURITY_UTIL = CORE + "util.SecurityUtils", UTIL = CORE + "util.MekanismUtils";
    private static final String ELECTRIC = CORE + "tile.prefab.TileEntityElectricBlock";
    private static final String FISSION = GEN + "tile.fission.TileEntityFissionReactorCasing";
    private static final String FISSION_DATA = GEN + "content.fission.SynchronizedFissionData";
    private static final String FISSION_FUEL = GEN + "tile.fission.TileEntityFissionFuelAssembly";
    private static final String CONTROL_ROD = GEN + "tile.fission.TileEntityControlRodAssembly";
    private static final String FUSION = GEN + "tile.reactor.TileEntityReactorBlock", REACTOR_GLASS = GEN + "tile.reactor.TileEntityReactorGlass";
    private static final String SPS = CORE + "tile.multiblock.TileEntitySPSCasing", SPS_PORT = CORE + "tile.multiblock.TileEntitySPSPort";
    private static final String SPS_DATA = CORE + "content.sps.SynchronizedSPSData", COIL = CORE + "tile.TileEntitySuperchargedCoil";
    private static final String GLASS = CORE + "tile.TileEntityStructuralGlass";
    private static final String NAQUADAH = "com.jerry.mekextras.common.tile.multiblock.TileEntityExtraReactorCasing";
    static final String TIER_WIND = "mekceumoremachine.common.tile.generator.TileEntityBaseWindGenerator";
    private static final String[] SPECIAL = { BOUNDING, FISSION, FISSION_FUEL, CONTROL_ROD, FUSION, SPS, COIL, GLASS, NAQUADAH, TIER_WIND,
            LARGE + "generator.TileEntityLargeGasGenerator", LARGE + "generator.TileEntityLargeWindGenerator",
            LARGE + "machine.TileEntityLargeChemicalInfuser", LARGE + "machine.TileEntityLargeChemicalWasher",
            LARGE + "machine.TileEntityLargeElectrolyticSeparator", LARGE + "machine.TileEntityLargeSolarNeutronActivator" };
    private static final String[] REACTORS = { FISSION, FISSION_FUEL, CONTROL_ROD, FUSION, SPS, COIL, GLASS, NAQUADAH };
    private static final String[] MACHINES = { CORE + "tile.prefab.TileEntityContainerBlock", BOUNDING };
    private static final ResourceLocation DATA = Hud.id("mekanism/telemetry");
    private static final String GEMMA_OWNER = "gemma:mekanism/owner";
    private static final String FALLBACK_ENERGY = "storage/" + StorageChannel.ENERGY + "#energy";
    private static final String NATIVE_ENERGY = "gemma_addon:mek_native_energy";
    private static final String FLUID_TANK = "gemma_addon:mek_fluid_tank", GAS_TANK = "gemma_addon:mek_gas_tank";
    private static final String FALLBACK_FLUID = "storage/" + StorageChannel.FLUID + "#tanks";
    private static final ResourceLocation GEMMA_GAS = new ResourceLocation("gemma", "mekanism/gas");
    private static final ResourceLocation EMPTY_GAS = new ResourceLocation("mekanism", "empty_gas"),
            UNKNOWN_GAS = new ResourceLocation("mekanism", "unknown_gas");
    private static final ResourceLocation EMPTY_FLUID_ROLE = Hud.id("mekanism/empty_fluid"), EMPTY_GAS_ROLE = Hud.id("mekanism/empty_gas");
    private static final String TANK_LABEL = "gemma_addon.hud.mek.tank.";
    private Class<?>[] targets, reactors;

    void register(IGemmaCommonRegistrar registrar) {
        targets = ReadAccess.types(MACHINES);
        reactors = ReadAccess.types(REACTORS);
        Hud.options(registrar, GROUP, "total_progress", "input_rate", "reactor");
        if (type(LARGE + "generator.TileEntityLargeWindGenerator") != null) Hud.options(registrar, LARGE_GROUP, "telemetry");
        if (type(NAQUADAH) != null) Hud.options(registrar, EXTRAS, "reactor");
        // Interior assemblies and coils are not all ContainerBlocks. Register their tile classes too.
        Set<Class<?>> dataTargets = new LinkedHashSet<>(Arrays.asList(targets));
        Collections.addAll(dataTargets, reactors);
        Hud.collectTiles(registrar, DATA, MekTelemetry::read, dataTargets.toArray(new Class<?>[0]));
    }

    void registerClient(IGemmaClientRegistrar registrar) {
        Hud.show(registrar, GROUP, "total_progress", DATA, 90, (n, tip) -> {
            long max = n.getLong("totalMax");
            if (max <= 0) return;
            long done = Math.max(0L, Math.min(max, n.getLong("total")));
            Hud.row(tip, "machine.progress_percent", (int)(100D * done / max));
        }, targets);
        Hud.show(registrar, GROUP, "input_rate", DATA, 93, (n, tip) -> {
            if (n.hasKey("energyInput", 99)) Hud.row(tip, "mek.current_input", formatEnergy(n.getDouble("energyInput")));
        }, targets);
        if (type(LARGE + "generator.TileEntityLargeWindGenerator") != null) {
            Hud.register(registrar, LARGE_GROUP, "telemetry", 97, (context, display, tip) -> {
                NBTTagCompound n = Hud.data(display, DATA);
                if (n == null || !n.getBoolean("large")) return;
                drawInventory(n, tip);
                if (!display.getServerData().hasKey(GEMMA_OWNER, 10) && n.hasKey("largeOwner")) {
                    Hud.row(tip, "machine.owner", n.getString("largeOwner"));
                }
            }, ReadAccess.types(SPECIAL));
        }
        Hud.show(registrar, GROUP, "reactor", DATA, 83, (n, tip) -> { if (!n.getBoolean("naquadah")) drawReactor(n, tip); }, reactors);
        if (type(NAQUADAH) != null) Hud.show(registrar, EXTRAS, "reactor", DATA, 83, (n, tip) -> {
            if (n.getBoolean("naquadah")) drawReactor(n, tip);
        }, ReadAccess.types(NAQUADAH, REACTOR_GLASS));
        registrar.registerCallback(CallbackType.TOOLTIP_COLLECTED, Hud.id("mekanism/native_energy_unit"), 100, event -> {
            IGemmaTooltip tip = event.getTooltip();
            replaceFallbackEnergy(tip, Hud.data(event.getDisplayData(), DATA));
            removeDuplicateTanks(tip);
        });
    }

    static Class<?>[] specialTargets() { return ReadAccess.types(SPECIAL); }

    static TileEntity mainTile(TileEntity target) {
        if (!is(target, BOUNDING)) return target;
        if (!ReadAccess.yes(get(target, "receivedCoords"))) return null;
        Object p = call(target, "getMainPos");
        if (!(p instanceof BlockPos) || p.equals(target.getPos()) || !target.getWorld().isBlockLoaded((BlockPos)p)) return null;
        TileEntity tile = target.getWorld().getTileEntity((BlockPos)p);
        return is(tile, CORE + "base.IBoundingBlock") ? tile : null;
    }

    private static void read(TargetContext ctx, TileEntity original, NBTTagCompound n) {
        TileEntity tile = mainTile(original);
        if (tile == null) return;
        if (is(tile, NAQUADAH)) {
            Object data = value(tile, "getStructureData", "structure");
            readReactor(ctx, tile, data, "naquadah", n);
        } else if (is(tile, FISSION) || is(tile, FISSION_FUEL) || is(tile, CONTROL_ROD)) {
            Object data = is(tile, FISSION) ? get(tile, "structure") : fissionInterior(tile);
            readReactor(ctx, tile, data, "fission", n);
        } else if (is(tile, FUSION)) {
            Object fusion = value(tile, "getReactor", "fusionReactor");
            TileEntity casing = !formed(fusion) && is(tile, REACTOR_GLASS) ? reactorWindowCasing(tile) : null;
            if (casing != null) readReactor(ctx, casing, get(casing, "structure"), is(casing, NAQUADAH) ? "naquadah" : "fission", n);
            else readReactor(ctx, tile, fusion, "fusion", n);
        } else if (is(tile, SPS) || is(tile, COIL) || is(tile, GLASS)) {
            Object data = is(tile, SPS) ? get(tile, "structure") : spsPart(tile);
            if (!is(tile, GLASS) || is(data, SPS_DATA)) readReactor(ctx, tile, data, "sps", n);
        }
        if (large(tile)) {
            n.setBoolean("large", true);
            UUID id = owner(tile);
            if (id != null) {
                EntityPlayer player = tile.getWorld().getPlayerEntityByUUID(id);
                GameProfile profile = player == null && tile.getWorld().getMinecraftServer() != null
                        ? tile.getWorld().getMinecraftServer().getPlayerProfileCache().getProfileByUUID(id) : null;
                n.setString("largeOwner", player != null ? player.getName() : profile != null && profile.getName() != null ? profile.getName() : id.toString());
            }
            energy(n, tile);
            if (canView(ctx, tile)) snapshotTanks(tile, n, true);
        } else if (!n.hasKey("kind") && is(tile, ELECTRIC)) energy(n, tile);
        progress(tile, n);
        Object input = call(tile, "getInputRate");
        if (finite(input) && ((Number)input).doubleValue() > 0) Hud.put(n, "energyInput", input);
    }

    static boolean large(TileEntity tile) { return tile != null && tile.getClass().getName().startsWith(LARGE); }

    private static boolean canView(TargetContext ctx, TileEntity tile) {
        return !is(tile, SEC) || ctx.getPlayer() != null && ReadAccess.yes(call(type(SECURITY_UTIL), "canAccess", ctx.getPlayer(), tile));
    }

    private static UUID owner(TileEntity tile) {
        Object uuid = call(call(tile, "getSecurity"), "getOwnerUUID");
        return uuid instanceof UUID ? (UUID)uuid : null;
    }

    private static void progress(TileEntity tile, NBTTagCompound n) {
        Object total = value(tile, "getTicksRequired", "ticksRequired");
        if (!(total instanceof Number) || ((Number)total).longValue() <= 0) return;
        Object raw = get(tile, "progress");
        if (raw instanceof int[]) {
            int[] progress = (int[])raw;
            Object recipes = get(tile, "recipeCacheLookupMonitors");
            long done = 0, max = 0;
            for (int i = 0; i < progress.length; i++) {
                long limit = ((Number)total).longValue();
                if (recipes instanceof Object[] && i < ((Object[])recipes).length) {
                    Object recipe = call(call(((Object[])recipes)[i], "getCachedRecipe"), "getRecipe");
                    Object specific = recipe == null ? null : call(tile, "getTicksRequired", recipe);
                    if (specific instanceof Number && ((Number)specific).longValue() > 0) limit = ((Number)specific).longValue();
                }
                done += Math.max(0L, Math.min(limit, progress[i]));
                max += limit;
            }
            MachineHud.putCycle(n, "total", done, max);
        } else MachineHud.putCycle(n, "total", value(tile, "getOperatingTicks", "operatingTicks"), total);
    }

    private static boolean formed(Object data) { return ReadAccess.yes(call(data, "isFormed")); }

    private static Object fissionInterior(TileEntity tile) {
        Object id = value(tile, "getMultiblock", "multiblockUUID");
        if (!(id instanceof String) || ((String)id).isEmpty()) return null;
        Object manager = get(type(GEN + "MekanismGenerators"), "fissionManager");
        Object coordinate = call(type("mekanism.api.Coord4D"), "get", tile);
        Object structure = call(manager, "boundStructure", tile.getWorld(), id);
        if (includesPosition(structure, "internalLocations", coordinate)) return structure;
        Object cache = call(manager, "getInventory", tile.getWorld(), id);
        Object locations = get(cache, "locations");
        if (locations instanceof Iterable) for (Object coord : (Iterable<?>)locations) {
            TileEntity casing = tileAt(tile.getWorld(), coord);
            Object data = is(casing, FISSION) ? get(casing, "structure") : null;
            if (id.equals(get(data, "inventoryID")) && includesPosition(data, "internalLocations", coordinate)) return data;
        }
        return null;
    }

    private static TileEntity reactorWindowCasing(TileEntity tile) {
        World world = tile.getWorld();
        Object position = call(type("mekanism.api.Coord4D"), "get", tile);
        // Neither structure assigns a FusionReactor pointer to shared glass. Naquadah's 9-block
        // walls can contain empty cells; a window must still be present in the native shell list.
        for (EnumFacing side : EnumFacing.VALUES) {
            boolean crossedGap = false;
            for (int distance = 1; distance <= (crossedGap ? 8 : 18); distance++) {
                BlockPos p = tile.getPos().offset(side, distance);
                if (!world.isBlockLoaded(p)) break;
                TileEntity next = world.getTileEntity(p);
                if (is(next, NAQUADAH) || !crossedGap && is(next, FISSION)) {
                    if (includesPosition(get(next, "structure"), "locations", position)) return next;
                    break;
                }
                if (is(next, REACTOR_GLASS)) continue;
                if (distance >= 8 || next != null || !world.isAirBlock(p)) break;
                crossedGap = true;
            }
        }
        return null;
    }

    private static boolean includesPosition(Object data, String field, Object coordinate) {
        if (coordinate == null || !formed(data)) return false;
        Object positions = get(data, field);
        return positions instanceof Collection && ((Collection<?>)positions).contains(coordinate);
    }

    private static Object spsPart(TileEntity tile) {
        if (is(tile, GLASS)) {
            TileEntity casing = tileAt(tile.getWorld(), get(tile, "master"));
            return is(casing, SPS) ? get(casing, "structure") : null;
        }
        Object id = value(tile, "getMultiblock", "multiblockUUID");
        Object manager = get(type(CORE + "Mekanism"), "spsManager");
        if (id instanceof String) {
            Object data = call(manager, "boundStructure", tile.getWorld(), id);
            if (formed(data)) return data;
        }
        World w = tile.getWorld();
        for (EnumFacing side : EnumFacing.VALUES) {
            BlockPos p = tile.getPos().offset(side);
            if (!w.isBlockLoaded(p)) continue;
            TileEntity port = w.getTileEntity(p);
            Object data = is(port, SPS_PORT) ? get(port, "structure") : null;
            Object links = get(data, "portToCoilMap");
            Object coord = call(type("mekanism.api.Coord4D"), "get", port);
            if (formed(data) && links instanceof Map && tile.getPos().equals(call(((Map<?,?>)links).get(coord), "getPos"))) return data;
        }
        return null;
    }

    private static TileEntity tileAt(World world, Object coordinates) {
        Object p = coordinates instanceof BlockPos ? coordinates : call(coordinates, "getPos");
        return p instanceof BlockPos && world.isBlockLoaded((BlockPos)p) ? world.getTileEntity((BlockPos)p) : null;
    }

    private static void readReactor(TargetContext ctx, TileEntity tile, Object data, String kind, NBTTagCompound n) {
        n.setString("kind", kind);
        n.setBoolean("naquadah", "naquadah".equals(kind));
        n.setBoolean("formed", formed(data));
        if (!n.getBoolean("formed")) return;
        switch (kind) {
            case "fission":
                Hud.put(n, "running", get(data, "active"));
                Hud.put(n, "locked", value(data, "isForceDisabled", "forceDisable"));
                double water = amount(call(get(data, "coolantTank"), "getFluidAmount"));
                double sodium = amount(call(get(data, "gasCoolantTank"), "getStored"));
                n.setString("coolingMode", water > 0 ? "water" : sodium > 0 ? "sodium" : "idle");
                Hud.put(n, "temperature", call(data, "getTemperature"));
                Hud.put(n, "burn", get(data, "lastBurnRate"));
                Hud.put(n, sodium > 0 && water <= 0 ? "heatedSodium" : "steam", get(data, "lastBoilRate"));
                Hud.put(n, "rateLimit", get(data, "rateLimit"));
                Hud.put(n, "damage", get(data, "reactorDamage"));
                Hud.put(n, "assemblies", get(data, "fuelAssemblies"));
                break;
            case "fusion":
                Hud.put(n, "ignited", value(data, "isBurning", "burning"));
                Hud.put(n, "plasma", value(data, "getPlasmaTemp", "plasmaTemperature"));
                Hud.put(n, "temperature", call(data, "getCaseTemp"));
                Hud.put(n, "injection", value(data, "getInjectionRate", "injectionRate"));
                Hud.put(n, "burn", get(data, "lastBurned"));
                Hud.put(n, "steam", call(data, "getSteamPerTick", true));
                Hud.put(n, "generation", call(data, "getPassiveGeneration", false, true));
                putEnergy(n, call(data, "getBufferedEnergy"), call(data, "getBufferSize"));
                break;
            case "naquadah":
                Hud.put(n, "running", value(data, "isBurning", "burning"));
                Hud.put(n, "ready", call(data, "hasReadyHohlraum"));
                Hud.put(n, "plasma", value(data, "getPlasmaTemperature", "plasmaTemperature"));
                Hud.put(n, "temperature", call(data, "getCaseTemperature"));
                Hud.put(n, "injection", get(data, "injectionRate"));
                Hud.put(n, "laser", get(data, "laserCharges"));
                Hud.put(n, "steam", call(data, "getSteamPerTick", true));
                Hud.put(n, "generation", value(data, "getLastOutput", "lastOutput"));
                putEnergy(n, call(data, "getEnergy"), call(data, "getMaxEnergy"));
                break;
            case "sps":
                Hud.put(n, "ready", get(data, "couldOperate"));
                Hud.put(n, "usage", get(data, "lastReceivedEnergy"));
                Object processed = get(data, "lastProcessed");
                if (finite(processed)) n.setBoolean("running", ((Number)processed).doubleValue() > 0);
                Hud.put(n, "antimatter", call(data, "getProcessRate"));
                MachineHud.putFraction(n, call(data, "getScaledProgress"), 1);
                spsEnergy(n, tile.getWorld(), data);
                break;
            default: return;
        }
        if (canView(ctx, tile)) snapshotTanks(data, n, "fusion".equals(kind) || "naquadah".equals(kind));
    }

    private static double amount(Object number) {
        return finite(number) ? ((Number)number).doubleValue() : 0;
    }

    private static void spsEnergy(NBTTagCompound out, World world, Object structure) {
        // SPS buffers energy at its ports, not in its casing. Sum the same ports for every component.
        Object locations = get(structure, "locations");
        if (!(locations instanceof Iterable)) return;
        double energy = 0, capacity = 0;
        for (Object location : (Iterable<?>)locations) {
            TileEntity port = tileAt(world, location);
            if (!is(port, SPS_PORT) || get(port, "structure") != structure) continue;
            Object stored = call(port, "getEnergy"), max = call(port, "getMaxEnergy");
            if (finite(stored) && finite(max)) {
                energy += ((Number)stored).doubleValue();
                capacity += ((Number)max).doubleValue();
            }
        }
        putEnergy(out, energy, capacity);
    }

    private static void snapshotTanks(Object container, NBTTagCompound n, boolean items) {
        NBTTagList fluids = new NBTTagList(), gases = new NBTTagList(), stacks = new NBTTagList();
        Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Map<Object, String> fluidRoles = new IdentityHashMap<>();
        nameTank(fluidRoles, value(container, "getWaterTank", "waterTank"), "waterTank");
        nameTank(fluidRoles, value(container, "getSteamTank", "steamTank"), "steamTank");
        nameTank(fluidRoles, get(container, "coolantTank"), "waterTank");
        if (is(container, LARGE + "machine.TileEntityLargeElectrolyticSeparator")) {
            nameTank(fluidRoles, get(container, "fluidTank"), "inputFluidTank");
        }
        Object fluidList = call(container, "getFluidTanks", (Object)null);
        if (fluidList instanceof Iterable) for (Object tank : (Iterable<?>)fluidList) {
            if (visited.add(tank)) MachineHud.fluid(fluids, tank, fluidRoles.get(tank));
        }
        // Fusion exposes water and steam directly instead of implementing getFluidTanks.
        for (String role : new String[]{"waterTank", "steamTank"}) {
            Object tank = call(container, "waterTank".equals(role) ? "getWaterTank" : "getSteamTank");
            if (visited.add(tank)) MachineHud.fluid(fluids, tank, role);
        }
        Map<Object, String> gasRoles = new IdentityHashMap<>();
        for (String role : new String[]{"fuelTank", "wasteTank", "gasCoolantTank", "heatedCoolantTank", "inputTank",
                "outputTank", "richNaquadahTank", "richUraniumTank", "steamTank"}) {
            nameTank(gasRoles, get(container, role), role);
        }
        if (is(container, SPS_DATA)) {
            nameTank(gasRoles, get(container, "inputTank"), "poloniumTank");
            nameTank(gasRoles, get(container, "outputTank"), "antimatterTank");
        } else if (is(container, LARGE + "machine.TileEntityLargeElectrolyticSeparator")) {
            nameTank(gasRoles, get(container, "leftTank"), "leftOutputTank");
            nameTank(gasRoles, get(container, "rightTank"), "rightOutputTank");
        }
        for (String name : new String[]{"Deuterium", "Tritium", "Fuel"}) {
            Object tank = call(container, "get" + name + "Tank");
            if (tank != null && visited.add(tank)) gas(gases, tank, name.toLowerCase(java.util.Locale.ROOT) + "Tank");
        }
        Object gasList = call(container, "getGasTanks", (Object)null);
        if (gasList instanceof Iterable) for (Object tank : (Iterable<?>)gasList) {
            if (visited.add(tank)) gas(gases, tank, gasRoles.get(tank));
        }
        if (items) {
            Object slots = call(container, "getInventorySlots", (Object)null);
            if (slots instanceof Iterable) for (Object slot : (Iterable<?>)slots) {
                Object stack = value(slot, "getStack", "current");
                if (stack instanceof ItemStack) Hud.stack(stacks, (ItemStack)stack);
            }
            Object hohlraum = call(call(container, "getHohlraumSlot"), "getStack");
            if (hohlraum instanceof ItemStack) Hud.stack(stacks, (ItemStack)hohlraum);
        }
        if (!fluids.isEmpty()) n.setTag("fluids", fluids);
        if (!gases.isEmpty()) n.setTag("gases", gases);
        if (!stacks.isEmpty()) n.setTag("contents", stacks);
    }

    private static void nameTank(Map<Object, String> names, Object tank, String role) {
        if (tank != null) names.put(tank, role);
    }

    private static void gas(NBTTagList out, Object tank, String role) {
        Object cap = call(tank, "getCapacity"), stored = call(tank, "getStored");
        if (out.tagCount() >= 12 || !(cap instanceof Number) || !(stored instanceof Number) || ((Number)cap).longValue() <= 0) return;
        NBTTagCompound n = new NBTTagCompound();
        long amount = ((Number)stored).longValue();
        if (amount > 0) {
            Object gas = call(call(tank, "getGas"), "getGas");
            if (gas == null) gas = call(tank, "getGasType");
            Hud.put(n, "gas", call(gas, "getName"));
            Hud.put(n, "key", value(gas, "getTranslationKey", "unlocalizedName"));
        }
        if (role != null) n.setString("role", role);
        n.setLong("amount", amount);
        n.setLong("max", ((Number)cap).longValue());
        out.appendTag(n);
    }

    private static ResourceLocation gasType(String name) {
        // Gemma's native type uses the UTF-8 name, hex-encoded to keep every gas registry name distinct.
        StringBuilder path = new StringBuilder("gas/");
        for (byte value : name.getBytes(StandardCharsets.UTF_8)) {
            path.append(Character.forDigit((value & 255) >>> 4, 16));
            path.append(Character.forDigit(value & 15, 16));
        }
        return new ResourceLocation("mekanism", path.toString());
    }

    private static void energy(NBTTagCompound out, Object target) {
        double total = 0, cap = 0;
        Object containers = call(target, "getEnergyContainers", (Object)null);
        if (containers instanceof Iterable) for (Object energy : (Iterable<?>)containers) {
            Object stored = call(energy, "getEnergy"), max = call(energy, "getMaxEnergy");
            if (finite(stored) && finite(max)) { total += ((Number)stored).doubleValue(); cap += ((Number)max).doubleValue(); }
        }
        if (cap > 0) putEnergy(out, total, cap);
        else putEnergy(out, call(target, "getEnergy"), call(target, "getMaxEnergy"));
    }

    private static void putEnergy(NBTTagCompound out, Object stored, Object max) {
        if (finite(stored) && finite(max) && ((Number)max).doubleValue() > 0) {
            out.setDouble("energy", ((Number)stored).doubleValue()); out.setDouble("energyMax", ((Number)max).doubleValue());
        }
    }

    static String formatEnergy(double joules) {
        Object display = call(type(UTIL), "getEnergyDisplay", joules);
        return display instanceof String ? TextFormatting.getTextWithoutFormattingCodes((String)display) : Hud.amount(joules) + " J";
    }

    private static void replaceFallbackEnergy(IGemmaTooltip tip, NBTTagCompound n) {
        if (n == null || !n.hasKey("energyMax", 99)) return;
        // Preserve Gemma's energy visibility switch; replace its FE row only when it was collected.
        boolean hasNativeBar = tip.getItems().stream().anyMatch(row -> row.getTags().contains(NATIVE_ENERGY));
        for (Iterator<TooltipItem> it = tip.getItems().iterator(); it.hasNext();) {
            TooltipItem row = it.next();
            if (!row.getTags().contains(FALLBACK_ENERGY)) continue;
            if (hasNativeBar) it.remove();
            else {
                row.setDisplay(energyBar(n));
                hasNativeBar = true;
            }
        }
    }

    private static void drawEnergy(NBTTagCompound n, IGemmaTooltip tip) {
        if (n.hasKey("energyMax", 99)) tip.addLine(energyBar(n).tagged(NATIVE_ENERGY));
    }

    private static TooltipContent energyBar(NBTTagCompound n) {
        double value = n.getDouble("energy"), max = n.getDouble("energyMax");
        long scale = 1000000;
        long scaled = Math.round(scale * Math.max(0, Math.min(1, value / max)));
        String caption = Hud.tr("mek.energy_storage", formatEnergy(value), formatEnergy(max)).getUnformattedComponentText();
        return TooltipContent.storage(StorageView.slot(Hud.id("mek_energy"), scaled, scale).withColor(0xFF8FC2EC).withText(caption));
    }

    private static void removeDuplicateTanks(IGemmaTooltip tip) {
        boolean hasFluidTanks = tip.getItems().stream().anyMatch(row -> row.getTags().contains(FLUID_TANK));
        boolean hasGasTanks = tip.getItems().stream().anyMatch(row -> row.getTags().contains(GAS_TANK));
        tip.getItems().removeIf(row -> (hasFluidTanks && row.getTags().contains(FALLBACK_FLUID))
                || (hasGasTanks && Hud.from(row, GEMMA_GAS)));
    }

    private static void drawInventory(NBTTagCompound n, IGemmaTooltip tip) {
        MachineHud.contents(n, tip, "contents");
        drawEnergy(n, tip);
        NBTTagList fluids = n.getTagList("fluids", 10);
        for (int i = 0; i < fluids.tagCount(); i++) {
            NBTTagCompound tank = fluids.getCompoundTagAt(i);
            FluidStack fluid = FluidStack.loadFluidStackFromNBT(tank.getCompoundTag("fluid"));
            StorageView view = StorageView.fluid(fluid, tank.getLong("amount"), tank.getLong("max")).at(i);
            if (fluid == null) {
                String role = tank.hasKey("role") ? tank.getString("role") : "empty";
                view = view.withType(EMPTY_FLUID_ROLE).withLabel(TANK_LABEL + role);
            }
            tip.addLine(TooltipContent.storage(view).tagged(FLUID_TANK));
        }
        NBTTagList gases = n.getTagList("gases", 10);
        for (int i = 0; i < gases.tagCount(); i++) {
            NBTTagCompound gas = gases.getCompoundTagAt(i);
            long amount = gas.getLong("amount");
            ResourceLocation type = gas.hasKey("gas") ? gasType(gas.getString("gas")) : UNKNOWN_GAS;
            String label = gas.getString("key");
            if (amount == 0) {
                type = gas.hasKey("role") ? EMPTY_GAS_ROLE : EMPTY_GAS;
                label = TANK_LABEL + (gas.hasKey("role") ? gas.getString("role") : "empty");
            }
            StorageView view = StorageView.slot(type, amount, gas.getLong("max")).at(i).withUnit("mB");
            if (!label.isEmpty()) view = view.withLabel(label);
            tip.addLine(TooltipContent.storage(view).tagged(GAS_TANK));
        }
    }

    private static void drawReactor(NBTTagCompound n, IGemmaTooltip tip) {
        if (!n.hasKey("kind")) return;
        boolean formed = n.getBoolean("formed");
        Hud.statusLine(tip, formed, "machine.formed", "machine.unformed");
        if (!formed) return;
        switch (n.getString("kind")) {
            case "fission":
                if (n.hasKey("running", 99)) {
                    Hud.statusLine(tip, n.getBoolean("running"), "machine.running", "mek.structure.stopped");
                }
                if (n.hasKey("locked", 99)) {
                    Hud.statusLine(tip, n.getBoolean("locked"), "mek.structure.locked", "mek.structure.unlocked");
                }
                break;
            case "fusion":
                if (n.hasKey("ignited", 99)) {
                    Hud.statusLine(tip, n.getBoolean("ignited"), "mek.structure.ignited", "mek.structure.not_ignited");
                }
                break;
            case "sps":
                if (n.hasKey("running", 99)) {
                    Hud.statusLine(tip, n.getBoolean("running"), "mek.structure.converting", "mek.structure.not_converting");
                }
                if (n.hasKey("ready", 99)) {
                    Hud.statusLine(tip, n.getBoolean("ready"), "machine.ready", "machine.not_ready");
                }
                break;
            case "naquadah":
                if (n.hasKey("running", 99)) {
                    Hud.statusLine(tip, n.getBoolean("running"), "mek.structure.ignited", "mek.structure.not_ignited");
                }
                if (n.hasKey("ready", 99)) {
                    Hud.statusLine(tip, n.getBoolean("ready"), "mek.structure.hohlraum_ready", "mek.structure.hohlraum_not_ready");
                }
                break;
        }
        if (n.hasKey("coolingMode")) Hud.row(tip, "mek.structure.cooling_mode", Hud.lang("fission.cooling." + n.getString("coolingMode")));
        stat(n, tip, "temperature", "mek.structure.casing_temp");
        stat(n, tip, "plasma", "mek.structure.plasma_temp");
        stat(n, tip, "burn", "mek.structure.burn");
        stat(n, tip, "rateLimit", "mek.structure.rate_limit");
        stat(n, tip, "injection", "mek.structure.injection");
        stat(n, tip, "steam", "mek.structure.steam");
        stat(n, tip, "heatedSodium", "mek.structure.heated_sodium");
        stat(n, tip, "damage", "mek.structure.damage");
        stat(n, tip, "assemblies", "mek.structure.assemblies");
        stat(n, tip, "laser", "mek.structure.laser");
        stat(n, tip, "antimatter", "mek.structure.antimatter");
        if (n.hasKey("usage", 99)) tip.addLine(Hud.text("mek.usage", Hud.POWER_CONSUMPTION, formatEnergy(n.getDouble("usage"))));
        if (n.hasKey("generation", 99)) tip.addLine(Hud.text("mek.generation", Hud.POWER_GENERATION, formatEnergy(n.getDouble("generation"))));
        MachineHud.progress(n, tip);
        drawInventory(n, tip);
    }

    private static void stat(NBTTagCompound n, IGemmaTooltip tip, String key, String label) {
        if (n.hasKey(key, 99)) Hud.row(tip, label, Hud.amount(n.getDouble(key)));
    }
}
