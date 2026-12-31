package kompsos.atrfweather;

import kompsos.atrf.block.PlacedItem;
import kompsos.atrf.api.ComputerAddon;
import kompsos.atrf.api.SoftwareDisc;
import kompsos.atrf.api.UsbDevice;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

/** Connects ProtoManly's Weather to AT/RF. */
@Mod(AtrfWeather.ID)
public final class AtrfWeather {
    public static final String ID = "atrf_weather";

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);

    private static BlockBehaviour.Properties metal() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1.5f).sound(SoundType.METAL).noOcclusion();
    }

    private static DeferredItem<BlockItem> placed(DeferredBlock<?> block) {
        return ITEMS.registerItem(block.getId().getPath(), p -> new PlacedItem(block.get(), p), new Item.Properties());
    }

    public static final DeferredBlock<TransmitterBlock> TRANSMITTER = BLOCKS.registerBlock("crownstone_fm100", TransmitterBlock::new, metal());
    public static final DeferredBlock<ReceiverBlock> RECEIVER = BLOCKS.registerBlock("midlandia_wr120", ReceiverBlock::new, metal());
    public static final DeferredItem<BlockItem> TRANSMITTER_ITEM = placed(TRANSMITTER), RECEIVER_ITEM = placed(RECEIVER);
    public static final DeferredItem<SoftwareDisc> SUITE = ITEMS.registerItem("weather_suite", p -> new SoftwareDisc(p, Suite.files()));
    /** A small radar and weather station for the USB socket. A laptop runs half as long with it. */
    public static final DeferredItem<UsbDevice> STICK = ITEMS.registerItem("davistone_stormstick", p -> new UsbDevice(p, "Davistone StormStick", 100));
    public static final Supplier<BlockEntityType<TransmitterBlockEntity>> TRANSMITTER_ENTITY = BLOCK_ENTITIES.register("transmitter",
            () -> BlockEntityType.Builder.of(TransmitterBlockEntity::new, TRANSMITTER.get()).build(null));
    public static final Supplier<BlockEntityType<ReceiverBlockEntity>> RECEIVER_ENTITY = BLOCK_ENTITIES.register("receiver",
            () -> BlockEntityType.Builder.of(ReceiverBlockEntity::new, RECEIVER.get()).build(null));
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.atrf_weather"))
            .icon(() -> RECEIVER_ITEM.get().getDefaultInstance())
            .displayItems((parameters, output) -> {
                output.accept(TRANSMITTER_ITEM);
                output.accept(RECEIVER_ITEM);
                output.accept(STICK);
                output.accept(SUITE);
            }).build());

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }

    public AtrfWeather(IEventBus bus, ModContainer mod) {
        mod.registerConfig(ModConfig.Type.SERVER, ChunkKeeper.CONFIG);
        bus.addListener((RegisterTicketControllersEvent event) -> event.register(ChunkKeeper.TICKETS));
        NeoForge.EVENT_BUS.addListener(ChunkKeeper::onTick);
        NeoForge.EVENT_BUS.addListener(ChunkKeeper::onServerStopped);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        TABS.register(bus);
        ComputerAddon.ALL.add(WeatherDevice::new);
        NeoForge.EVENT_BUS.addListener(Site::onRightClick);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> {
            Site.tickAll();
            Lightning.tick();
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            Site.forget();
            Lightning.forget();
        });
        if (Boolean.getBoolean("atrfweather.check")) Check.start(bus);
        if (Boolean.getBoolean("atrfweather.loadedCheck")) LoadedCheck.start(bus);
    }
}
