package com.github.haoling.mcqiosupply;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.requestsystem.manager.IRequestManager;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import mekanism.common.content.qio.QIOFrequency;
import mekanism.common.lib.frequency.FrequencyType;
import net.minecraft.network.chat.ClickEvent;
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
                                // requests は、誰でも実行できる（見るだけ）。supply と frequency は、オペレーターだけ。
                                .then(Commands.literal("requests").executes(RequestCommand::list))
                                .then(
                                        Commands.literal("supply")
                                                .requires(s -> s.hasPermission(2))
                                                .executes(RequestCommand::supply))
                                .then(
                                        Commands.literal("frequency")
                                                .requires(s -> s.hasPermission(2))
                                                .executes(RequestCommand::listFrequencies)
                                                .then(
                                                        Commands.argument(
                                                                        "name",
                                                                        com.mojang.brigadier.arguments.StringArgumentType
                                                                                .greedyString())
                                                                .executes(RequestCommand::setFrequency))));
    }

    /** 公開の QIO 周波数を一覧にして、クリックで選べるようにする。 */
    private static int listFrequencies(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        String current = Config.FREQUENCY.get();
        int n = 0;
        for (QIOFrequency f :
                FrequencyType.QIO.getManagerWrapper().getPublicManager().getFrequencies()) {
            n++;
            String name = String.valueOf(f.getName());
            boolean selected = name.equals(current);
            Component line =
                    Component.literal((selected ? "★ " : "  ") + name + "  (アイテム "
                                    + f.getTotalItemCount() + " 個)  ")
                            .append(
                                    Component.literal("[選ぶ]")
                                            .withStyle(
                                                    s ->
                                                            s.withClickEvent(
                                                                    new ClickEvent(
                                                                            ClickEvent.Action.RUN_COMMAND,
                                                                            "/qiosupply frequency " + name))));
            src.sendSuccess(() -> line, false);
        }
        final int count = n;
        src.sendSuccess(
                () -> Component.literal("公開の QIO 周波数: " + count + " 件。今の設定: " + (current.isBlank() ? "（未設定）" : current)),
                false);
        return n;
    }

    private static int setFrequency(CommandContext<CommandSourceStack> ctx) {
        String name = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "name").trim();
        Config.FREQUENCY.set(name);
        Config.SPEC.save();
        ctx.getSource()
                .sendSuccess(() -> Component.literal("供給元の周波数を「" + name + "」にしました"), true);
        return 1;
    }

    private static int supply(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        java.util.List<Component> report = new java.util.ArrayList<>();
        int done = Supplier.supplyAll(report);
        for (Component line : report) {
            src.sendSuccess(() -> line, false);
        }
        src.sendSuccess(() -> Component.literal("満たした依頼: " + done + " 件"), false);
        return done;
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        int total = 0;
        final QIOFrequency freq = Supplier.findFrequency();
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
                net.minecraft.network.chat.MutableComponent items = Component.empty();
                boolean firstItem = true;
                for (ItemStack stack : request.getDisplayStacks()) {
                    if (!firstItem) {
                        items.append(", ");
                    }
                    firstItem = false;
                    items.append(stack.getHoverName());
                }
                final Component who = request.getRequester().getRequesterDisplayName(manager, request);
                final Component line =
                        Component.literal("  ")
                                .append(request.getShortDisplayString())
                                .append(" [")
                                .append(items)
                                .append("] → ");
                final String diag = Supplier.diagnose(request, freq);
                final net.minecraft.ChatFormatting color =
                        diag.contains("QIO にある")
                                ? net.minecraft.ChatFormatting.GREEN
                                : diag.contains("作る")
                                        ? net.minecraft.ChatFormatting.YELLOW
                                        : diag.contains("手動")
                                                ? net.minecraft.ChatFormatting.GRAY
                                                : net.minecraft.ChatFormatting.RED;
                src.sendSuccess(
                        () ->
                                Component.empty()
                                        .append(who)
                                        .append(line)
                                        .append(Component.literal(diag).withStyle(color)),
                        false);
            }
        }
        final int count = total;
        src.sendSuccess(() -> Component.literal("未解決の依頼（再試行中とプレイヤー待ち）: " + count + " 件"), false);
        return count;
    }
}
