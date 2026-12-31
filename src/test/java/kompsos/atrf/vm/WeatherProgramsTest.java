package kompsos.atrf.vm;

import kompsos.atrfweather.Preview;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Runs the programs on a real emulated server with made-up weather: rain that moves east by five cells between the pictures. */
@Timeout(300)
class WeatherProgramsTest {
    private static final int CELLS = 96;
    @TempDir
    Path dir;
    private Machine machine;
    private volatile String said = "", told = "";

    private static byte[] rain(double shift) {
        final byte[] cells = new byte[CELLS * CELLS];
        final double[][] storms = {{28, 47, 9, 58}, {62, 22, 6, 45}, {70, 74, 12, 35}, {12, 16, 7, 50}};
        for (int i = 0; i < cells.length; i++) {
            double most = 0;
            for (double[] s : storms) most = Math.max(most, s[3] * Math.exp(-(Math.pow(i % CELLS - s[0] - shift, 2) + Math.pow(i / CELLS - s[1], 2)) / s[2] / s[2]));
            cells[i] = (byte) most;
        }
        return cells;
    }

    private static byte[] file(int between, byte[] a, byte[] b) {
        final byte[] all = new byte[48 + a.length * 2];
        Arrays.fill(all, 0, 48, (byte) ' ');
        final byte[] head = ("WX 96 42.7 " + between + " 90").getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(head, 0, all, 0, head.length);
        all[47] = '\n';
        System.arraycopy(a, 0, all, 48, a.length);
        System.arraycopy(b, 0, all, 48 + a.length, b.length);
        return all;
    }

    @Test
    void showsAndForecasts() throws Exception {
        final byte[] old = rain(-5), now = rain(0), motion = new byte[now.length];
        for (int i = 0; i < now.length; i++) motion[i] = (byte) (now[i] > 5 ? 128 + (i % CELLS - 48) : 0);
        final Ports ports = new Ports();
        ports.keyboard = ports.mouse = true;
        ports.cd = new Medium(dir.resolve("cd"), 64 << 20, bytes -> true);
        ports.cd.fill(kompsos.atrfweather.Suite.files());
        final var chassis = new MachineSpec.Chassis("Hewlett-Pickaxe", "Netherserver LC", true);
        machine = new Machine(new MachineSpec(MachineSpec.Model.NETHERSERVER_LC, chassis, Part.PICKAXE_350W, Part.INBLOCK_PENTABLOCK_PRO_200, List.of(Part.KINGSTONE_ECC_128),
                List.of(new MachineSpec.Disk(Part.SEAGRAVEL_ROCK_40, dir.resolve("server.img"), true)), Part.MVIDIBLOC_PRISM_2M), ports, files -> {
            all(files);
            files.text("weather/info", () -> "radar on\nstation on\ntransmitter on 162400 WAB42\nreceiver 162400 40\nheavy 1\n");
            files.text("weather/now", () -> "temperature 72\ndewpoint 58\nhumidity 60\npressure 1012.4\nwind 14\nfrom 310\nrain 0.00\nfalling none\ntime 3000\nplace 0 0\n");
            files.text("weather/history", () -> "2400 71.0 58.0 1012.0 12 0.00\n");
            files.text("weather/storms", () -> "supercell -850 0 210 0 2 40 60\ntornado 600 -1100 150 40 3 140 90\nsquall 950 1100 -100 -300 2 55 20\n");
            files.text("weather/alerts", () -> "SVR|Severe thunderstorm warning|A severe thunderstorm is 900 blocks to the west, moving east at 210 blocks per minute. Expect strong wind, heavy rain and hail. Stay inside.\n");
            files.text("weather/heard", () -> "This is weather radio station W A B 42, broadcasting on 162.4 megahertz.\nIt is dry.\n");
            files.stream("weather/radar", () -> file(0, now, motion), b -> {});
            files.stream("weather/before", () -> file(480, old, now), b -> {});
            files.add("weather/forecast", () -> said, t -> said = t);
            files.add("weather/control", () -> "", t -> told = t);
        });
        machine.switchOn();
        await(machine::graphics, "the desktop");
        ticks(150);
        machine.mouse(50, 586, 1, 0);
        ticks(4);
        machine.mouse(50, 586, 0, 0);
        ticks(80);
        shot("menu");
        machine.mouse(50, 300, 1, 0);
        ticks(4);
        machine.mouse(50, 300, 0, 0);
        ticks(150);
        shot("installer");
        machine.type("q\n".getBytes());
        ticks(60);
        machine.type("\033[21~".getBytes());
        await(() -> machine.terminal().text().contains("server:~#"), "the server");
        // Only two parts first, picked by hand, then the rest.
        machine.type("clear; sh /drives/cd/install\n".getBytes());
        await(() -> machine.terminal().text().contains("4 [x] Forecast"), "the choice");
        for (String key : new String[]{"2", "3", "4"}) {
            machine.type((key + "\n").getBytes());
            await(() -> machine.terminal().text().contains(key + " [ ]"), key);
        }
        machine.type("\n".getBytes());
        await(() -> machine.terminal().text().contains("Installed: reports"), "the installation");
        machine.type("\n".getBytes());
        run("weather forecast", "the forecast part is not installed");
        run("sh /drives/cd/install nonsense", "there is no part called nonsense");
        run("sh /drives/cd/install all", "Installed: reports screen radio forecast");
        ports.cd = null;
        run("cat /usr/share/menu/*", "Weather|weather");
        run("weather now", "wind         14 mph");
        run("weather storms", "tornado");
        run("weather say hello there", "every round");
        assertEquals("say hello there", told);
        run("weather forecast", "Worked for");
        run("weather nonsense", "weather heard");
        System.out.println(said);
        assertTrue(said.contains("rain"), said);
        machine.type("weather\n".getBytes());
        await(machine::graphics, "the screen");
        String[] names = {"now", "radar", "storms", "forecast", "radio"};
        for (int i = 0; i < 5; i++) {
            machine.type(String.valueOf(i + 1).getBytes());
            ticks(130);
            shot(names[i]);
            if (i != 1) continue;
            machine.type("v".getBytes());
            ticks(60);
            shot("velocity");
            for (int k = 0; k < 4; k++) {
                machine.type("\033[C".getBytes());
                ticks(30);
            }
            shot("future");
        }
        machine.type("\033".getBytes());
        await(() -> !machine.graphics(), "the end");
        machine.close().get();
    }

