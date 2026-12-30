package kompsos.atrfweather;

import dev.protomanly.pmweather.block.ModBlocks;
import kompsos.atrf.vm.HostFiles;
import kompsos.atrf.vm.MachineSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.file.Files;
import java.nio.file.Path;

/** Only in development: puts the blocks into a world, lets a storm come and writes down what the instruments say. */
@net.neoforged.neoforge.gametest.PrefixGameTestTemplate(false)
public final class Check {
    /** Keeps the test server running. The check below stops it. */
    @net.minecraft.gametest.framework.GameTest(templateNamespace = "minecraft", template = "igloo/top", timeoutTicks = 100000)
    public static void wait(net.minecraft.gametest.framework.GameTestHelper helper) {}

    private static int ticks;
    private static WeatherDevice device;

    static void start(net.neoforged.bus.api.IEventBus bus) {
        bus.addListener((net.neoforged.neoforge.event.RegisterGameTestsEvent event) -> event.register(Check.class));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> {
            try {
                tick(event.getServer().overworld());
            } catch (Exception e) {
                e.printStackTrace();
                System.out.println("CHECK FAILED");
                event.getServer().halt(false);
            }
        });
    }

    private static void tick(ServerLevel level) throws Exception {
        final BlockPos at = level.getSharedSpawnPos().atY(150), radar = at.east(4), radio = at.west(6);
        if (ticks == 0) {
            for (BlockPos p : new BlockPos[]{at, radar, radio}) level.setBlockAndUpdate(p.below(), Blocks.STONE.defaultBlockState());
            for (BlockPos p : new BlockPos[]{at, radar, radio}) level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState()); // The world may be from an earlier check.
            level.setBlockAndUpdate(at, AtrfWeather.TRANSMITTER.get().defaultBlockState());
            level.setBlockAndUpdate(radar, ModBlocks.RADAR.get().defaultBlockState());
            level.setBlockAndUpdate(radio, AtrfWeather.RECEIVER.get().defaultBlockState());
            ((TransmitterBlockEntity) level.getBlockEntity(at)).on(true);
            ((TransmitterBlockEntity) level.getBlockEntity(at)).message("This is a test message.");
            ((ReceiverBlockEntity) level.getBlockEntity(radio)).nextMode();
            device = new WeatherDevice(new kompsos.atrf.api.ComputerAddon.Computer() {
                public ServerLevel level() { return level; }

                public BlockPos pos() { return at; }

                public boolean on() { return true; }

                public MachineSpec spec() { return MachineSpec.factory(Path.of("none.img")); }

                public BlockPos device(int port) { return new BlockPos[]{radar, at, radio, null}[port]; }

                public int ports() { return 4; }
            });
            device.files(new HostFiles());
            final var disc = AtrfWeather.SUITE.get().medium(level.getServer());
            System.out.println("CHECK disc " + disc.list());
            if (disc.size("install") == 0) throw new IllegalStateException("The disc is empty");
        }
        if (ticks == 400) { // The command for this needs a player.
            final var weather = (dev.protomanly.pmweather.weather.WeatherHandlerServer) dev.protomanly.pmweather.event.GameBusEvents.MANAGERS.get(level.dimension());
            final var storm = dev.protomanly.pmweather.weather.storms.StormTypes.SUPERCELL.create(
                    new dev.protomanly.pmweather.weather.storms.StormSpawnProperties(weather, level, at.offset(500, 0, 300).getCenter(), null));
            storm.stage = storm.maxStage = 3;
            storm.windspeed = storm.maxWindspeed = 150;
            storm.width = storm.maxWidth = 100;
            storm.velocity = net.minecraft.world.phys.Vec3.ZERO;
            storm.initFirstTime();
            storm.calcRain();
            weather.addStorm(storm);
        }
        ticks++;
        device.tick();
        final Site site = Site.of(level, radar);
        site.watch();
        if (ticks % 400 == 0) {
            final ReceiverBlockEntity receiver = (ReceiverBlockEntity) level.getBlockEntity(radio);
            System.out.println("CHECK " + ticks + " radar " + site.state + "\n" + site.now + "storms:\n" + site.storms + "alerts:\n" + site.warnings + "display: " + receiver.display().replace("\n", " / ") + " lamp " + level.getBlockState(radio) + "\nheard:\n" + receiver.heard());
        }
        if (ticks == 1600) {
            Files.write(Path.of("radar.bin"), site.radar);
            Files.write(Path.of("before.bin"), site.before);
            System.out.println("CHECK DONE " + site.radar.length + " " + site.before.length + " mean tick " + level.getServer().getAverageTickTimeNanos() / 1e6 + " ms");
            level.getServer().halt(false);
        }
    }
}
