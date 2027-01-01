package kompsos.atrfweather;

import kompsos.atrf.block.Spot;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import java.util.Locale;

/** What both weather radios have in common: a front, a red lamp, a click that switches and a sneaking click that changes the channel. */
abstract class WeatherBlock extends BaseEntityBlock implements Spot.Shareable {
    static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    /** The red lamp is on because there is a warning. */
    static final BooleanProperty WARNING = BooleanProperty.create("warning");

    /** The front looks north. */
    private final VoxelShape along, across;

    WeatherBlock(Properties properties, double x0, double z0, double x1, double z1, double height) {
        super(properties);
        along = Block.box(x0, 0, z0, x1, height, z1);
        across = Block.box(z0, 0, x0, z1, height, x1);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(WARNING, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, WARNING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? along : across;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide) player.displayClientMessage(use(level, pos, player.isSecondaryUseActive()), true);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    abstract Component use(Level level, BlockPos pos, boolean sneaking);

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable(getDescriptionId() + ".tooltip").withStyle(ChatFormatting.GRAY));
    }

    /** The same click that the switches of AT/RF make. */
    static void click(Level level, BlockPos pos, boolean on) {
        level.playSound(null, Spot.block(pos), SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.4F, on ? 1.4F : 1.1F);
    }

    /** Switches the red lamp, and tells redstone about it. */
    static void lamp(Level level, BlockPos pos, boolean on) {
        lamp(level, pos, WARNING, on);
    }

    static void lamp(Level level, BlockPos pos, BooleanProperty which, boolean on) {
        final BlockState state = Spot.state(level, pos);
        if (state.getBlock() instanceof WeatherBlock && state.getValue(which) != on) Spot.set(level, pos, state.setValue(which, on), UPDATE_ALL);
    }

    /** 162.400 */
    static String megahertz(int khz) {
        return khz / 1000 + "." + String.format(Locale.ROOT, "%03d", khz % 1000);
    }
}
