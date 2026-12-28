package com.github.haoling.mcqiosupply;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class Config {
    /** 道具・防具の依頼で、候補のどれを渡すか。 */
    public enum ToolPolicy {
        /** 依頼の条件に合う中で、いちばん良いもの（レベル、次に耐久の高い順）。 */
        BEST,
        /** 依頼の条件に合う中で、いちばん低いもの（レベル、次に耐久の低い順）。 */
        CHEAPEST,
        /** MineColonies の候補の並び順のまま。 */
        LISTED
    }

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.ConfigValue<String> FREQUENCY;
    public static final ModConfigSpec.BooleanValue AUTO_SUPPLY;
    public static final ModConfigSpec.IntValue INTERVAL_SECONDS;
    public static final ModConfigSpec.BooleanValue AUTO_CRAFT;
    public static final ModConfigSpec.IntValue MAX_CRAFT_PER_REQUEST;
    public static final ModConfigSpec.EnumValue<ToolPolicy> TOOL_POLICY;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        FREQUENCY =
                b.comment("供給元の QIO の公開周波数の名前。空だと、何もしない。/qiosupply frequency で一覧から選べる。")
                        .define("frequency", "");
        AUTO_SUPPLY =
                b.comment("true にすると、一定間隔で自動で供給する。false のときは /qiosupply supply だけ。")
                        .define("autoSupply", false);
        INTERVAL_SECONDS =
                b.comment("自動供給の間隔（秒）。").defineInRange("intervalSeconds", 10, 1, 3600);
        AUTO_CRAFT =
                b.comment("true にすると、QIO に無い品物を、QIO の材料から作業台のレシピで作って渡す（1 段階だけ。材料は実際に減る）。")
                        .define("autoCraft", false);
        MAX_CRAFT_PER_REQUEST =
                b.comment("1 つの依頼に対して、1 回に作る最大の個数。")
                        .defineInRange("maxCraftPerRequest", 64, 1, 2048);
        TOOL_POLICY =
                b.comment(
                                "道具と防具の依頼で、条件に合う候補のどれを渡すか（QIO に無ければ作る。作れなければ、次の候補へ）。",
                                "BEST: いちばん良いもの。CHEAPEST: いちばん低いもの。LISTED: MineColonies の並び順。")
                        .defineEnum("toolPolicy", ToolPolicy.BEST);
        SPEC = b.build();
    }

    private Config() {}
}
