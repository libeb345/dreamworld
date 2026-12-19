package com.dreamworld.event;

import com.dreamworld.DreamWorld;
import com.dreamworld.command.DreamCommand;
import com.dreamworld.dream.DreamManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = DreamWorld.MODID)
public final class DreamEvents {
    private DreamEvents() {}

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        DreamManager.tick(event.getServer());
    }

    /**
     * Dream entry: right-clicking a bed while holding the Dream Ready effect directly starts the
     * dream instead of going through vanilla sleep.
     *
     * This deliberately bypasses vanilla sleep rules (daytime, nearby monsters) and any other mod's
     * sleep handling, and avoids the fragile "fall asleep -> get woken -> enter dream next tick"
     * pipeline. Without Dream Ready the click is left completely untouched, so normal beds work.
     */
    @SubscribeEvent(priority = EventPriority.HIGH, receiveCanceled = true)
    public static void onRightClickBed(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        BlockPos pos = event.getPos();
        // Closed dream gates are clickable: the quiet gate explains itself, the exit gate opens the
        // password prompt even if the player clicks the iron door instead of the small keypad block.
        if (DreamManager.onDreamGateClicked(player, pos)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.CONSUME);
            return;
        }
        BlockState state = event.getLevel().getBlockState(pos);
        if (!(state.getBlock() instanceof BedBlock)) {
            return;
        }
        if (DreamManager.tryStartDreamFromBed(player, pos)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.CONSUME);
        }
    }

    @SubscribeEvent
    public static void onServerChat(ServerChatEvent event) {
        if (DreamManager.handleChat(event.getPlayer(), event.getRawText())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            DreamManager.onPlayerLogout(player);
        }
    }

    /** Intercepts lethal damage inside the dream: instead of dying, the player wakes up with nothing. */
    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && DreamManager.sessionForPlayer(player) != null) {
            if (DreamManager.onLethalDamage(player, event.getAmount())) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        DreamManager.onServerStopping(event.getServer());
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        DreamCommand.register(event.getDispatcher());
    }
}
