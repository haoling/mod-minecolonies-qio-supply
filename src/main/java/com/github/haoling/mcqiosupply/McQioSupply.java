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

    private static int ticks = 0;

    public McQioSupply(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, Config.SPEC);
        NeoForge.EVENT_BUS.register(RequestCommand.class);
        NeoForge.EVENT_BUS.register(McQioSupply.class);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (!Config.AUTO_SUPPLY.get()) {
            return;
        }
        if (++ticks < Config.INTERVAL_SECONDS.get() * 20) {
            return;
        }
        ticks = 0;
        Supplier.supplyAll(new ArrayList<>(), true);
    }
}
