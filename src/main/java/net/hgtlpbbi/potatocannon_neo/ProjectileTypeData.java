package net.hgtlpbbi.potatocannon_neo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

/**
 * 直接从 Create 自己的弹种定义文件里读取三个自定义字段：{@code "spread"}、{@code "damage_type"}、
 * {@code "pierce"}。
 *
 * <pre>{@code
 * data/<命名空间>/create/potato_projectile/type/sweet_berry.json
 * {
 *   "items": "minecraft:sweet_berries",
 *   "damage": 3,
 *   "split": 3,
 *   "velocity_multiplier": 1.05,
 *   "spread": 4.0,
 *   "damage_type": "minecraft:magic",
 *   "pierce": 2
 * }
 * }</pre>
 *
 * Create 的 {@code PotatoCannonProjectileType.CODEC} 用 {@code RecordCodecBuilder} 逐字段读取，
 * 多余的字段会被静默忽略，所以加进去不会让原版报错，只是原版永远读不到它们 —— 由本监听器读取，
 * 再按 {@code items} 里的物品 id 建表，供开火与命中时查询。
 * <p>
 * {@code spread} 的单位是<b>半角度数</b>：0 表示完全不散，2.7 等于 Create 原版写死的 0.1 横向速度。
 * 取值范围 0~80 度，超出会被钳位（90 度以上在数学上会让散布退化）。文件里没写 {@code spread} 的物品，
 * 回落到配置项 {@code defaultSpreadDegrees}；只有 {@code split > 1} 的弹种会用到它，单发弹种写了也不生效。
 * <p>
 * {@code damage_type} 是这个弹种命中时使用的伤害类型 id（可省略命名空间，默认 {@code minecraft}）。
 * 没写的物品回落到配置项 {@code defaultDamageType}，其默认值 {@code create:potato_cannon} 即原版行为。
 * <p>
 * {@code pierce} 是这颗弹丸最多能<b>额外</b>穿透几个目标：0 是原版（第一个目标就停下），1 表示打中一个
 * 之后还能继续飞、再打中第二个。只接受非负整数，没有上限（负数按 0 处理），没写就是 0。
 * <p>
 * {@code burst} 与 {@code burst_interval_ticks} 用于连发：{@code burst} 是一次扳机总共打出几发（含首发，
 * 缺省 1 即不连发，上限 200），{@code burst_interval_ticks} 是相邻两发的间隔刻数（缺省 2，0 表示同一刻齐射，
 * 上限 200）。整轮的弹药与耐久只在第一发扣除，伤害按 {@code 总伤 /(分裂数 × 连发数)} 摊到每颗弹丸上，
 * 第二发起不再产生掉落与回收。
 * <p>
 * {@code items} 支持单条字符串或字符串数组；tag 写法（{@code "#minecraft:..."}）不支持，会跳过并告警。
 * 监听器注册在 {@link AddReloadListenerEvent} 上，{@code /reload} 之后新值立刻生效。
 */
@EventBusSubscriber(modid = Potatocannon_neo.MODID)
public class ProjectileTypeData extends SimpleJsonResourceReloadListener {

    /** Create 弹种定义所在目录，同 CreateRegistries.POTATO_PROJECTILE_TYPE 的数据路径。 */
    public static final String DIRECTORY = "create/potato_projectile/type";

    private static final Gson GSON = new Gson();

    /** 连发次数上限，防止数据包写一个天文数字把服务端卡死。 */
    public static final int MAX_BURST = 200;
    /** 连发间隔上限（刻）。 */
    public static final int MAX_BURST_INTERVAL = 200;
    /** 没写 {@code burst_interval_ticks} 时的默认间隔。 */
    public static final int DEFAULT_BURST_INTERVAL = 2;

    /** 单个弹种文件里我们关心的自定义字段，缺哪个哪个就是 null。 */
    private record Entry(Double spreadDegrees, ResourceLocation damageType, Integer pierce,
        Integer burst, Integer burstIntervalTicks, Integer lifetimeTicks) {
    }

    /** 物品 id → 自定义字段。reload 时整体替换。 */
    private static volatile Map<ResourceLocation, Entry> byItem = Map.of();
    /** 文件里没写 spread 时的兜底角度。 */
    private static volatile double fallbackDegrees = Config.defaultSpreadDegrees;