    /** The laptop has a small screen, a slow processor and little memory. The disc goes in while it runs. */
    @Test
    void installsOnALaptop() throws Exception {
        final Ports ports = new Ports();
        ports.keyboard = ports.mouse = true;
        ports.battery = "Toshibamboo PA24 40 min, 100 %, full";
        machine = new Machine(MachineSpec.laptop(dir.resolve("laptop.img")), ports, files -> {
            all(files);
            files.text("weather/info", () -> "radar none\nstation none\ntransmitter none\nreceiver none\nheavy 0\n");
        });
        machine.switchOn();
        await(machine::graphics, "the desktop");
        ticks(300);
        final int high = machine.gpu().height;
        click(50, high - 14);
        ticks(100);
        click(400, 200);
        final Medium disc = new Medium(dir.resolve("cd"), 64 << 20, bytes -> true);
        disc.fill(kompsos.atrfweather.Suite.files());
        ports.cd = disc;
        ticks(60);
        click(50, high - 14);
        ticks(150);
        shot("laptop-menu");
        click(50, high - 300);
        for (int i = 1; i <= 3; i++) {
            ticks(i * 50);
            shot("laptop-installer-" + i);
        }
        machine.type("\033[21~".getBytes());
        await(() -> !machine.graphics(), "the command line");
        ticks(100);
        machine.type("ls -la /drives/ /drives/cd; sh /drives/cd/install all\n".getBytes());
        await(() -> machine.terminal().text().contains("Installed: reports screen radio forecast"), "the programs on the laptop");
        machine.pullPlug();
        for (int i = 0; i < 100 && machine.isOn(); i++) ticks(1);
    }

