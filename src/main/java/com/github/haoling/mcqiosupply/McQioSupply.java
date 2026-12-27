package com.github.haoling.mcqiosupply;

import java.util.ArrayList;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod(McQioSupply.MOD_ID)
public class McQioSupply {
    public static final String MOD_ID = "mcqiosupply";

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(MOD_ID);
    /** 自動供給が続けて失敗できる回数。超えたら、サーバーを守るため、次の起動まで自動供給を止める。 */
    private static final int MAX_FAILURES = 3;

    private static int ticks = 0;
    private static int failures = 0;
    private static boolean disabled = false;

    public McQioSupply(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, Config.SPEC);
        NeoForge.EVENT_BUS.register(RequestCommand.class);
        NeoForge.EVENT_BUS.register(McQioSupply.class);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (disabled || !Config.AUTO_SUPPLY.get()) {
            return;
        }
        if (++ticks < Config.INTERVAL_SECONDS.get() * 20) {
            return;
        }
        ticks = 0;
        // 自動供給の失敗で、サーバー全体が落ちないようにする（MineColonies の版が違うと NoSuchMethodError になりうる）。
        try {
            Supplier.supplyAll(new ArrayList<>(), true);
            failures = 0;
        } catch (Throwable t) {
            failures++;
            LOG.error("自動供給に失敗した（{} / {} 回目）", failures, MAX_FAILURES, t);
            if (failures >= MAX_FAILURES) {
                disabled = true;
                LOG.error("自動供給を、次にサーバーを起動するまで止める");
            }
        }
    }
}
