package com.github.haoling.mcqiosupply;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.requestsystem.manager.IRequestManager;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.requestable.IDeliverable;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.api.util.IItemHandlerCapProvider;
import com.minecolonies.core.colony.buildings.AbstractBuilding;
import com.minecolonies.core.colony.requestsystem.requesters.BuildingBasedRequester;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import mekanism.common.content.qio.QIOFrequency;
import mekanism.common.lib.frequency.FrequencyManager;
import mekanism.common.lib.frequency.FrequencyType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** 未解決の依頼を、QIO の在庫から満たす。MineColonies の「住民にアイテムを渡す」操作と同じ流れ。 */
public final class Supplier {
    private static final Logger LOG = LogManager.getLogger("mcqiosupply");

    private Supplier() {}

    /** 設定の周波数を探す。見つからなければ null。 */
    public static QIOFrequency findFrequency() {
        String name = Config.FREQUENCY.get();
        if (name == null || name.isBlank()) {
            return null;
        }
        FrequencyManager<QIOFrequency> manager = FrequencyType.QIO.getManagerWrapper().getPublicManager();
        return manager == null ? null : manager.getFrequency(name);
    }

    /** 全コロニーを 1 回走査して、満たせた依頼の数を返す。 */
    public static int supplyAll(List<Component> report) {
        return supplyAll(report, false);
    }

    /** notifyOwners が true なら、渡した・作った知らせを、各コロニーのオーナーと役員に送る（見送りは送らない）。 */
    public static int supplyAll(List<Component> report, boolean notifyOwners) {
        QIOFrequency frequency = findFrequency();
        if (frequency == null) {
            report.add(Component.literal("QIO の周波数が見つかりません（/qiosupply frequency で選んでください）"));
            return 0;
        }
        int done = 0;
        for (IColony colony : IColonyManager.getInstance().getAllColonies()) {
            IRequestManager manager = colony.getRequestManager();
            List<IToken<?>> tokens = new ArrayList<>();
            tokens.addAll(manager.getRetryingRequestResolver().getAllAssignedRequests());
            tokens.addAll(manager.getPlayerResolver().getAllAssignedRequests());
            List<Component> mine = new ArrayList<>();
            for (IToken<?> token : tokens) {
                try {
                    if (supplyOne(colony, manager, token, frequency, mine)) {
                        done++;
                    }
                } catch (RuntimeException e) {
                    LOG.warn("依頼の供給で例外", e);
                }
            }
            report.addAll(mine);
            if (notifyOwners) {
                for (Component line : mine) {
                    if (line.getString().startsWith("[見送り]")) {
                        continue;
                    }
                    for (net.minecraft.world.entity.player.Player player :
                            colony.getMessagePlayerEntities()) {
                        player.sendSystemMessage(line);
                    }
                }
            }
        }
        return done;
    }

    /** /qiosupply requests 用に、この依頼が自動で満たせそうかを、短い文で返す（何も変えない）。 */
    public static String diagnose(IRequest<?> request, QIOFrequency frequency) {
        if (!(request.getRequest() instanceof IDeliverable deliverable)) {
            return "手動（アイテムの依頼ではない）";
        }
        String kind =
                request.getRequest() instanceof com.minecolonies.api.colony.requestsystem.requestable.Tool
                        ? "道具: "
                        : "";
        if (frequency == null) {
            return kind + "周波数が未設定";
        }
        for (ItemStack candidate : request.getDisplayStacks()) {
            if (!deliverable.matches(candidate)) {
                continue;
            }
            if (frequency.getStored(candidate) >= deliverable.getMinimumCount()) {
                return kind + "QIO にある";
            }
        }
        return kind
                + (Config.AUTO_CRAFT.get() ? "QIO に無い（材料があれば作る）" : "QIO に無い");
    }

