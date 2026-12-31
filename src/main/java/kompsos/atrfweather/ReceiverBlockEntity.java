package kompsos.atrfweather;

import kompsos.atrf.block.AntennaBlockEntity;
import kompsos.atrf.block.Microphones;
import kompsos.atrf.radio.Air;
import kompsos.atrf.vm.SoundCard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Random;

/** A receiver for the seven weather channels, with a speaker, a display and an alarm. */
public final class ReceiverBlockEntity extends BlockEntity {
    /** What the data of a weather station starts with. */
    static final String MARK = "WX1|";
    private static final String[] MODES = {"off", "on", "standby"};
    private static final double GAIN = 0, QUIET = 6, LOUD = 0.7;
    private static final int REACH = 20, FORGET = 200;

    private final Random random = new Random();
    private final SoundCard.Packer packer = new SoundCard.Packer();
    private final Deque<String> lines = new ArrayDeque<>();
    private Air.Antenna antenna;
    private int khz = TransmitterBlockEntity.LOWEST, mode, strength;
    private long heardAt;
    private String warning = "", said = "";
    /** All of the lines, for a computer that asks in every tick. */
    private String heard = "";
    /** What the display shows. The players see it too. */
    private String display = "";

    public ReceiverBlockEntity(BlockPos pos, BlockState state) {
        super(AtrfWeather.RECEIVER_ENTITY.get(), pos, state);
    }

    int khz() {
        return khz;
    }

    int strength() {
        return strength;
    }

    String mode() {
        return MODES[mode];
    }

    public String display() {
        return display;
    }

    void nextMode() {
        mode = (mode + 1) % MODES.length;
        setChanged();
    }

    void nextChannel() {
        khz = khz >= TransmitterBlockEntity.HIGHEST ? TransmitterBlockEntity.LOWEST : khz + 25;
        warning = said = "";
        setChanged();
    }

    /** The last sentences, for a computer. */
    String heard() {
        return heard;
    }

    void tick() {
        final long now = level.getGameTime();
        if (mode == 0) {
            strength = 0;
            warning = said = "";
        } else {
            if (antenna == null) antenna = new Air.Antenna(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.7, worldPosition.getZ() + 0.5, GAIN, Double.NaN);
            final Air.Reception r = Air.WORLD.listen(now, antenna, khz, Air.Mode.FM, AntennaBlockEntity::loss, random);
            strength = (int) Math.max(0, r.strength());
            for (byte[] frame : r.frames()) take(new String(frame, StandardCharsets.UTF_8), now);
            if (now - heardAt > FORGET) warning = said = "";
            if (r.strength() > QUIET && (mode == 1 || !warning.isEmpty())) Microphones.speak(level, worldPosition, REACH, packer.pack(r.sound(), LOUD));
        }
        WeatherBlock.lamp(level, worldPosition, !warning.isEmpty());
        final String shows = mode == 0 ? "" : WeatherBlock.megahertz(khz) + "\n" + (!warning.isEmpty() ? warning : strength <= QUIET ? "NO SIGNAL" : mode == 2 && !said.equals(TransmitterBlockEntity.TEST) ? "STANDBY" : said);
        if (!shows.equals(display)) {
            display = shows;
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private void take(String frame, long now) {
        final String[] parts = frame.split("\\|", 4);
        if (!frame.startsWith(MARK) || parts.length < 4) return;
        heardAt = now;
        final String title = WeatherDevice.clean(parts[2]); // Any computer with a radio can send this, and every player near here sees it.
        warning = parts[1].equals("-") ? "" : title.substring(0, Math.min(40, title.length()));
        final String line = WeatherDevice.clean(parts[3]);
        if (line.isEmpty() || line.equals(said)) return;
        said = line;
        lines.add(line);
        if (lines.size() > 40) lines.poll();
        heard = String.join("\n", lines) + "\n";
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("khz", khz);
        tag.putInt("mode", mode);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        khz = Math.clamp(tag.getInt("khz"), TransmitterBlockEntity.LOWEST, TransmitterBlockEntity.HIGHEST);
        mode = Math.floorMod(tag.getInt("mode"), MODES.length);
        if (tag.contains("display")) display = tag.getString("display");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        final CompoundTag tag = saveWithoutMetadata(registries);
        tag.putString("display", display);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