    public ProjectileTypeData() {
        super(GSON, DIRECTORY);
    }

    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(new ProjectileTypeData());
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resourceManager,
        ProfilerFiller profiler) {
        Map<ResourceLocation, Entry> parsed = new HashMap<>();
        int withSpread = 0;
        int withDamageType = 0;
        int withPierce = 0;
        int withBurst = 0;
        int withBurstInterval = 0;
        int withLifetime = 0;

        for (Map.Entry<ResourceLocation, JsonElement> entry : files.entrySet()) {
            if (!entry.getValue().isJsonObject()) {
                Potatocannon_neo.LOGGER.warn("[potatocannon_neo] 忽略弹种文件 {}：顶层不是 JSON 对象", entry.getKey());
                continue;
            }
            JsonObject object = entry.getValue().getAsJsonObject();

            Double degrees = readSpread(object, entry.getKey());
            ResourceLocation damageType = readDamageType(object, entry.getKey());
            Integer pierce = readPierce(object, entry.getKey());
            Integer burst = readBurst(object, entry.getKey());
            Integer burstInterval = readBurstInterval(object, entry.getKey());
            Integer lifetime = readLifetime(object, entry.getKey());
            if (degrees == null && damageType == null && pierce == null && burst == null
                && burstInterval == null && lifetime == null) {
                // 自定义字段一个都没写，不是错误，也不需要建表
                continue;
            }
            if (degrees != null) {
                withSpread++;
            }
            if (damageType != null) {
                withDamageType++;
            }
            if (pierce != null) {
                withPierce++;
            }
            if (burst != null) {
                withBurst++;
            }
            if (burstInterval != null) {
                withBurstInterval++;
            }
            if (lifetime != null) {
                withLifetime++;
            }

            Entry value = new Entry(degrees, damageType, pierce, burst, burstInterval, lifetime);
            for (ResourceLocation item : readItems(object, entry.getKey())) {
                Entry previous = parsed.put(item, value);
                if (previous != null && !previous.equals(value)) {
                    Potatocannon_neo.LOGGER.warn("[potatocannon_neo] 物品 {} 被多个弹种文件声明，以 {} 为准",
                        item, entry.getKey());
                }
            }
        }

        byItem = Map.copyOf(parsed);
        if (withLifetime > 0) {
            java.util.List<String> details = new java.util.ArrayList<>();
            byItem.forEach((item, value) -> {
                if (value.lifetimeTicks() != null) {
                    details.add(item + "=" + value.lifetimeTicks() + "刻");
                }
            });
            details.sort(null);
            Potatocannon_neo.LOGGER.info("[potatocannon_neo] lifetime 明细：{}", String.join("，", details));
        }
        Potatocannon_neo.LOGGER.info(
            "[potatocannon_neo] 弹种数据已加载：{} 个物品（spread {} 项，damage_type {} 项，pierce {} 项，burst {} 项，burst_interval {} 项，lifetime {} 项），兜底散布 {} 度",
            byItem.size(), withSpread, withDamageType, withPierce, withBurst, withBurstInterval,
            withLifetime, fallbackDegrees);
    }

    /** 读取 {@code spread}：缺字段返回 null，超出 0~80 度钳位。 */
    private static Double readSpread(JsonObject object, ResourceLocation source) {
        JsonElement element = object.get("spread");
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        double raw = element.getAsDouble();
        double degrees = Math.max(0.0, Math.min(80.0, raw));
        if (degrees != raw) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 spread={} 超出 0~80 度，已钳位",
                source, raw);
        }
        return degrees;
    }

    /** 读取 {@code pierce}：缺字段返回 null，负数按 0 处理，没有上限。 */
    private static Integer readPierce(JsonObject object, ResourceLocation source) {
        JsonElement element = object.get("pierce");
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        int raw;
        try {
            raw = element.getAsInt();
        } catch (RuntimeException exception) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 pierce={} 不是整数，已忽略",
                source, element);
            return null;
        }
        if (raw < 0) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 pierce={} 为负数，按 0 处理",
                source, raw);
            return 0;
        }
        return raw;
    }

    /** 读取 {@code burst}：缺字段返回 null，小于 1 按 1，超过 200 钳位。 */
    private static Integer readBurst(JsonObject object, ResourceLocation source) {
        JsonElement element = object.get("burst");
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        int raw;
        try {
            raw = element.getAsInt();
        } catch (RuntimeException exception) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 burst={} 不是整数，已忽略",
                source, element);
            return null;
        }
        int value = Math.max(1, Math.min(MAX_BURST, raw));
        if (value != raw) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 burst={} 超出 1~{}，已钳位",
                source, raw, MAX_BURST);
        }
        return value;
    }

    /** 读取 {@code burst_interval_ticks}：缺字段返回 null，钳位在 0~200 刻。 */
    private static Integer readBurstInterval(JsonObject object, ResourceLocation source) {
        JsonElement element = object.get("burst_interval_ticks");
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        int raw;
        try {
            raw = element.getAsInt();
        } catch (RuntimeException exception) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 burst_interval_ticks={} 不是整数，已忽略",
                source, element);
            return null;
        }
        int value = Math.max(0, Math.min(MAX_BURST_INTERVAL, raw));
        if (value != raw) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 burst_interval_ticks={} 超出 0~{}，已钳位",
                source, raw, MAX_BURST_INTERVAL);
        }
        return value;
    }

    /** 读取 {@code lifetime}（兼容别名 {@code lifetime_ticks}）：缺字段返回 null，0 表示不限，负数按 0。 */
    private static Integer readLifetime(JsonObject object, ResourceLocation source) {
        JsonElement element = object.get("lifetime");
        if (element == null || !element.isJsonPrimitive()) {
            element = object.get("lifetime_ticks");
        }
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        int raw;
        try {
            raw = element.getAsInt();
        } catch (RuntimeException exception) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 lifetime={} 不是整数，已忽略",
                source, element);
            return null;
        }
        if (raw < 0) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 lifetime={} 为负数，按 0（不限）处理",
                source, raw);
            return 0;
        }
        return raw;
    }

    /** 读取 {@code damage_type}：缺字段返回 null，非法 id 告警后返回 null。 */
    private static ResourceLocation readDamageType(JsonObject object, ResourceLocation source) {
        JsonElement element = object.get("damage_type");
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        String text = element.getAsString();
        ResourceLocation id = parseId(text);
        if (id == null) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 damage_type={} 不是合法的伤害类型 id，已忽略",
                source, text);
            return null;
        }
        return id;
    }

    /** 省略命名空间时补 {@code minecraft:}；非法字符返回 null。 */
    private static ResourceLocation parseId(String text) {
        if (text == null) {
            return null;
        }
        String value = text.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (value.indexOf(':') < 0) {
            value = "minecraft:" + value;
        }
        return ResourceLocation.tryParse(value);
    }

    /** 读取 {@code items} 字段：单条 id 或 id 数组；tag 写法不支持。 */
    private static Iterable<ResourceLocation> readItems(JsonObject object, ResourceLocation source) {
        List<ResourceLocation> result = new ArrayList<>();
        JsonElement items = object.get("items");
        if (items == null) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 没有 items 字段，自定义字段无处绑定", source);
            return result;
        }

        List<String> raw = new ArrayList<>();
        if (items.isJsonArray()) {
            JsonArray array = items.getAsJsonArray();
            for (JsonElement element : array) {
                if (element.isJsonPrimitive()) {
                    raw.add(element.getAsString());
                }
            }
        } else if (items.isJsonPrimitive()) {
            raw.add(items.getAsString());
        } else if (items.isJsonObject() && items.getAsJsonObject().has("item")) {
            raw.add(items.getAsJsonObject().get("item").getAsString());
        }

        for (String text : raw) {
            if (text.startsWith("#")) {
                Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 items 含 tag {}，tag 写法暂不支持，已跳过",
                    source, text);
                continue;
            }
            ResourceLocation id = ResourceLocation.tryParse(text);
            if (id == null) {
                Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 items 含非法 id {}", source, text);
                continue;
            }
            result.add(id);
        }
        return result;
    }

    private static Entry entryFor(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id == null ? null : byItem.get(id);
    }

    /** 取这个弹丸对应的散布半角（度）。0 表示不散。 */
    public static double degreesFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        if (entry == null || entry.spreadDegrees() == null) {
            return fallbackDegrees;
        }
        return entry.spreadDegrees();
    }

    /** 这份弹种文件里是否显式写了 {@code spread}（没写时为 false）。 */
    public static boolean hasSpread(ItemStack stack) {
        Entry entry = entryFor(stack);
        return entry != null && entry.spreadDegrees() != null;
    }

    /**
     * 实际生效的散布半角（度）。
     *
     * <p>散弹（{@code split > 1}）没写时回落到配置项的兜底角度，用来复刻原版的环形弹幕；
     * 单发弹（{@code split <= 1}）原版是零散布，所以没写时恒为 0，只有显式写了才有偏转。
     */
    public static double effectiveDegreesFor(ItemStack stack, int split) {
        if (split <= 1 && !hasSpread(stack)) {
            return 0.0;
        }
        return degreesFor(stack);
    }

    /** 取这个弹丸对应的伤害类型 id；没配则返回 null（由调用方回落到配置项）。 */
    public static ResourceLocation damageTypeFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        return entry == null ? null : entry.damageType();
    }

    /** 取这个弹丸还能额外穿透几个目标；没配则返回 0（原版行为）。 */
    public static int pierceFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        if (entry == null || entry.pierce() == null) {
            return 0;
        }
        return entry.pierce();
    }

    /** 取这个弹种一次扳机总共打几发（含首发）；没配则返回 1（不连发）。 */
    public static int burstFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        if (entry == null || entry.burst() == null) {
            return 1;
        }
        return Math.max(1, entry.burst());
    }

    /** 取连发相邻两发的间隔刻数；没配则返回 {@link #DEFAULT_BURST_INTERVAL}。 */
    public static int burstIntervalFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        if (entry == null || entry.burstIntervalTicks() == null) {
            return DEFAULT_BURST_INTERVAL;
        }
        return Math.max(0, entry.burstIntervalTicks());
    }

    /** 取弹丸最长存活刻数；0 表示不限（原版行为）。 */
    public static int lifetimeFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        if (entry == null || entry.lifetimeTicks() == null) {
            return 0;
        }
        return Math.max(0, entry.lifetimeTicks());
    }
}
