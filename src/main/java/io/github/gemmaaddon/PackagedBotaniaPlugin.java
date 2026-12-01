package io.github.gemmaaddon;

import darktire.gemma.api.GemmaPlugin;
import darktire.gemma.api.IGemmaClientRegistrar;
import darktire.gemma.api.IGemmaCommonRegistrar;
import darktire.gemma.api.IGemmaPlugin;
import darktire.gemma.api.storage.StorageChannel;
import darktire.gemma.api.storage.StorageMode;
import darktire.gemma.api.storage.StorageView;
import darktire.gemma.api.tooltip.IGemmaGraphics.Role;
import darktire.gemma.api.tooltip.TooltipContent;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTank;
import vazkii.botania.common.block.ModBlocks;

@GemmaPlugin("packaged_botania")
public final class PackagedBotaniaPlugin implements IGemmaPlugin {
    private static final String GROUP = "packaged_botania", PREFIX = "nyonio.packagedbotania.tile.Tile";
    private static final String TERRA = PREFIX + "TerraPlateCrafter", INFUSER = PREFIX + "ManaInfuserCrafter";
    private static final String DAISY = PREFIX + "PureDaisyCrafter", POTTED = PREFIX + "ApothecaryCrafter";
    private static final String POOL = PREFIX + "ManaPoolCrafter", RUNE = PREFIX + "RuneAltarCrafter";
    private static final ResourceLocation DATA = Hud.id(GROUP + "/crafting"), WATER = Hud.id(GROUP + "/water");

    @Override public void register(IGemmaCommonRegistrar registrar) {
        Hud.options(registrar, GROUP, "mana", "agglomeration", "platform", "daisy_time");
        Hud.collectTiles(registrar, DATA, (ctx, tile, n) -> {
            Hud.put(n, "mana", ReadAccess.call(tile, "getCurrentMana"));
            Hud.put(n, "capacity", ReadAccess.call(tile, "getManaCapacity"));
            // isBusy() means the batch cannot accept more input, not that its timer is running.
            if (ReadAccess.is(tile, DAISY) && ReadAccess.yes(ReadAccess.get(tile, "isWorking")))
                Hud.put(n, "remaining", ReadAccess.get(tile, "remainingTicks"));
            if ((ReadAccess.is(tile, TERRA) || ReadAccess.is(tile, INFUSER)) && loadedPlatform(tile)) {
                if (ReadAccess.is(tile, INFUSER)) {
                    n.setBoolean("infuser", true);
                    Hud.put(n, "platform", ReadAccess.call(tile, "hasValidPlatform"));
                } else {
                    Object recipe = ReadAccess.get(tile, "currentRecipe");
                    Object valid = recipe != null ? ReadAccess.call(tile, "hasValidPlatform", recipe) : defaultTerra(tile);
                    Hud.put(n, "platform", valid);
                }
            }
        }, ReadAccess.types(TERRA, INFUSER, DAISY, POOL, RUNE));
        for (Class<?> type : ReadAccess.types(POTTED)) registerWater(registrar, type.asSubclass(TileEntity.class));
    }

    private <T extends TileEntity> void registerWater(IGemmaCommonRegistrar registrar, Class<T> type) {
        registrar.registerStorageSlot(WATER, type, StorageMode.REPLACE, StorageChannel.FLUID, (ctx, tile) -> {
            Object value = ReadAccess.get(tile, "waterTank");
            if (!(value instanceof FluidTank)) return null;
            FluidTank tank = (FluidTank)value;
            FluidStack current = tank.getFluid();
            return StorageView.slot(Hud.id("water"), tank.getFluidAmount(), tank.getCapacity()).withUnit("mB")
                    .withFluid(current == null ? new FluidStack(FluidRegistry.WATER, 1) : current.copy());
        });
    }

    @Override public void registerClient(IGemmaClientRegistrar registrar) {
        // The native storage provider owns water visibility (same slot preferences as other fluid tanks).
        Hud.show(registrar, GROUP, "platform", DATA, 129, (n, tip) -> {
            if (n.hasKey("platform", 99)) Hud.platform(tip, n.getBoolean("platform"));
        }, ReadAccess.types(TERRA, INFUSER));
        Hud.show(registrar, GROUP, "mana", DATA, 130, (n, tip) -> {
            if (n.getInteger("capacity") > 0) tip.addLine(Hud.mana(n.getInteger("mana"), n.getInteger("capacity")));
        }, ReadAccess.types(POOL, RUNE));
        Hud.show(registrar, GROUP, "agglomeration", DATA, 131, (n, tip) -> {
            int cap = n.getInteger("capacity");
            if (cap <= 0) return;
            if (n.getBoolean("infuser")) tip.addLine(Hud.manaTask("infuser.crafting_mana", n.getInteger("mana"), cap));
            else tip.addLine(TooltipContent.storage(StorageView.slot(new ResourceLocation("botania", "terra_plate_mana"),
                    n.getInteger("mana"), cap).withLabel("gemma.botania.terra_plate.mana").withUnit("Mana").withColor(0xFF00C6FF)));
        }, ReadAccess.types(TERRA, INFUSER));
        Hud.show(registrar, GROUP, "daisy_time", DATA, 130, (n, tip) -> {
            if (n.getInteger("remaining") > 0) Hud.row(tip, "daisy.time", Hud.amount(n.getInteger("remaining") / 20.0));
        }, ReadAccess.types(DAISY));
    }

    private static boolean loadedPlatform(TileEntity tile) {
        World world = tile.getWorld();
        BlockPos pos = tile.getPos().down();
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
            if (!world.isBlockLoaded(pos.add(x, 0, z))) return false;
        return true;
    }

    private static boolean defaultTerra(TileEntity tile) {
        World world = tile.getWorld();
        BlockPos pos = tile.getPos().down();
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            Block expected = Math.abs(x) + Math.abs(z) == 1 ? Blocks.LAPIS_BLOCK : ModBlocks.livingrock;
            if (world.getBlockState(pos.add(x, 0, z)).getBlock() != expected) return false;
        }
        return true;
    }
}
