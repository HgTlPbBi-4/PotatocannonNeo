package net.hgtlpbbi.potatocannon_neo;

import java.util.HashMap;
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
 * 直接从 Create 自己的弹种定义文件里读取自定义字段 {@code "spread"}：
 *
 * <pre>{@code
 * data/<命名空间>/create/potato_projectile/type/sweet_berry.json
 * {
 *   "items": "minecraft:sweet_berries",
 *   "damage": 5,
 *   "split": 15,
 *   "velocity_multiplier": 1.05,
 *   "spread": 2.7
 * }
 * }</pre>
 *
 * Create 的 {@code PotatoCannonProjectileType.CODEC} 用 {@code RecordCodecBuilder} 逐字段读取，
 * 多余的 {@code spread} 字段会被静默忽略，所以加进去不会让原版报错，只是原版永远读不到它
 * —— 由本监听器读取，再按 {@code items} 里的物品 id 建表，供开火时查询。
 * <p>
 * 单位是<b>半角度数</b>：0 表示完全不散，2.7 等于 Create 原版写死的 0.1 横向速度。
 * 文件里没写 {@code spread} 的物品，回落到配置项 {@code defaultSpreadDegrees}。
 * 只有 {@code split > 1} 的弹种会用到它，单发弹种写了也不生效。
 * <p>
 * {@code items} 支持单条字符串或字符串数组；tag 写法（{@code "#minecraft:..."}）不支持，会跳过并告警。
 * 监听器注册在 {@link AddReloadListenerEvent} 上，{@code /reload} 之后新值立刻生效。
 */
@EventBusSubscriber(modid = Potatocannon_neo.MODID)
public class SpreadData extends SimpleJsonResourceReloadListener {

    /** Create 弹种定义所在目录，同 CreateRegistries.POTATO_PROJECTILE_TYPE 的数据路径。 */
    public static final String DIRECTORY = "create/potato_projectile/type";

    private static final Gson GSON = new Gson();

    /** 物品 id → 半角度数。reload 时整体替换。 */
    private static volatile Map<ResourceLocation, Double> byItem = Map.of();
    /** 文件里没写 spread 时的兜底角度。 */
    private static volatile double fallbackDegrees = Config.defaultSpreadDegrees;

    public SpreadData() {
        super(GSON, DIRECTORY);
    }

    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(new SpreadData());
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resourceManager,
        ProfilerFiller profiler) {
        Map<ResourceLocation, Double> parsed = new HashMap<>();

        for (Map.Entry<ResourceLocation, JsonElement> entry : files.entrySet()) {
            if (!entry.getValue().isJsonObject()) {
                Potatocannon_neo.LOGGER.warn("[potatocannon_neo] 忽略弹种文件 {}：顶层不是 JSON 对象", entry.getKey());
                continue;
            }
            JsonObject object = entry.getValue().getAsJsonObject();

            if (!object.has("spread") || !object.get("spread").isJsonPrimitive()) {
                // 没写就交给兜底值，不是错误
                continue;
            }

            double degrees = Math.max(0.0, Math.min(45.0, object.get("spread").getAsDouble()));
            if (degrees != object.get("spread").getAsDouble()) {
                Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 的 spread={} 超出 0~45 度，已钳位",
                    entry.getKey(), object.get("spread").getAsDouble());
            }

            for (ResourceLocation item : readItems(object, entry.getKey())) {
                Double previous = parsed.put(item, degrees);
                if (previous != null && previous != degrees) {
                    Potatocannon_neo.LOGGER.warn("[potatocannon_neo] 物品 {} 被多个弹种文件声明，以 {} 为准（{} 度）",
                        item, entry.getKey(), degrees);
                }
            }
        }

        byItem = Map.copyOf(parsed);
        Potatocannon_neo.LOGGER.info("[potatocannon_neo] 散布数据已加载：{} 个物品，兜底 {} 度",
            byItem.size(), fallbackDegrees);
    }

    /** 读取 {@code items} 字段：单条 id 或 id 数组；tag 写法不支持。 */
    private static Iterable<ResourceLocation> readItems(JsonObject object, ResourceLocation source) {
        java.util.List<ResourceLocation> result = new java.util.ArrayList<>();
        JsonElement items = object.get("items");
        if (items == null) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {} 没有 items 字段，spread 无处绑定", source);
            return result;
        }

        java.util.List<String> raw = new java.util.ArrayList<>();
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

    /** 取这个弹丸对应的散布半角（度）。0 表示不散。 */
    public static double degreesFor(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return fallbackDegrees;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id == null) {
            return fallbackDegrees;
        }
        Double value = byItem.get(id);
        return value != null ? value : fallbackDegrees;
    }
}
