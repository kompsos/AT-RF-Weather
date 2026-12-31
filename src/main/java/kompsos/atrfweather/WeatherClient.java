package kompsos.atrfweather;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.protomanly.pmweather.block.entity.ModBlockEntities;
import dev.protomanly.pmweather.block.entity.RadarBlockEntity;
import dev.protomanly.pmweather.render.RadarRenderer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Writes on the display of the receiver, and keeps radars dark that a computer runs. */
@EventBusSubscriber(modid = AtrfWeather.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
final class WeatherClient {
    /** Letters that fit on the second line. Longer text runs through. */
    private static final int WIDE = 15;

    @SubscribeEvent
    static void setup(FMLClientSetupEvent event) {
        if (ModList.get().isLoaded("ponder")) event.enqueueWork(WeatherPonder::register);
    }

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(AtrfWeather.RECEIVER_ENTITY.get(), Display::new);
        event.registerBlockEntityRenderer(ModBlockEntities.RADAR_BE.get(), Radar::new); // This mod loads after the other one, so this one counts.
    }

    /** The radar of ProtoManly's Weather as it is, but without its picture while a computer shows that. */
    private static final class Radar extends RadarRenderer<RadarBlockEntity> {
        Radar(BlockEntityRendererProvider.Context context) {
            super(context);
        }

        @Override
        public void render(RadarBlockEntity radar, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
            if (radar.getLevel() == null || !Site.plugged(radar.getLevel(), radar.getBlockPos())) super.render(radar, partial, pose, buffers, light, overlay);
        }
    }

    private static final class Display implements BlockEntityRenderer<ReceiverBlockEntity> {
        private final Font font;

        Display(BlockEntityRendererProvider.Context context) {
            font = context.getFont();
        }

        @Override
        public void render(ReceiverBlockEntity radio, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
            final String[] lines = radio.display().split("\n", 2);
            if (lines.length < 2) return;
            String text = lines[1];
            if (text.length() > WIDE) {
                final String loop = text + "   ";
                final int at = (int) (radio.getLevel().getGameTime() / 3 % loop.length());
                text = (loop + loop).substring(at, at + WIDE);
            }
            pose.pushPose();
            pose.translate(0.5, 0, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(-radio.getBlockState().getValue(WeatherBlock.FACING).toYRot() + 180));
            // The glass is from 9 to 3.5, seen from the front, and from 5.1 down to 2.6. The front is at 5. The text starts at 8.7.
            pose.translate(0.7 / 16, 4.65 / 16, -3.03 / 16);
            pose.mulPose(Axis.YP.rotationDegrees(180));
            final float size = 0.0033f;
            pose.scale(size, -size, size);
            font.drawInBatch(lines[0] + " MHz", 0, 0, 0xFF1B2A16, false, pose.last().pose(), buffers, Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT);
            font.drawInBatch(text, 0, 14, 0xFF1B2A16, false, pose.last().pose(), buffers, Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
    }
}
