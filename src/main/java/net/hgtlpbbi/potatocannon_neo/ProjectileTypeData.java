package net.hgtlpbbi.potatocannon_neo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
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
        Integer burst, Integer burstIntervalTicks, Integer lifetimeTicks, Double explosionRadius,
        Double explosionChance, Double explosionDamageMultiplier, ResourceLocation explosionDamageType,
        Boolean explosionFire, Boolean explosionBreaksBlocks, Boolean explosionDamagesShooter,
        Double drill, Boolean drillDrops, Integer drillMaxBlocks, Boolean arc, Integer arcIntervalTicks,
        Double arcChance, Double arcDamageMultiplier, Integer arcMaxTargets, Double arcRange,
        ResourceLocation arcDamageType, Integer count, ResourceLocation replaceTo, CompoundTag replaceToNbt) {

        /** 所有自定义字段都缺省时返回 true，这样的文件不需要建表。 */
        boolean isEmpty() {
            return spreadDegrees == null && damageType == null && pierce == null && burst == null
                && burstIntervalTicks == null && lifetimeTicks == null && explosionRadius == null
                && explosionChance == null && explosionDamageMultiplier == null
                && explosionDamageType == null && explosionFire == null && explosionBreaksBlocks == null
                && explosionDamagesShooter == null && drill == null && drillDrops == null
                && drillMaxBlocks == null && arc == null && arcIntervalTicks == null && arcChance == null
                && arcDamageMultiplier == null && arcMaxTargets == null && arcRange == null
                && arcDamageType == null && count == null && replaceTo == null && replaceToNbt == null;
        }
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
        int withExplosion = 0;
        int withDrill = 0;
        int withArc = 0;
        int withCount = 0;
        int withReplaceTo = 0;

        for (Map.Entry<ResourceLocation, JsonElement> entry : files.entrySet()) {
            if (!entry.getValue().isJsonObject()) {
                Potatocannon_neo.LOGGER.warn("[potatocannon_neo] 忽略弹种文件 {}：顶层不是 JSON 对象", entry.getKey());
                continue;
            }
            JsonObject object = entry.getValue().getAsJsonObject();

            ResourceLocation replaceTo = readReplaceTo(object, entry.getKey());
            CompoundTag replaceToNbt = readReplaceToNbt(object, entry.getKey());
            if (replaceTo == null && replaceToNbt != null) {
                Potatocannon_neo.LOGGER.warn(
                    "[potatocannon_neo] {} 的 replace_to_nbt 在没有 replace_to 时无效，已忽略", entry.getKey());
                replaceToNbt = null;
            }
            Entry value = new Entry(
                readSpread(object, entry.getKey()),
                readDamageType(object, entry.getKey()),
                readPierce(object, entry.getKey()),
                readBurst(object, entry.getKey()),
                readBurstInterval(object, entry.getKey()),
                readLifetime(object, entry.getKey()),
                readExplosionRadius(object, entry.getKey()),
                readExplosionChance(object, entry.getKey()),
                readExplosionDamageMultiplier(object, entry.getKey()),
                readExplosionDamageType(object, entry.getKey()),
                readExplosionFire(object, entry.getKey()),
                readExplosionBreaksBlocks(object, entry.getKey()),
                readExplosionDamagesShooter(object, entry.getKey()),
                readDrill(object, entry.getKey()),
                readBoolean(object, "drill_drops", entry.getKey()),
                readDrillMaxBlocks(object, entry.getKey()),
                readBoolean(object, "arc", entry.getKey()),
                readArcIntervalTicks(object, entry.getKey()),
                readArcChance(object, entry.getKey()),
                readArcDamageMultiplier(object, entry.getKey()),
                readArcMaxTargets(object, entry.getKey()),
                readArcRange(object, entry.getKey()),
                readArcDamageType(object, entry.getKey()),
                readCount(object, entry.getKey()),
                replaceTo,
                replaceToNbt);
            if (value.isEmpty()) {
                // 自定义字段一个都没写，不是错误，也不需要建表
                continue;
            }
            if (value.spreadDegrees() != null) {
                withSpread++;
            }
            if (value.damageType() != null) {
                withDamageType++;
            }
            if (value.pierce() != null) {
                withPierce++;
            }
            if (value.burst() != null) {
                withBurst++;
            }
            if (value.burstIntervalTicks() != null) {
                withBurstInterval++;
            }
            if (value.lifetimeTicks() != null) {
                withLifetime++;
            }
            if (value.explosionRadius() != null || value.explosionChance() != null
                || value.explosionDamageMultiplier() != null || value.explosionDamageType() != null
                || value.explosionFire() != null || value.explosionBreaksBlocks() != null
                || value.explosionDamagesShooter() != null) {
                withExplosion++;
            }
            if (value.drill() != null || value.drillDrops() != null || value.drillMaxBlocks() != null) {
                withDrill++;
            }
            if (value.arc() != null || value.arcIntervalTicks() != null || value.arcChance() != null
                || value.arcDamageMultiplier() != null || value.arcMaxTargets() != null
                || value.arcRange() != null || value.arcDamageType() != null) {
                withArc++;
            }
            if (value.count() != null) {
                withCount++;
            }
            if (value.replaceTo() != null || value.replaceToNbt() != null) {
                withReplaceTo++;
            }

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
            "[potatocannon_neo] 弹种数据已加载：{} 个物品（spread {} 项，damage_type {} 项，pierce {} 项，burst {} 项，burst_interval {} 项，lifetime {} 项，explosion {} 项，drill {} 项，arc {} 项，count {} 项，replace_to {} 项），兜底散布 {} 度",
            byItem.size(), withSpread, withDamageType, withPierce, withBurst, withBurstInterval,
            withLifetime, withExplosion, withDrill, withArc, withCount, withReplaceTo, fallbackDegrees);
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

    /** 读取 {@code count}：缺字段返回 null，负数钳位到 0。 */
    private static Integer readCount(JsonObject object, ResourceLocation source) {
        JsonElement element = object.get("count");
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        int raw;
        try {
            raw = element.getAsInt();
        } catch (RuntimeException exception) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 count={} 不是整数，已忽略",
                source, element);
            return null;
        }
        if (raw < 0) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 count={} 为负数，按 0 处理",
                source, raw);
            return 0;
        }
        return raw;
    }

    /** 读取 {@code replace_to}：缺字段返回 null，非法 id 告警后返回 null。 */
    private static ResourceLocation readReplaceTo(JsonObject object, ResourceLocation source) {
        JsonElement element = object.get("replace_to");
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        String text = element.getAsString();
        ResourceLocation id = parseId(text);
        if (id == null) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 replace_to={} 不是合法的实体类型 id，已忽略",
                source, text);
            return null;
        }
        return id;
    }

    /** 读取 {@code replace_to_nbt}：缺字段返回 null；不是 JSON 对象或转换失败时告警并忽略。 */
    private static CompoundTag readReplaceToNbt(JsonObject object, ResourceLocation source) {
        JsonElement element = object.get("replace_to_nbt");
        if (element == null) {
            return null;
        }
        if (!element.isJsonObject()) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 replace_to_nbt 不是 JSON 对象，已忽略", source);
            return null;
        }
        try {
            Tag converted = JsonOps.INSTANCE.convertTo(NbtOps.INSTANCE, element);
            if (converted instanceof CompoundTag tag) {
                return tag;
            }
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 replace_to_nbt 无法转换为 NBT 对象，已忽略",
                source);
            return null;
        } catch (RuntimeException exception) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 replace_to_nbt 转换失败：{}", source,
                exception.toString());
            return null;
        }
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

    /** 读取浮点字段：缺字段或不是数字时返回 null。 */
    private static Double readDouble(JsonObject object, String key, ResourceLocation source) {
        JsonElement element = object.get(key);
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        try {
            return element.getAsDouble();
        } catch (RuntimeException exception) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 {}={} 不是数字，已忽略", source, key, element);
            return null;
        }
    }

    /** 读取布尔字段：缺字段或不是布尔值时返回 null。 */
    private static Boolean readBoolean(JsonObject object, String key, ResourceLocation source) {
        JsonElement element = object.get(key);
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        try {
            return element.getAsBoolean();
        } catch (RuntimeException exception) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 {}={} 不是布尔值，已忽略", source, key, element);
            return null;
        }
    }

    /** 读取 {@code explosion_radius}：缺字段返回 null；负数、NaN、无穷按 0（不爆炸）。 */
    private static Double readExplosionRadius(JsonObject object, ResourceLocation source) {
        Double value = readDouble(object, "explosion_radius", source);
        if (value == null) {
            return null;
        }
        if (value < 0.0 || Double.isNaN(value) || Double.isInfinite(value)) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 explosion_radius={} 非法，按 0（不爆炸）处理",
                source, value);
            return 0.0;
        }
        return value;
    }

    /** 读取 {@code explosion_chance}：缺字段返回 null，钳位在 0~1。 */
    private static Double readExplosionChance(JsonObject object, ResourceLocation source) {
        Double value = readDouble(object, "explosion_chance", source);
        if (value == null) {
            return null;
        }
        if (Double.isNaN(value)) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 explosion_chance=NaN，按 1.0 处理", source);
            return 1.0;
        }
        double clamped = Math.max(0.0, Math.min(1.0, value));
        if (clamped != value) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 explosion_chance={} 超出 0~1，已钳位到 {}",
                source, value, clamped);
        }
        return clamped;
    }

    /** 读取 {@code explosion_damage_multiplier}：缺字段返回 null，负数、NaN 按 0。 */
    private static Double readExplosionDamageMultiplier(JsonObject object, ResourceLocation source) {
        Double value = readDouble(object, "explosion_damage_multiplier", source);
        if (value == null) {
            return null;
        }
        if (value < 0.0 || Double.isNaN(value) || Double.isInfinite(value)) {
            Potatocannon_neo.LOGGER.warn(
                "[potatocannon_neo] {} 的 explosion_damage_multiplier={} 非法，按 0（爆炸无伤害）处理", source, value);
            return 0.0;
        }
        return value;
    }

    /** 读取 {@code explosion_damage_type}：缺字段返回 null，非法 id 告警后返回 null。 */
    private static ResourceLocation readExplosionDamageType(JsonObject object, ResourceLocation source) {
        JsonElement element = object.get("explosion_damage_type");
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        String text = element.getAsString();
        ResourceLocation id = parseId(text);
        if (id == null) {
            Potatocannon_neo.LOGGER.warn(
                "[potatocannon_neo] {} 的 explosion_damage_type={} 不是合法的伤害类型 id，已忽略", source, text);
            return null;
        }
        return id;
    }

    private static Boolean readExplosionFire(JsonObject object, ResourceLocation source) {
        return readBoolean(object, "explosion_fire", source);
    }

    private static Boolean readExplosionBreaksBlocks(JsonObject object, ResourceLocation source) {
        return readBoolean(object, "explosion_breaks_blocks", source);
    }

    private static Boolean readExplosionDamagesShooter(JsonObject object, ResourceLocation source) {
        return readBoolean(object, "explosion_damages_shooter", source);
    }

    /** 读取 {@code drill}：缺字段返回 null，负数/NaN/无穷告警后按 0 处理。 */
    private static Double readDrill(JsonObject object, ResourceLocation source) {
        JsonElement element = object.get("drill");
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        try {
            double raw = element.getAsDouble();
            if (!Double.isFinite(raw)) {
                Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 drill={} 不是有限数，按 0 处理", source, raw);
                return 0.0;
            }
            if (raw < 0.0) {
                Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 drill={} 是负数，按 0 处理", source, raw);
                return 0.0;
            }
            return raw;
        } catch (RuntimeException e) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 drill 不是数字，已忽略", source);
            return null;
        }
    }

    /** 读取 {@code drill_max_blocks}：缺字段返回 null，负数/解析失败告警后按 0 处理（0 = 不限）。 */
    private static Integer readDrillMaxBlocks(JsonObject object, ResourceLocation source) {
        JsonElement element = object.get("drill_max_blocks");
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        try {
            int raw = element.getAsInt();
            if (raw < 0) {
                Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 drill_max_blocks={} 是负数，按 0（不限）处理",
                    source, raw);
                return 0;
            }
            return raw;
        } catch (RuntimeException e) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 drill_max_blocks 不是整数，已忽略", source);
            return null;
        }
    }

    /** 读取 {@code damage_type}：缺字段返回 null，非法 id 告警后返回 null。 */    private static ResourceLocation readDamageType(JsonObject object, ResourceLocation source) {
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

    /** 读取 {@code arc_interval_ticks}：缺字段返回 null；小于 1 按 1 处理（模 0 会炸）。 */
    private static Integer readArcIntervalTicks(JsonObject object, ResourceLocation source) {
        JsonElement element = object.get("arc_interval_ticks");
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        try {
            int raw = element.getAsInt();
            if (raw < 1) {
                Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 arc_interval_ticks={} 小于 1，按 1 处理",
                    source, raw);
                return 1;
            }
            return raw;
        } catch (RuntimeException e) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 arc_interval_ticks 不是整数，已忽略", source);
            return null;
        }
    }

    /** 读取 {@code arc_chance}：缺字段返回 null，NaN 按 1，钳到 0~1。 */
    private static Double readArcChance(JsonObject object, ResourceLocation source) {
        JsonElement element = object.get("arc_chance");
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        try {
            double raw = element.getAsDouble();
            if (Double.isNaN(raw)) {
                Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 arc_chance 不是数字，按 1 处理", source);
                return 1.0;
            }
            return Math.max(0.0, Math.min(1.0, raw));
        } catch (RuntimeException e) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 arc_chance 不是数字，已忽略", source);
            return null;
        }
    }

    /** 读取 {@code arc_damage_multiplier}：缺字段返回 null，负数/NaN/无穷按 0 处理。 */
    private static Double readArcDamageMultiplier(JsonObject object, ResourceLocation source) {
        JsonElement element = object.get("arc_damage_multiplier");
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        try {
            double raw = element.getAsDouble();
            if (!Double.isFinite(raw) || raw < 0.0) {
                Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 arc_damage_multiplier={} 非法，按 0 处理",
                    source, raw);
                return 0.0;
            }
            return raw;
        } catch (RuntimeException e) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 arc_damage_multiplier 不是数字，已忽略", source);
            return null;
        }
    }

    /** 读取 {@code arc_max_targets}：缺字段返回 null，负数按 0 处理。 */
    private static Integer readArcMaxTargets(JsonObject object, ResourceLocation source) {
        JsonElement element = object.get("arc_max_targets");
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        try {
            int raw = element.getAsInt();
            if (raw < 0) {
                Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 arc_max_targets={} 是负数，按 0 处理",
                    source, raw);
                return 0;
            }
            return raw;
        } catch (RuntimeException e) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 arc_max_targets 不是整数，已忽略", source);
            return null;
        }
    }

    /** 读取 {@code arc_range}：缺字段返回 null，负数/NaN/无穷按 0 处理。 */
    private static Double readArcRange(JsonObject object, ResourceLocation source) {
        JsonElement element = object.get("arc_range");
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        try {
            double raw = element.getAsDouble();
            if (!Double.isFinite(raw) || raw < 0.0) {
                Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 arc_range={} 非法，按 0 处理", source, raw);
                return 0.0;
            }
            return raw;
        } catch (RuntimeException e) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 arc_range 不是数字，已忽略", source);
            return null;
        }
    }

    /** 读取 {@code arc_damage_type}：缺字段返回 null，非法 id 告警后返回 null。 */
    private static ResourceLocation readArcDamageType(JsonObject object, ResourceLocation source) {
        JsonElement element = object.get("arc_damage_type");
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        String text = element.getAsString();
        ResourceLocation id = parseId(text);
        if (id == null) {
            Potatocannon_neo.LOGGER.warn(
                "[potatocannon_neo] {} 的 arc_damage_type={} 不是合法的伤害类型 id，已忽略", source, text);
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

    /** 原版爆炸伤害类型，{@code explosion_damage_type} 的默认值。 */
    public static final ResourceLocation VANILLA_EXPLOSION = ResourceLocation.withDefaultNamespace("explosion");

    /** 爆炸半径（格）；0 表示不爆炸。 */
    public static double explosionRadiusFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        if (entry == null || entry.explosionRadius() == null) {
            return 0.0;
        }
        return entry.explosionRadius();
    }

    /** 每颗弹丸触发爆炸的概率（0~1）；没配则 1.0。 */
    public static double explosionChanceFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        if (entry == null || entry.explosionChance() == null) {
            return 1.0;
        }
        return Math.max(0.0, Math.min(1.0, entry.explosionChance()));
    }

    /** 爆炸伤害倍率；没配则 1.0（原版公式）。 */
    public static double explosionDamageMultiplierFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        if (entry == null || entry.explosionDamageMultiplier() == null) {
            return 1.0;
        }
        return Math.max(0.0, entry.explosionDamageMultiplier());
    }

    /** 爆炸的伤害类型 id；没配则返回 null（调用方回落到 {@link #VANILLA_EXPLOSION}）。 */
    public static ResourceLocation explosionDamageTypeFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        return entry == null ? null : entry.explosionDamageType();
    }

    /** 爆炸是否引燃；没配则 false。 */
    public static boolean explosionFireFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        return entry != null && entry.explosionFire() != null && entry.explosionFire();
    }

    /** 爆炸是否破坏方块；没配则 false。 */
    public static boolean explosionBreaksBlocksFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        return entry != null && entry.explosionBreaksBlocks() != null && entry.explosionBreaksBlocks();
    }

    /** 爆炸是否伤害射手；没配则返回 {@code fallback}（一般是配置项的值）。 */
    public static boolean explosionDamagesShooterFor(ItemStack stack, boolean fallback) {
        Entry entry = entryFor(stack);
        if (entry == null || entry.explosionDamagesShooter() == null) {
            return fallback;
        }
        return entry.explosionDamagesShooter();
    }

    /** 钻地值（总预算）；0 表示不能钻地。 */
    public static double drillFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        if (entry == null || entry.drill() == null) {
            return 0.0;
        }
        return Math.max(0.0, entry.drill());
    }

    /** 钻掉的方块是否掉落物品；没配则 true（与机械动力破坏方块的口径一致）。 */
    public static boolean drillDropsFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        if (entry == null || entry.drillDrops() == null) {
            return true;
        }
        return entry.drillDrops();
    }

    /** 最多钻穿多少格；0 表示不限。 */
    public static int drillMaxBlocksFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        if (entry == null || entry.drillMaxBlocks() == null) {
            return 0;
        }
        return Math.max(0, entry.drillMaxBlocks());
    }

    /** 没写 {@code arc_interval_ticks} 时的默认放电间隔（刻）。 */
    public static final int DEFAULT_ARC_INTERVAL = 5;

    /** 原版魔法伤害类型，{@code arc_damage_type} 的默认值。 */
    public static final ResourceLocation VANILLA_MAGIC = ResourceLocation.withDefaultNamespace("magic");

    /** 是否开启电弧；没配则 false。 */
    public static boolean arcFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        return entry != null && entry.arc() != null && entry.arc();
    }

    /** 每几刻放一次电；没配则 {@link #DEFAULT_ARC_INTERVAL}。 */
    public static int arcIntervalFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        if (entry == null || entry.arcIntervalTicks() == null) {
            return DEFAULT_ARC_INTERVAL;
        }
        return Math.max(1, entry.arcIntervalTicks());
    }

    /** 每次放电/每个目标的触发概率（0~1）；没配则 1.0。 */
    public static double arcChanceFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        if (entry == null || entry.arcChance() == null) {
            return 1.0;
        }
        return Math.max(0.0, Math.min(1.0, entry.arcChance()));
    }

    /** 电弧伤害倍率；没配则 0.5。 */
    public static double arcDamageMultiplierFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        if (entry == null || entry.arcDamageMultiplier() == null) {
            return 0.5;
        }
        return Math.max(0.0, entry.arcDamageMultiplier());
    }

    /** 每次放电最多打几个目标；没配则 4。 */
    public static int arcMaxTargetsFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        if (entry == null || entry.arcMaxTargets() == null) {
            return 4;
        }
        return Math.max(0, entry.arcMaxTargets());
    }

    /** 电弧索敌半径（格）；没配则 3.0。 */
    public static double arcRangeFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        if (entry == null || entry.arcRange() == null) {
            return 3.0;
        }
        return Math.max(0.0, entry.arcRange());
    }

    /** 电弧的伤害类型 id；没配则返回 null（调用方回落到 {@link #VANILLA_MAGIC}）。 */
    public static ResourceLocation arcDamageTypeFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        return entry == null ? null : entry.arcDamageType();
    }

    /** 每次开火消耗多少弹药/耐久；没配则 1。 */
    public static int countFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        if (entry == null || entry.count() == null) {
            return 1;
        }
        return Math.max(0, entry.count());
    }

    /** 取这个弹种替换成的实体类型 id；没配则返回 null。 */
    public static ResourceLocation replaceToFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        return entry == null ? null : entry.replaceTo();
    }

    /** 取替换实体的附加 NBT（副本）；没配则返回 null。 */
    public static CompoundTag replaceToNbtFor(ItemStack stack) {
        Entry entry = entryFor(stack);
        if (entry == null || entry.replaceToNbt() == null) {
            return null;
        }
        return entry.replaceToNbt().copy();
    }
}
