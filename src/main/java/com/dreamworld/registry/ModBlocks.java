package com.dreamworld.registry;

import com.dreamworld.DreamWorld;
import com.dreamworld.block.DreamDeviceBlock;
import com.dreamworld.block.SignalLampBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    private ModBlocks() {}

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(net.minecraft.core.registries.Registries.BLOCK, DreamWorld.MODID);

    private static BlockBehaviour.Properties deviceProps(MapColor color, SoundType sound, int light) {
        // Indestructible: these devices only exist inside the dream and must not drop items.
        // A small light emission makes interactive devices findable in the dark control room / tunnel.
        return BlockBehaviour.Properties.of()
                .mapColor(color)
                .strength(-1.0F, 3600000.0F)
                .sound(sound)
                .lightLevel((BlockState state) -> light)
                .noLootTable();
    }

    public static final DeferredHolder<Block, DreamDeviceBlock> KEYPAD = BLOCKS.register("keypad",
            () -> new DreamDeviceBlock(DreamDeviceBlock.Kind.KEYPAD, deviceProps(MapColor.COLOR_BLACK, SoundType.METAL, 10)));

    public static final DeferredHolder<Block, DreamDeviceBlock> LIGHT_SWITCH = BLOCKS.register("light_switch",
            () -> new DreamDeviceBlock(DreamDeviceBlock.Kind.LIGHT_SWITCH, deviceProps(MapColor.COLOR_YELLOW, SoundType.METAL, 8)));

    public static final DeferredHolder<Block, DreamDeviceBlock> RECORDER = BLOCKS.register("recorder",
            () -> new DreamDeviceBlock(DreamDeviceBlock.Kind.RECORDER, deviceProps(MapColor.COLOR_GRAY, SoundType.METAL, 6)));

    public static final DeferredHolder<Block, DreamDeviceBlock> MEDICAL_RECORD = BLOCKS.register("medical_record",
            () -> new DreamDeviceBlock(DreamDeviceBlock.Kind.MEDICAL_RECORD, deviceProps(MapColor.SNOW, SoundType.WOOL, 6)));

    public static final DeferredHolder<Block, DreamDeviceBlock> CLAW_MARKS = BLOCKS.register("claw_marks",
            () -> new DreamDeviceBlock(DreamDeviceBlock.Kind.CLAW_MARKS, deviceProps(MapColor.COLOR_BLACK, SoundType.STONE, 6)));

    /** Rusted mirror: shifts the station between the surface world and the otherworld. */
    public static final DeferredHolder<Block, DreamDeviceBlock> MIRROR = BLOCKS.register("mirror",
            () -> new DreamDeviceBlock(DreamDeviceBlock.Kind.MIRROR, deviceProps(MapColor.COLOR_RED, SoundType.GLASS, 7)));

    /** Otherworld fuse box: holds the rusty fuse needed by the lighting breaker. */
    public static final DeferredHolder<Block, DreamDeviceBlock> FUSE_BOX = BLOCKS.register("fuse_box",
            () -> new DreamDeviceBlock(DreamDeviceBlock.Kind.FUSE_BOX, deviceProps(MapColor.METAL, SoundType.METAL, 6)));

    public static final DeferredHolder<Block, SignalLampBlock> SIGNAL_LAMP = BLOCKS.register("signal_lamp",
            () -> new SignalLampBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(-1.0F, 3600000.0F)
                    .sound(SoundType.GLASS)
                    .noLootTable()
                    .lightLevel((BlockState state) -> state.getValue(SignalLampBlock.SIGNAL) == 0 ? 0 : 15)));
}
