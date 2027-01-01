package kompsos.atrfweather;

import kompsos.atrf.block.Spot;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** A weather radio for the shelf. It wakes everybody when there is a warning, and gives a redstone signal as long as it lasts. */
public final class ReceiverBlock extends WeatherBlock {
    public ReceiverBlock(Properties properties) {
        super(properties, 3, 5, 13, 11, 6);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(ReceiverBlock::new);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ReceiverBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, AtrfWeather.RECEIVER_ENTITY.get(), (l, p, s, entity) -> entity.tick());
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return state.getValue(WARNING) ? 15 : 0;
    }

    @Override
    Component use(Level level, BlockPos pos, boolean sneaking) {
        if (!(Spot.at(level, pos) instanceof ReceiverBlockEntity radio)) return Component.empty();
        if (sneaking) radio.nextChannel();
        else radio.nextMode();
        click(level, pos, !radio.mode().equals("off"));
        return Component.translatable("message.atrf_weather.receiver_" + radio.mode(), megahertz(radio.khz()));
    }
}
