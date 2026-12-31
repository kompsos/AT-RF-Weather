package kompsos.atrfweather;

import kompsos.atrf.block.Spot;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** A weather radio station in a cabinet, with its antenna on top. */
public final class TransmitterBlock extends WeatherBlock {
    public TransmitterBlock(Properties properties) {
        super(properties, 2, 2, 14, 14, 14);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(TransmitterBlock::new);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TransmitterBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, AtrfWeather.TRANSMITTER_ENTITY.get(), (l, p, s, entity) -> entity.tick());
    }

    @Override
    Component use(Level level, BlockPos pos, boolean sneaking) {
        if (!(Spot.at(level, pos) instanceof TransmitterBlockEntity station)) return Component.empty();
        if (sneaking) station.tune(station.khz() + 25);
        else station.on(!station.on());
        return Component.translatable(station.on() ? "message.atrf_weather.station_on" : "message.atrf_weather.station_off", station.call(), megahertz(station.khz()));
    }
}
