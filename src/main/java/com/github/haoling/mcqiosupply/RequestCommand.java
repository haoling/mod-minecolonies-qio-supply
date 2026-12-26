package com.github.haoling.mcqiosupply;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.requestsystem.manager.IRequestManager;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * 第一版: 「再試行中」と「プレイヤー待ち」になっている MineColonies の依頼を、チャットに一覧で出す。
 * 使い方: /qiosupply requests
 */
public final class RequestCommand {
    private RequestCommand() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher()
                .register(
                        Commands.literal("qiosupply")
                                .requires(s -> s.hasPermission(2))
                                .then(Commands.literal("requests").executes(RequestCommand::list))
                                .then(Commands.literal("supply").executes(RequestCommand::supply)));
    }

    private static int supply(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        java.util.List<String> report = new java.util.ArrayList<>();
        int done = Supplier.supplyAll(report);
        for (String line : report) {
            src.sendSuccess(() -> Component.literal(line), false);
        }
        src.sendSuccess(() -> Component.literal("満たした依頼: " + done + " 件"), false);
        return done;
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        int total = 0;
        for (IColony colony : IColonyManager.getInstance().getColonies(src.getLevel())) {
            IRequestManager manager = colony.getRequestManager();
            src.sendSuccess(
                    () -> Component.literal("コロニー: " + colony.getName()), false);
            java.util.List<IToken<?>> tokens = new java.util.ArrayList<>();
            // 新しい依頼は、まず「再試行」の解決役が約3分ほど持ち、そのあとプレイヤー待ちに回る。両方を出す。
            tokens.addAll(manager.getRetryingRequestResolver().getAllAssignedRequests());
            tokens.addAll(manager.getPlayerResolver().getAllAssignedRequests());
            for (IToken<?> token : tokens) {
                IRequest<?> request;
                try {
                    request = manager.getRequestForToken(token);
                } catch (IllegalArgumentException e) {
                    continue;
                }
                if (request == null) {
                    continue;
                }
                total++;
                StringBuilder items = new StringBuilder();
                for (ItemStack stack : request.getDisplayStacks()) {
                    if (items.length() > 0) {
                        items.append(", ");
                    }
                    items.append(stack.getHoverName().getString());
                }
                final Component who = request.getRequester().getRequesterDisplayName(manager, request);
                final String line =
                        "  " + request.getShortDisplayString().getString() + " [" + items + "]";
                src.sendSuccess(() -> Component.empty().append(who).append(line), false);
            }
        }
        final int count = total;
        src.sendSuccess(() -> Component.literal("未解決の依頼（再試行中とプレイヤー待ち）: " + count + " 件"), false);
        return count;
    }
}
