package com.github.haoling.mcqiosupply;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.requestsystem.manager.IRequestManager;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.requestable.IDeliverable;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.api.util.InventoryUtils;
import com.minecolonies.core.colony.buildings.AbstractBuilding;
import com.minecolonies.core.colony.requestsystem.requesters.BuildingBasedRequester;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import mekanism.api.security.SecurityMode;
import mekanism.common.content.qio.QIOFrequency;
import mekanism.common.lib.frequency.FrequencyManager;
import mekanism.common.lib.frequency.FrequencyType;
import net.minecraft.world.item.ItemStack;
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
        SecurityMode mode;
        try {
            mode = SecurityMode.valueOf(Config.SECURITY.get().trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            LOG.warn("security の値が不正: {}", Config.SECURITY.get());
            return null;
        }
        UUID owner = null;
        String ownerText = Config.OWNER_UUID.get();
        if (ownerText != null && !ownerText.isBlank()) {
            try {
                owner = UUID.fromString(ownerText.trim());
            } catch (IllegalArgumentException e) {
                LOG.warn("ownerUuid の値が不正: {}", ownerText);
                return null;
            }
        }
        if (mode != SecurityMode.PUBLIC && owner == null) {
            LOG.warn("PRIVATE / TRUSTED には ownerUuid が必要");
            return null;
        }
        FrequencyManager<QIOFrequency> manager = FrequencyType.QIO.getManager(owner, mode);
        return manager == null ? null : manager.getFrequency(name);
    }

    /** 全コロニーを 1 回走査して、満たせた依頼の数を返す。 */
    public static int supplyAll(List<String> report) {
        QIOFrequency frequency = findFrequency();
        if (frequency == null) {
            report.add("QIO の周波数が見つかりません（設定の frequency / security / ownerUuid を確認）");
            return 0;
        }
        int done = 0;
        for (IColony colony : IColonyManager.getInstance().getAllColonies()) {
            IRequestManager manager = colony.getRequestManager();
            List<IToken<?>> tokens = new ArrayList<>();
            tokens.addAll(manager.getRetryingRequestResolver().getAllAssignedRequests());
            tokens.addAll(manager.getPlayerResolver().getAllAssignedRequests());
            for (IToken<?> token : tokens) {
                try {
                    if (supplyOne(colony, manager, token, frequency, report)) {
                        done++;
                    }
                } catch (RuntimeException e) {
                    LOG.warn("依頼の供給で例外", e);
                }
            }
        }
        return done;
    }

    private static boolean supplyOne(
            IColony colony,
            IRequestManager manager,
            IToken<?> token,
            QIOFrequency frequency,
            List<String> report) {
        IRequest<?> request;
        try {
            request = manager.getRequestForToken(token);
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (request == null || !(request.getRequest() instanceof IDeliverable deliverable)) {
            return false;
        }
        if (!(request.getRequester() instanceof BuildingBasedRequester requester)) {
            return false;
        }
        Optional<?> building = requester.getBuilding(manager, token);
        if (building.isEmpty() || !(building.get() instanceof AbstractBuilding hut)) {
            return false;
        }
        Optional<ICitizenData> citizenData = hut.getCitizenForRequest(token);
        if (citizenData.isEmpty()) {
            return false;
        }
        Optional<AbstractEntityCitizen> citizen = citizenData.get().getEntity();
        if (citizen.isEmpty()) {
            return false; // 住民がいまロードされていない
        }

        int wanted = deliverable.getCount();
        int minimum = Math.max(1, deliverable.getMinimumCount());
        for (ItemStack candidate : request.getDisplayStacks()) {
            if (candidate.isEmpty() || !deliverable.matches(candidate)) {
                continue;
            }
            long stored = frequency.getStored(candidate);
            if (stored < minimum) {
                continue;
            }
            int target = (int) Math.min(wanted, stored);
            int delivered = 0;
            while (delivered < target) {
                int chunk = Math.min(target - delivered, candidate.getMaxStackSize());
                ItemStack taken = frequency.removeItem(candidate, chunk);
                if (taken.isEmpty()) {
                    break;
                }
                ItemStack rest =
                        InventoryUtils.addItemStackToItemHandlerWithResult(
                                citizen.get().getInventoryCitizen(), taken);
                int put = taken.getCount() - (rest == null ? 0 : rest.getCount());
                delivered += put;
                if (rest != null && !rest.isEmpty()) {
                    frequency.addItem(rest); // 入りきらない分は QIO に戻す
                    break;
                }
            }
            if (delivered >= minimum) {
                manager.overruleRequest(token, candidate.copyWithCount(delivered));
                report.add(
                        citizenData.get().getName() + " に "
                                + candidate.getHoverName().getString() + " ×" + delivered
                                + " を渡した");
                LOG.info(
                        "supplied {} x{} to {} (colony {})",
                        candidate.getHoverName().getString(),
                        delivered,
                        citizenData.get().getName(),
                        colony.getName());
                return true;
            }
        }
        return false;
    }
}
