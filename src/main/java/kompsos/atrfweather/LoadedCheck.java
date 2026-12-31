package kompsos.atrfweather;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.block.Gear;
import kompsos.atrf.block.GearBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ForcedChunksSavedData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Only in development: a server without players, twice. The first time it switches computers and transmitters on, far away
 * from everything. The second time it looks whether they run without anybody loading their chunks, and whether the chunks are let go in the end.
 */
final class LoadedCheck {
    private static final Path MARK = Path.of("switched-on");
    /** Each in its own place, far from the others. */
    private static final BlockPos LAPTOP = at(0), TELEVISION = at(1), RADIO = at(2), AERIAL = RADIO.east(44), STATION = at(3), OFF = at(4), LISTENING = at(5);
    private static final BlockPos[] KEPT = {LAPTOP, TELEVISION, RADIO, AERIAL, STATION}, NOT_KEPT = {OFF, LISTENING}, ALL = {LAPTOP, TELEVISION, RADIO, AERIAL, STATION, OFF, LISTENING};

    private static int ticks;
    private static boolean second;

    private LoadedCheck() {}

    private static BlockPos at(int i) {
        return new BlockPos(3000 + 400 * i, 150, 3000);
    }

    static void start(net.neoforged.bus.api.IEventBus bus) {
        bus.addListener((net.neoforged.neoforge.event.RegisterGameTestsEvent event) -> event.register(Check.class)); // Keeps the server running.
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> {
            try {
                if (tick(event.getServer().overworld())) {
                    System.out.println("CHECK DONE " + (second ? "second" : "first") + " start");
                    event.getServer().halt(false);
                }
            } catch (Exception e) {
                e.printStackTrace();
                System.out.println("CHECK FAILED");
                event.getServer().halt(false);
            }
        });
    }

    /** Whether a chunk is there, without loading it. */
    private static boolean there(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4) && level.isPositionEntityTicking(pos);
    }

    private static void need(boolean fine, String what) {
        System.out.println("CHECK " + (fine ? "ok   " : "WRONG ") + what);
        if (!fine) throw new IllegalStateException(what);
    }

    private static void put(ServerLevel level, BlockPos pos, BlockState state) {
        level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, true);
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos, state);
    }

    private static void switchOn(ServerLevel level, BlockPos pos) {
        final GearBlockEntity gear = (GearBlockEntity) level.getBlockEntity(pos);
        final CompoundTag tag = gear.saveWithoutMetadata(level.registryAccess());
        tag.putBoolean("on", true);
        gear.loadWithComponents(tag, level.registryAccess());
    }

    private static boolean laptopOn(ServerLevel level) {
        return level.getBlockState(LAPTOP).getValue(kompsos.atrf.block.DeskBlock.ON);
    }

    private static boolean tick(ServerLevel level) throws Exception {
        if (ticks == 0) second = Files.exists(MARK);
        ticks++;
        return second ? afterRestart(level) : before(level);
    }

    private static boolean before(ServerLevel level) throws Exception {
        if (ticks == 1) {
            put(level, LAPTOP, AtRf.LAPTOP.get().defaultBlockState());
            put(level, OFF, AtRf.LAPTOP.get().defaultBlockState());
            put(level, TELEVISION, AtRf.GEAR.get(Gear.HARRISITE_TRANSMITTER).get().defaultBlockState());
            put(level, RADIO, AtRf.GEAR.get(Gear.KENWOODLAND_TS440).get().defaultBlockState());
            put(level, AERIAL, AtRf.GEAR.get(Gear.CACTUSCRAFT_WHIP).get().defaultBlockState());
            put(level, LISTENING, AtRf.GEAR.get(Gear.HOLLOWCRAFTERS_S38).get().defaultBlockState());
            put(level, STATION, AtrfWeather.TRANSMITTER.get().defaultBlockState());
            ((GearBlockEntity) level.getBlockEntity(RADIO)).plug(0, AERIAL);
            switchOn(level, TELEVISION);
            switchOn(level, RADIO);
            switchOn(level, LISTENING);
            ((TransmitterBlockEntity) level.getBlockEntity(STATION)).on(true);
        }
        if (ticks == 40) ((ComputerBlockEntity) level.getBlockEntity(LAPTOP)).pressPower();
        if (ticks == 120) for (BlockPos pos : ALL) level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, false);
        if (ticks < 600) return false;
        look(level);
        need(((GearBlockEntity) level.getBlockEntity(RADIO)).cable(0) != null, "the cable to the antenna is in");
        Files.writeString(MARK, "");
        return true;
    }

    private static void look(ServerLevel level) {
        for (BlockPos pos : KEPT) need(there(level, pos), "runs: " + pos.toShortString() + " in chunk " + new ChunkPos(pos));
        for (BlockPos pos : NOT_KEPT) need(!there(level, pos), "is not kept: " + pos.toShortString());
        need(laptopOn(level), "the laptop is on");
    }

    private static boolean afterRestart(ServerLevel level) throws Exception {
        if (ticks == 1) Files.delete(MARK);
        if (ticks == 200) {
            look(level);
            final ComputerBlockEntity laptop = (ComputerBlockEntity) level.getBlockEntity(LAPTOP);
            final var field = ComputerBlockEntity.class.getDeclaredField("machine");
            field.setAccessible(true);
            need(field.get(laptop) instanceof kompsos.atrf.vm.Machine machine && machine.isOn(), "the laptop started again by itself");
            // Switched off, and taken away in ways that tell nobody.
            laptop.pressPower();
            ((TransmitterBlockEntity) level.getBlockEntity(STATION)).on(false);
            level.setBlock(TELEVISION, Blocks.AIR.defaultBlockState(), 2);
            ((GearBlockEntity) level.getBlockEntity(RADIO)).act(null, power());
        }
        if (ticks < 210) return false;
        boolean gone = true;
        for (BlockPos pos : ALL) gone &= !there(level, pos);
        if (ticks > 6000) for (BlockPos pos : ALL) need(!there(level, pos), "is let go: " + pos.toShortString());
        if (gone) need(!saved(level).contains("ModForced"), "all chunks are let go after " + (ticks - 200) + " ticks");
        return gone;
    }

    /** What the world remembers about chunks that are held. Those of the test server itself aren't in the part for mods. */
    private static CompoundTag saved(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(ForcedChunksSavedData.factory(), "chunks").save(new CompoundTag(), level.registryAccess());
    }

    private static CompoundTag power() {
        final CompoundTag tag = new CompoundTag();
        tag.putString("do", "power");
        return tag;
    }
}