    /** How long the screen takes on the slowest laptop, a faster one and a server, in the time of the game. */
    @Test
    void draws() throws Exception {
        final byte[] now = rain(0), motion = new byte[now.length];
        for (int i = 0; i < now.length; i++) motion[i] = (byte) (now[i] > 5 ? 128 + (i % CELLS - 48) : 0);
        for (Part cpu : new Part[]{Part.INBLOCK_I486SL_25, Part.OCS_SHARD_SL_75, Part.INBLOCK_PENTABLOCK_PRO_200}) {
            final Ports ports = new Ports();
            ports.keyboard = ports.mouse = true;
            ports.cd = new Medium(dir.resolve("cd"), 64 << 20, bytes -> true);
            ports.cd.fill(kompsos.atrfweather.Suite.files());
            final MachineSpec laptop = MachineSpec.laptop(dir.resolve("drawing.img"));
            final int[] turn = {0};
            machine = new Machine(new MachineSpec(laptop.model(), laptop.chassis(), laptop.power(), cpu, laptop.ram(), laptop.disks(), laptop.video(), laptop.cards()), ports, files -> {
                all(files);
                files.text("weather/info", () -> "radar on\nstation on\ntransmitter on 162400 WAB42\nreceiver 162400 40\nheavy 0\n");
                files.text("weather/now", () -> "temperature 72\ndewpoint 58\nhumidity 60\npressure 1012.4\nwind 14\nfrom 310\nrain 0.00\nfalling none\ntime " + turn[0] + "\nplace 0 0\n");
                files.text("weather/storms", () -> "supercell -850 0 210 0 2 40 60\ntornado 600 -1100 150 40 3 140 90\nsquall 950 1100 -100 -300 2 55 20\n");
                files.text("weather/alerts", () -> "SVR|Severe thunderstorm warning|A severe thunderstorm is 900 blocks to the west, moving east at 210 blocks per minute. Expect strong wind, heavy rain and hail. Stay inside.\n");
                files.text("weather/heard", () -> "This is weather radio station W A B 42, broadcasting on 162.4 megahertz.\nIt is dry.\n");
                files.stream("weather/radar", () -> { // The beam goes on by a fortieth of a turn.
                    final int from = turn[0]++ * 230 % now.length;
                    for (int i = from; i < from + 230 && i < now.length; i++) if (now[i] > 5) now[i] = (byte) (now[i] ^ 8);
                    return file(0, now, motion);
                }, b -> {});
                files.add("weather/forecast", () -> "Rain in 4 minutes.\n", t -> {});
                files.add("weather/control", () -> "", t -> {});
            });
            machine.switchOn();
            await(machine::graphics, "the desktop");
            machine.type("\033[21~".getBytes());
            await(() -> !machine.graphics(), "the command line");
            ticks(20);
            machine.type("clear; sh /drives/cd/install all; weather speed; echo =\n".getBytes());
            await(() -> machine.terminal().text().contains("\n=\n"), "the drawing");
            System.out.println(cpu.label() + "\n" + machine.terminal().text().strip());
            machine.close().get();
        }
    }

    /** The four files that the screen reads in one go, made of the others. */
    private static void all(HostFiles files) {
        files.text("weather/all", () -> {
            final StringBuilder all = new StringBuilder();
            for (String name : new String[]{"info", "now", "storms", "alerts"}) {
                try (var file = files.open(new li.cil.sedna.fs.Path(List.of("weather", name)), 0)) {
                    final var bytes = java.nio.ByteBuffer.allocate(4000);
                    file.read(0, bytes);
                    all.append(new String(bytes.array(), 0, bytes.position(), StandardCharsets.UTF_8));
                } catch (java.io.IOException e) {
                    all.append("");
                }
                if (!name.equals("alerts")) all.append('\f');
            }
            return all.toString();
        });
    }

    private void click(int x, int y) throws Exception {
        machine.mouse(x, y, 1, 0);
        ticks(10);
        machine.mouse(x, y, 0, 0);
    }

    @Test
    void speaks() throws Exception {
        final byte[] sound = Preview.station();
        final var format = new javax.sound.sampled.AudioFormat(11020, 16, 1, true, false);
        new File("build/shots").mkdirs();
        javax.sound.sampled.AudioSystem.write(new javax.sound.sampled.AudioInputStream(new ByteArrayInputStream(sound), format, sound.length / 2), javax.sound.sampled.AudioFileFormat.Type.WAVE, new File("build/shots/weather-radio.wav"));
        System.out.println("Speech lasts " + sound.length / 2 / 11020 + " s");
        assertTrue(sound.length > 11020 * 2 * 20);
    }

    private void shot(String name) throws Exception {
        final Gpu gpu = machine.gpu();
        final byte[] dots = gpu.dots();
        final var image = new java.awt.image.BufferedImage(gpu.width, gpu.height, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < dots.length; i++) image.setRGB(i % gpu.width, i / gpu.width, Gpu.PALETTE[dots[i] & 255]);
        final File file = new File("build/shots/" + name + ".png");
        file.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(image, "png", file);
    }

    private void ticks(int count) throws InterruptedException {
        for (int i = 0; i < count; i++) {
            machine.tick();
            Thread.sleep(15);
        }
    }

    private int commands;

    private void run(String line, String expected) throws Exception {
        final int check = ++commands;
        machine.type(("clear; " + line + "; echo =$((1000+" + check + "))=\n").getBytes());
        final String done = "=" + (1000 + check) + "=";
        await(() -> machine.terminal().text().contains(done), line);
        System.out.println("> " + line + "\n" + machine.terminal().text().strip() + "\n");
        assertTrue(machine.terminal().text().contains(expected), line);
    }

    private void await(BooleanSupplier condition, String what) throws Exception {
        for (int i = 0; i < 1600; i++) {
            if (condition.getAsBoolean()) return;
            machine.tick();
            Thread.sleep(50);
        }
        throw new AssertionError("Gave up waiting for " + what + ". Screen:\n" + machine.terminal().text());
    }
}
