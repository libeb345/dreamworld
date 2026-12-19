package com.dreamworld.block;

import com.dreamworld.dream.DreamManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Indestructible dream devices that are only meaningful inside the ephemeral dream level.
 * Using one outside a dream simply prints a hint.
 */
public class DreamDeviceBlock extends Block {
    public enum Kind {
        KEYPAD, LIGHT_SWITCH, RECORDER, MEDICAL_RECORD, CLAW_MARKS, MIRROR, FUSE_BOX
    }

    private final Kind kind;

    public DreamDeviceBlock(Kind kind, Properties properties) {
        super(properties);
        this.kind = kind;
    }

    public Kind getKind() {
        return this.kind;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            switch (this.kind) {
                case KEYPAD -> DreamManager.onKeypadUsed(serverPlayer);
                case LIGHT_SWITCH -> DreamManager.onLightSwitchUsed(serverPlayer);
                case RECORDER -> DreamManager.onRecorderUsed(serverPlayer);
                case MEDICAL_RECORD -> DreamManager.onMedicalRecordUsed(serverPlayer);
                case CLAW_MARKS -> DreamManager.onClawMarksUsed(serverPlayer);
                case MIRROR -> DreamManager.onMirrorUsed(serverPlayer);
                case FUSE_BOX -> DreamManager.onFuseBoxUsed(serverPlayer);
            }
        }
        return InteractionResult.CONSUME;
    }
}
