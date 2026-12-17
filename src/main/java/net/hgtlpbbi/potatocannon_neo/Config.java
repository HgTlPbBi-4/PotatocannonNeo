package net.hgtlpbbi.potatocannon_neo;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * 本模组唯一的配置。所有选项都只在服务端逻辑里用，COMMON 类型即可。
 * <p>
 * 监听器不挂在 {@code @EventBusSubscriber} 上，而是在 {@link Potatocannon_neo} 构造里
 * 显式注册到 mod 总线：{@code @EventBusSubscriber#bus()} 在 NeoForge 21.1 已标记为待删除。
 */
public class Config {

    public enum DivisionMode {
        /** 护甲减免之后再除：三颗全中的最终掉血与"一发满伤"完全相同。 */
        AFTER_ARMOR,
        /** 护甲减免之前就除：每颗各自吃一遍护甲，更像真实散弹，但护甲收益更高。 */
        BEFORE_ARMOR
    }

    /** split 弹丸横向散布的形状。原版 Create 是等角度的正多边形环。 */
    public enum SpreadMode {
        /** 完全保持 Create 原版：角度等分、半径固定，就是那个环。 */
        KEEP,
        /** 角度全随机、半径固定 0.1：环被打散成云，圆心依旧是空的。 */
        RANDOM_ANGLE,
        /** 角度与半径都随机（半径按 sqrt 取样，面积均匀）：实心圆盘。 */
        RANDOM_DISC
    }

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    private static final ModConfigSpec.BooleanValue ENABLED = BUILDER
        .comment("总开关。关闭后本模组完全不介入任何伤害计算。")
        .define("enabled", true);

    private static final ModConfigSpec.EnumValue<DivisionMode> DIVISION_MODE = BUILDER
        .comment("split 弹丸的伤害除法发生在护甲的哪一侧。",
            "AFTER_ARMOR：护甲之后再除，三颗全中 = 一发满伤，分毫不差。",
            "BEFORE_ARMOR：护甲之前就除，每颗弹丸单独吃护甲，更接近真实散弹。")
        .defineEnum("divisionMode", DivisionMode.AFTER_ARMOR);

    private static final ModConfigSpec.BooleanValue RESET_INVULNERABILITY = BUILDER
        .comment("让同一轮散弹的每一颗都能结算（命中后把无敌帧写成 0）。",
            "关掉的话只有第一颗吃得到伤害，其余会被 10 tick 受击窗口吞掉。")
        .define("resetInvulnerability", true);

    private static final ModConfigSpec.BooleanValue NORMALIZE_KNOCKBACK = BUILDER
        .comment("把散弹的击退也除以 split，避免三颗全中打出 3 倍击退。")
        .define("normalizeKnockback", true);

    private static final ModConfigSpec.BooleanValue DEBUG = BUILDER
        .comment("在日志里打印每次散弹命中的原始伤害与拆分后的结果，排查用。")
        .define("debugLog", false);

    private static final ModConfigSpec.BooleanValue AIM_FROM_EYES = BUILDER
        .comment("让弹丸从眼睛出膛、方向与准心完全一致（取代早先改 class 常量池的做法）。",
            "开启时：生成点 = 眼睛 + barrelForwardOffset 格沿视线，方向 = 视线，弹道严格过准心。",
            "关闭时：退回 Create 原版，枪口右偏 0.75、下偏 0.15，再用 -0.05 的横向修正收敛。")
        .define("aimFromEyes", true);

    private static final ModConfigSpec.DoubleValue BARREL_FORWARD_OFFSET = BUILDER
        .comment("出膛点沿视线前伸的距离（格）。0 = 就在眼睛位置。",
            "调小能减少贴墙开枪时弹丸生成进方块里的情况，代价是看得见弹丸从脸前冒出来。")
        .defineInRange("barrelForwardOffset", 1.5, 0.0, 4.0);

    private static final ModConfigSpec.EnumValue<SpreadMode> SPREAD_MODE = BUILDER
        .comment("split 弹丸的横向散布形状（只影响 split > 1 的散弹弹种，普通土豆不受影响）。",
            "KEEP：完全不接管，保留 Create 原版等角度圆环；此时数据包里的散布值被忽略。",
            "RANDOM_ANGLE：角度随机、半径固定，环变成云，但圆心仍然打不到。",
            "RANDOM_DISC：角度与半径都随机，实心圆盘，散布最像散弹。")
        .defineEnum("spreadMode", SpreadMode.RANDOM_DISC);

    private static final ModConfigSpec.DoubleValue DEFAULT_SPREAD_DEGREES = BUILDER
        .comment("弹种文件里没有 \"spread\" 字段时使用的兜底散布半角，单位是度。",
            "2.7 度 = Create 原版写死的那个 0.1 横向速度（在 velocity_multiplier = 1.05 下）。",
            "0 = 没写 spread 的弹种默认完全不散。",
            "按弹种覆盖请直接在弹种 json 里加 \"spread\": 角度，见 data/<命名空间>/create/potato_projectile/type/。",
            "允许范围 0~80 度：再大就会让散布几何退化（90 度时弹丸会全部朝后飞）。")
        .defineInRange("defaultSpreadDegrees", 2.7, 0.0, 80.0);

    private static final ModConfigSpec.ConfigValue<String> DEFAULT_DAMAGE_TYPE = BUILDER
        .comment("弹种文件里没有 \"damage_type\" 字段时使用的兜底伤害类型。",
            "默认 create:potato_cannon，与原版行为完全一致（走 Create 原本的 DamageSource）。",
            "改成别的类型会让命中带上那个类型的标签效果，例如自定义类型加 minecraft:bypasses_armor 就能无视护甲。",
            "只换伤害类型、不改数值，伤害分摊与击退归一化照旧。")
        .define("defaultDamageType", "create:potato_cannon");

    private static final ModConfigSpec.BooleanValue BYPASS_CLICK_DELAY = BUILDER
        .comment("破掉原版客户端写死的 4 tick 右键间隔（Minecraft#startUseItem 里的 iconst_4）。",
            "原版这道门让任何右键即发的物品最多 5 发/秒，比它更快的 reload_ticks 等于没用。",
            "开启后只在手持土豆加农炮时生效，其他物品不受影响；实际射速由 reload_ticks 与服务端冷却决定。",
            "仅客户端生效（单人存档里同时也是服务端）。")
        .define("bypassClickDelay", true);

    private static final ModConfigSpec.IntValue CLICK_DELAY_TICKS = BUILDER
        .comment("破掉之后用来替代 4 的右键间隔，单位 tick。",
            "0 = 按住右键每 tick 都尝试开火（上限 20 发/秒，实际仍受 reload_ticks 限制）。",
            "4 = 等于原版行为；2 = 最多 10 发/秒；1 = 最多 20 发/秒。")
        .defineInRange("clickDelayTicks", 0, 0, 10);

    private static final ModConfigSpec.BooleanValue EXPLOSION_DAMAGES_SHOOTER = BUILDER
        .comment("爆炸默认是否伤害射手本人。",
            "false（默认）：玩家不会被自己的土豆弹爆炸波伤到；true 则是完全原版行为。",
            "单个弹种可以用数据包字段 \"explosion_damages_shooter\" 覆盖这里的默认值。")
        .define("explosionDamagesShooter", false);

    private static final ModConfigSpec.BooleanValue COMPACT_INFO = BUILDER
        .comment("压缩 JEI/EMI 页面里的信息：只显示非默认值。",
            "开启后会隐藏：穿透 0、子弹数量 1、连发 1发、命中实体前/命中实体/命中方块/掉落 为空、音调，",
            "以及爆炸半径为 0 时的全部爆炸字段。",
            "最大存在时间与散布半角始终显示。")
        .define("compactInfo", true);

    private static final ModConfigSpec.BooleanValue DRILL_EFFECT_THROTTLE = BUILDER
        .comment("钻地方块时的破坏粒子/音效是否节流。",
            "true（默认）：同一发弹丸每刻最多播一次，钻穿整面墙时不会吵成一片；",
            "false：每钻掉一格都播一次，和机械动力的钻头完全一样。")
        .define("drillEffectThrottle", true);

    private static final ModConfigSpec.BooleanValue ARC_CHANCE_PER_TARGET = BUILDER
        .comment("电弧概率 arc_chance 的掷骰方式。",
            "true（默认）：每个目标各自掷一次，可能只电到一部分；",
            "false：每次放电掷一次，要么整批都电到，要么整批都不电。")
        .define("arcChancePerTarget", true);

    private static final ResourceLocation POTATO_CANNON_TYPE = ResourceLocation.tryParse("create:potato_cannon");

    static final ModConfigSpec SPEC = BUILDER.build();

    public static boolean enabled = true;
    public static DivisionMode divisionMode = DivisionMode.AFTER_ARMOR;
    public static boolean resetInvulnerability = true;
    public static boolean normalizeKnockback = true;
    public static boolean debug = false;
    public static boolean aimFromEyes = true;
    public static double barrelForwardOffset = 1.5;
    public static SpreadMode spreadMode = SpreadMode.RANDOM_DISC;
    public static double defaultSpreadDegrees = 2.7;
    public static ResourceLocation defaultDamageType = POTATO_CANNON_TYPE;
    public static boolean bypassClickDelay = true;
    public static int clickDelayTicks = 0;
    public static boolean explosionDamagesShooter = false;
    public static boolean compactInfo = true;
    public static boolean drillEffectThrottle = true;
    public static boolean arcChancePerTarget = true;

    public static void onLoad(final ModConfigEvent event) {
        // ModConfigEvent 对每个模组的每份配置都会触发，只处理属于我们自己的那份
        if (event.getConfig().getSpec() != SPEC) {
            return;
        }
        enabled = ENABLED.get();
        divisionMode = DIVISION_MODE.get();
        resetInvulnerability = RESET_INVULNERABILITY.get();
        normalizeKnockback = NORMALIZE_KNOCKBACK.get();
        debug = DEBUG.get();
        aimFromEyes = AIM_FROM_EYES.get();
        barrelForwardOffset = BARREL_FORWARD_OFFSET.get();
        spreadMode = SPREAD_MODE.get();
        defaultSpreadDegrees = DEFAULT_SPREAD_DEGREES.get();
        defaultDamageType = parseDamageType(DEFAULT_DAMAGE_TYPE.get());
        bypassClickDelay = BYPASS_CLICK_DELAY.get();
        clickDelayTicks = CLICK_DELAY_TICKS.get();
        explosionDamagesShooter = EXPLOSION_DAMAGES_SHOOTER.get();
        compactInfo = COMPACT_INFO.get();
        drillEffectThrottle = DRILL_EFFECT_THROTTLE.get();
        arcChancePerTarget = ARC_CHANCE_PER_TARGET.get();
    }

    /** 配置里写错 id 时告警并回落 create:potato_cannon，不让游戏崩。 */
    private static ResourceLocation parseDamageType(String text) {
        String value = text == null ? "" : text.trim();
        if (value.isEmpty()) {
            return POTATO_CANNON_TYPE;
        }
        if (value.indexOf(':') < 0) {
            value = "minecraft:" + value;
        }
        ResourceLocation id = ResourceLocation.tryParse(value);
        if (id == null) {
            Potatocannon_neo.LOGGER.warn(
                "[potatocannon_neo] 配置项 defaultDamageType 填了非法 id \"{}\"，回落到 create:potato_cannon", text);
            return POTATO_CANNON_TYPE;
        }
        return id;
    }
}