    /** 試す順に並べた候補。道具と防具だけ、設定 toolPolicy の順に並べ替える。 */
    private static List<ItemStack> candidates(IRequest<?> request) {
        List<ItemStack> stacks = request.getDisplayStacks();
        Config.ToolPolicy policy = Config.TOOL_POLICY.get();
        if (policy == Config.ToolPolicy.LISTED
                || !(request.getRequest()
                        instanceof com.minecolonies.api.colony.requestsystem.requestable.Tool tool)) {
            return stacks;
        }
        java.util.Comparator<ItemStack> order =
                java.util.Comparator.<ItemStack>comparingInt(s -> tool.getEquipmentType().getMiningLevel(s))
                        .thenComparingInt(ItemStack::getMaxDamage);
        if (policy == Config.ToolPolicy.BEST) {
            order = order.reversed();
        }
        // 耐久の無いもの（電気で動く道具など）は、作った直後に使えないことがあるので、最後に回す。
        List<ItemStack> sorted = new java.util.ArrayList<>(stacks);
        sorted.sort(
                java.util.Comparator.<ItemStack, Boolean>comparing(s -> !s.isDamageableItem())
                        .thenComparing(order));
        return sorted;
    }

    private static boolean supplyOne(
            IColony colony,
            IRequestManager manager,
            IToken<?> token,
            QIOFrequency frequency,
            List<Component> report) {
        IRequest<?> request;
        try {
            request = manager.getRequestForToken(token);
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (request == null) {
            return false;
        }
        final Component label = request.getShortDisplayString();
        if (!(request.getRequest() instanceof IDeliverable deliverable)) {
            report.add(Component.literal("[見送り] ").append(label).append(" : アイテムの依頼ではない"));
            return false;
        }
        if (!(request.getRequester() instanceof BuildingBasedRequester requester)) {
            report.add(Component.literal("[見送り] ").append(label).append(" : 依頼元が建物ではない"));
            return false;
        }
        Optional<?> building = requester.getBuilding(manager, token);
        if (building.isEmpty() || !(building.get() instanceof AbstractBuilding hut)) {
            report.add(Component.literal("[見送り] ").append(label).append(" : 建物が取れない"));
            return false;
        }
        Optional<ICitizenData> citizenData = hut.getCitizenForRequest(token);
        // 住民の依頼は住民の持ち物へ、建物の依頼は建物のチェストへ渡す。
        IItemHandler target = null;
        String targetName;
        Component targetLabel;
        if (citizenData.isPresent()) {
            Optional<AbstractEntityCitizen> citizen = citizenData.get().getEntity();
            if (citizen.isEmpty()) {
                report.add(Component.literal("[見送り] ").append(label).append(" : 住民がロードされていない"));
                return false;
            }
            target = citizen.get().getInventoryCitizen();
            targetName = citizenData.get().getName();
            targetLabel = Component.literal(targetName);
        } else {
            if (hut.getTileEntity() == null) {
                report.add(Component.literal("[見送り] ").append(label).append(" : 建物のチェストが取れない"));
                return false;
            }
            targetName = hut.getBuildingDisplayName();
            targetLabel = Component.translatable(targetName);
        }

        int wanted = deliverable.getCount();
        if (wanted <= 0) {
            report.add(Component.literal("[見送り] ").append(label).append(" : 依頼の個数が 0 以下（" + wanted + "）"));
            return false;
        }
        int minimum = Math.max(1, deliverable.getMinimumCount());
        boolean anyStocked = false;
        StringBuilder dbg = new StringBuilder();
        int dbgCount = 0;
        for (ItemStack candidate : candidates(request)) {
            boolean matched = !candidate.isEmpty() && deliverable.matches(candidate);
            if (dbgCount++ < 4) {
                dbg.append(dbg.length() == 0 ? "" : ", ")
                        .append(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(candidate.getItem()))
                        .append(matched ? "=" + frequency.getStored(candidate) : "=不一致");
            }
            if (!matched) {
                continue;
            }
            long stored = frequency.getStored(candidate);
            if (stored < Math.min(wanted, minimum) || stored < minimum) {
                if (Config.AUTO_CRAFT.get()) {
                    int want = Math.min(wanted, Config.MAX_CRAFT_PER_REQUEST.get());
                    int made =
                            Crafter.craftInto(
                                    frequency, colony.getWorld(), candidate, (int) (want - stored));
                    if (made > 0) {
                        report.add(
                                Component.literal("[クラフト] ")
                                        .append(candidate.getHoverName())
                                        .append(" ×" + made + " を QIO の材料から作った"));
                        stored = frequency.getStored(candidate);
                    }
                }
            }
            if (stored < minimum) {
                continue;
            }
            anyStocked = true;
            int amount = (int) Math.min(wanted, stored);
            int delivered = 0;
            while (delivered < amount) {
                int chunk = Math.min(amount - delivered, candidate.getMaxStackSize());
                ItemStack taken = frequency.removeItem(candidate, chunk);
                if (taken.isEmpty()) {
                    break;
                }
                ItemStack rest =
                        target != null
                                ? insertInto(target, taken)
                                : insertInto(IItemHandlerCapProvider.wrap(hut.getTileEntity()), taken);
                int put = taken.getCount() - (rest == null ? 0 : rest.getCount());
                delivered += put;
                if (rest != null && !rest.isEmpty()) {
                    frequency.addItem(rest); // 入りきらない分は QIO に戻す
                    break;
                }
            }
            LOG.info(
                    "QIO から {} ×{} を取り出して {} に入れた（依頼: {}）",
                    candidate.getHoverName().getString(),
                    delivered,
                    targetName,
                    label.getString());
            if (delivered >= minimum) {
                // 建物に入れた時点で、MineColonies が自分で依頼を完了にすることがある。
                // その場合 overruleRequest は例外になるが、アイテムはすでに渡せているので、成功として数える。
                try {
                    manager.overruleRequest(token, candidate.copyWithCount(delivered));
                } catch (IllegalArgumentException e) {
                    LOG.info("依頼はすでに完了していた: {}", label.getString());
                }
                report.add(
                        Component.empty()
                                .append(targetLabel)
                                .append(" に ")
                                .append(candidate.getHoverName())
                                .append(" ×" + delivered + " を渡した"));
                LOG.info(
                        "supplied {} x{} to {} (colony {})",
                        candidate.getHoverName().getString(),
                        delivered,
                        targetName,
                        colony.getName());
                return true;
            }
        }
        if (!anyStocked) {
            report.add(Component.literal("[見送り] ").append(label).append(" : QIO に在庫がない（または最小数に足りない）［候補: " + dbg + "、最小 " + minimum + "］"));
        } else {
            report.add(Component.literal("[見送り] ").append(label).append(" : 取り出せたが、渡せなかった"));
        }
        return false;
    }

    /**
     * IItemHandler に入るだけ入れて、入りきらなかった残りを返す。
     * MineColonies の InventoryUtils は版によって無くなる（1.1.1457 で消えた）ので、使わない。
     */
    private static ItemStack insertInto(net.neoforged.neoforge.items.IItemHandler handler, ItemStack stack) {
        ItemStack rest = stack;
        for (int slot = 0; slot < handler.getSlots() && !rest.isEmpty(); slot++) {
            rest = handler.insertItem(slot, rest, false);
        }
        return rest;
    }

    /** 小屋など、向きごとに別の IItemHandler を持つものへ入れる。向きなしを先にし、同じものは重ねて試さない。 */
    private static ItemStack insertInto(IItemHandlerCapProvider provider, ItemStack stack) {
        java.util.Set<net.neoforged.neoforge.items.IItemHandler> handlers = new java.util.LinkedHashSet<>();
        net.neoforged.neoforge.items.IItemHandler any = provider.getItemHandlerCap();
        if (any != null) {
            handlers.add(any);
        }
        for (net.minecraft.core.Direction side : net.minecraft.core.Direction.values()) {
            net.neoforged.neoforge.items.IItemHandler h = provider.getItemHandlerCap(side);
            if (h != null) {
                handlers.add(h);
            }
        }
        ItemStack rest = stack;
        for (net.neoforged.neoforge.items.IItemHandler h : handlers) {
            if (rest.isEmpty()) {
                break;
            }
            rest = insertInto(h, rest);
        }
        return rest;
    }
}
