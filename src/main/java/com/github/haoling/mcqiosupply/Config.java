package com.github.haoling.mcqiosupply;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class Config {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.ConfigValue<String> FREQUENCY;
    public static final ModConfigSpec.ConfigValue<String> SECURITY;
    public static final ModConfigSpec.ConfigValue<String> OWNER_UUID;
    public static final ModConfigSpec.BooleanValue AUTO_SUPPLY;
    public static final ModConfigSpec.IntValue INTERVAL_SECONDS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        FREQUENCY =
                b.comment("供給元の QIO の周波数の名前。空だと、何もしない。")
                        .define("frequency", "");
        SECURITY =
                b.comment("周波数の公開範囲: PUBLIC / PRIVATE / TRUSTED")
                        .define("security", "PUBLIC");
        OWNER_UUID =
                b.comment("PRIVATE / TRUSTED のとき、周波数の持ち主のプレイヤーの UUID。")
                        .define("ownerUuid", "");
        AUTO_SUPPLY =
                b.comment("true にすると、一定間隔で自動で供給する。false のときは /qiosupply supply だけ。")
                        .define("autoSupply", false);
        INTERVAL_SECONDS =
                b.comment("自動供給の間隔（秒）。").defineInRange("intervalSeconds", 10, 1, 3600);
        SPEC = b.build();
    }

    private Config() {}
}
