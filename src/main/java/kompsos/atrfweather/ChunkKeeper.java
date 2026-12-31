package kompsos.atrfweather;

import kompsos.atrf.block.SharedBlockEntity;
import kompsos.atrf.block.Spot;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.world.chunk.TicketController;
import net.neoforged.neoforge.common.world.chunk.TicketHelper;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Keeps the chunk of every transmitter that is on loaded, also right after the server starts. AT/RF does the same for its
 * computers and radios, but only since a version that this mod doesn't need. Server thread only.
 */
final class ChunkKeeper {
    private static final ModConfigSpec.Builder SPEC = new ModConfigSpec.Builder();
    private static final ModConfigSpec.BooleanValue KEEP_LOADED = SPEC.comment("Whether weather transmitters that are on keep their chunk loaded while nobody is near.").define("chunks.keepLoaded", true);
    static final ModConfigSpec CONFIG = SPEC.build();
    static final TicketController TICKETS = new TicketController(AtrfWeather.id("running"), ChunkKeeper::onLoad);
    private static final int EVERY = 20;

    private static final Map<ResourceKey<Level>, Set<BlockPos>> HELD = new HashMap<>();

    private ChunkKeeper() {}

    private static Set<BlockPos> in(ServerLevel level) {
        return HELD.computeIfAbsent(level.dimension(), l -> new HashSet<>());
    }

    /** A transmitter that is on says so in every tick. */
    static void hold(TransmitterBlockEntity station) {
        final ServerLevel level = (ServerLevel) station.getLevel();
        final BlockPos pos = Spot.block(station.getBlockPos());
        if (level.getGameTime() % EVERY == 0 && KEEP_LOADED.get() && in(level).add(pos)) force(level, pos, true);
    }

    /** Whether a transmitter there is on, also when it shares its block with something else. */
    private static boolean sends(BlockEntity entity) {
        if (entity instanceof SharedBlockEntity shared) return shared.pieces().stream().anyMatch(piece -> sends(piece.entity));
        return entity instanceof TransmitterBlockEntity station && station.on();
    }

    /** The world tells what was held when it was saved, before it loads these chunks again. */
    private static void onLoad(ServerLevel level, TicketHelper saved) {
        for (BlockPos pos : saved.getBlockTickets().keySet()) {
            if (KEEP_LOADED.get()) in(level).add(pos);
            else saved.removeAllTickets(pos);
        }
    }

    /** Lets go of the chunks of those that are off or gone. */
    static void onTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % EVERY != 0) return;
        for (ServerLevel level : event.getServer().getAllLevels()) in(level).removeIf(pos -> {
            if (!level.isLoaded(pos)) return false; // Still on its way after a start.
            if (KEEP_LOADED.get() && sends(level.getBlockEntity(pos))) return false;
            force(level, pos, false);
            return true;
        });
    }

    private static void force(ServerLevel level, BlockPos pos, boolean add) {
        final ChunkPos chunk = new ChunkPos(pos);
        TICKETS.forceChunk(level, pos, chunk.x, chunk.z, add, false);
    }

    /** The world has saved what is held. */
    static void onServerStopped(ServerStoppedEvent event) {
        HELD.clear();
    }
}
