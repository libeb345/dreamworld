package com.dreamworld.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * Platform signal lamp. signal=0 off, 1 red, 2 yellow, 3 green.
 */
public class SignalLampBlock extends Block {
    public static final IntegerProperty SIGNAL = IntegerProperty.create("signal", 0, 3);

    public SignalLampBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(SIGNAL, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SIGNAL);
    }
}
