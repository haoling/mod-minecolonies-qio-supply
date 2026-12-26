package com.github.haoling.mcqiosupply;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;

@Mod(McQioSupply.MOD_ID)
public class McQioSupply {
    public static final String MOD_ID = "mcqiosupply";

    public McQioSupply(IEventBus modBus) {
        NeoForge.EVENT_BUS.register(RequestCommand.class);
    }
}
