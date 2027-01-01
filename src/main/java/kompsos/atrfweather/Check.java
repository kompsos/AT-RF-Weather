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
    private static int step;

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

    /** Puts the real disc in the drive of a running laptop and installs everything. */
    private static void laptop(ServerLevel level, BlockPos at) throws Exception {
        if (ticks == 0) {
            level.setBlockAndUpdate(at.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(at, kompsos.atrf.AtRf.LAPTOP.get().defaultBlockState());
            return;
        }
        final var laptop = (kompsos.atrf.block.ComputerBlockEntity) level.getBlockEntity(at);
        final var field = kompsos.atrf.block.ComputerBlockEntity.class.getDeclaredField("machine");
        field.setAccessible(true);
        final var machine = (kompsos.atrf.vm.Machine) field.get(laptop);
        if (machine == null) return;
        final String text = machine.terminal().text();
        if (ticks > 20000) throw new IllegalStateException("The laptop did not get past step " + step + ":\n" + text);
        if (ticks == 20) laptop.pressPower();
        if (step == 0 && machine.graphics()) {
            laptop.setPart(laptop.discSlot(), new net.minecraft.world.item.ItemStack(AtrfWeather.SUITE.get()));
            laptop.typeOnKeyboard("\033[21~".getBytes());
            step = 1;
        } else if (step == 1 && !machine.graphics() && text.contains("minestone:~#")) {
            laptop.typeOnKeyboard("clear; $(sed -n 's/.*|//p' /drives/cd/disc.menu)\n".getBytes()); // the same command as in the start menu
            step = 2;
        } else if (step == 2 && text.contains("Pick what to install") && text.contains("\n>")) {
            System.out.println("CHECK laptop\n" + text);
            laptop.typeOnKeyboard("\n".getBytes());
            step = 3;
        } else if (step == 3 && text.contains("Installed: ")) {
            System.out.println("CHECK laptop\n" + text);
            step = 4;
        }
    }

    /** A click changes the picture of a radar, but not while a cable connects it to a computer. */
    private static void hands(ServerLevel level, BlockPos radar, kompsos.atrf.block.ComputerBlockEntity laptop) {
        final BlockPos port = radar.above();
        level.setBlockAndUpdate(port, kompsos.atrf.AtRf.SERIAL_PORT.get().defaultBlockState().setValue(kompsos.atrf.block.SerialPortBlock.FACING, net.minecraft.core.Direction.UP));
        final boolean free = click(level, radar);
        laptop.plug(0, port);
        final boolean plugged = click(level, radar);
        level.setBlockAndUpdate(port, Blocks.AIR.defaultBlockState());
        final boolean again = click(level, radar);
        System.out.println("CHECK clicks work without a port's cable " + free + ", with it " + plugged + ", after it " + again);
        if (!free || plugged || !again) throw new IllegalStateException("Clicks on the radar");
    }

    private static boolean click(ServerLevel level, BlockPos pos) {
        final var before = level.getBlockState(pos);
        final var player = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
        player.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() - 1.5);
        player.gameMode.useItemOn(player, level, net.minecraft.world.item.ItemStack.EMPTY, net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(pos.getCenter(), net.minecraft.core.Direction.NORTH, pos, false));
        return level.getBlockState(pos) != before;
    }

    private static boolean tested, crashed;

    /** The weekly test before the storm comes, in standby, and lightning. */
    private static void radio(ServerLevel level, BlockPos at, ReceiverBlockEntity receiver) {
        if (ticks == 100) {
            if (!level.getBlockState(at).getValue(TransmitterBlock.ON)) throw new IllegalStateException("The green lamp of the transmitter is off");
            receiver.nextMode();
            level.setDayTime(6 * 24000 + 4990);
        }
        if (ticks > 100 && ticks < 390 && receiver.display().contains(TransmitterBlockEntity.TEST)) {
            tested = true;
            if (receiver.getBlockState().getValue(WeatherBlock.WARNING)) throw new IllegalStateException("The weekly test lights the lamp");
        }
        if (ticks == 300) dev.protomanly.pmweather.weather.effects.Lightning.LIGHTNING_FUTURES.add(
                new dev.protomanly.pmweather.weather.effects.Lightning.LightningFuture(level, at.offset(900, 0, 0), false, 1, level.getGameTime() + 10));
        if (ticks > 300 && ticks < 330) {
            final var ears = new kompsos.atrf.radio.Air.Antenna(level, at.getX(), at.getY(), at.getZ(), 0, Double.NaN);
            crashed |= kompsos.atrf.radio.Air.WORLD.crash(level.getGameTime(), ears, 3500, kompsos.atrf.radio.Air.Mode.AM) > 10;
        }
        if (ticks == 390) {
            System.out.println("CHECK weekly test " + tested + ", lightning " + crashed + ", display " + receiver.display().replace("\n", " / "));
            if (!tested || !crashed) throw new IllegalStateException("The weekly test or lightning");
            receiver.nextMode();
            receiver.nextMode(); // From standby to off, and on again
        }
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
        if (ticks == 20) ((dev.protomanly.pmweather.weather.WeatherHandlerServer) dev.protomanly.pmweather.event.GameBusEvents.MANAGERS.get(level.dimension())).clearAllStorms(); // Of an earlier check.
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
        radio(level, at, (ReceiverBlockEntity) level.getBlockEntity(radio));
        laptop(level, at.north(6));
        if (ticks == 60) hands(level, radar, (kompsos.atrf.block.ComputerBlockEntity) level.getBlockEntity(at.north(6)));
        ticks++;
        device.tick();
        final Site site = Site.of(level, radar);
        site.watch();
        if (ticks % 400 == 0) {
            final ReceiverBlockEntity receiver = (ReceiverBlockEntity) level.getBlockEntity(radio);
            System.out.println("CHECK " + ticks + " radar " + site.state + "\n" + site.now + "storms:\n" + site.storms + "alerts:\n" + site.warnings + "display: " + receiver.display().replace("\n", " / ") + " lamp " + level.getBlockState(radio) + "\nheard:\n" + receiver.heard());
        }
        if (ticks >= 1600 && step == 4) {
            Files.write(Path.of("radar.bin"), site.radar);
            Files.write(Path.of("before.bin"), site.before);
            System.out.println("CHECK DONE " + site.radar.length + " " + site.before.length + " mean tick " + level.getServer().getAverageTickTimeNanos() / 1e6 + " ms");
            level.getServer().halt(false);
        }
    }
}
