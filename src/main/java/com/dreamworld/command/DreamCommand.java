package com.dreamworld.command;

import com.dreamworld.dream.DreamManager;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public final class DreamCommand {
    private DreamCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("dreamworld")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("status").executes(context -> {
                    context.getSource().sendSuccess(() -> Component.literal(DreamManager.statusInfo()), false);
                    return 1;
                }))
                .then(Commands.literal("wake")
                        .executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            if (DreamManager.forceWake(player)) {
                                context.getSource().sendSuccess(() -> Component.literal("已强制唤醒 " + player.getGameProfile().getName()), false);
                                return 1;
                            }
                            context.getSource().sendFailure(Component.literal("该玩家当前不在梦中。"));
                            return 0;
                        })
                        .then(Commands.argument("player", EntityArgument.player()).executes(context -> {
                            ServerPlayer player = EntityArgument.getPlayer(context, "player");
                            if (DreamManager.forceWake(player)) {
                                context.getSource().sendSuccess(() -> Component.literal("已强制唤醒 " + player.getGameProfile().getName()), false);
                                return 1;
                            }
                            context.getSource().sendFailure(Component.literal("该玩家当前不在梦中。"));
                            return 0;
                        })))
                .then(Commands.literal("code").executes(context -> {
                    // Convenience for server operators testing the keypad; never shown to normal players.
                    var session = DreamManager.getActiveSession();
                    if (session == null) {
                        context.getSource().sendFailure(Component.literal("没有活跃的梦。"));
                        return 0;
                    }
                    context.getSource().sendSuccess(() -> Component.literal("本局密码：" + session.codeString()), false);
                    return 1;
                }))
                .then(Commands.literal("selftest").executes(context -> {
                    String result = DreamManager.runSelfTest(context.getSource().getServer());
                    context.getSource().sendSuccess(() -> Component.literal(result), false);
                    return result.startsWith("PASS") ? 1 : 0;
                }))
                .then(Commands.literal("flowtest").executes(context -> {
                    String result = DreamManager.runFlowTest(context.getSource().getServer());
                    context.getSource().sendSuccess(() -> Component.literal(result), false);
                    return result.startsWith("PASS") ? 1 : 0;
                })));
    }
}
