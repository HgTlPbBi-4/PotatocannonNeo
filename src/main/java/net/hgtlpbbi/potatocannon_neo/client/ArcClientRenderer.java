package net.hgtlpbbi.potatocannon_neo.client;

import java.lang.reflect.Method;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.hgtlpbbi.potatocannon_neo.ArcHandler;
import net.hgtlpbbi.potatocannon_neo.Potatocannon_neo;
import net.hgtlpbbi.potatocannon_neo.network.ArcSyncPayload;
import net.neoforged.fml.ModList;

/**
 * 客户端侧的电弧渲染桥。
 * <p>
 * 这个类不直接引用任何目标模组的类（没装那个模组时连类都加载不到），而是用反射调用
 * {@code net.royling.lightningsuperpeashooter.LightningChainRenderer$LightningChainRenderer}
 * 的静态方法 {@code createLightningChain(Vec3, Vec3, int)}；参数与它在自己客户端代码里的调用完全一致。
 * <p>
 * 目标模组缺失、类名对不上或方法签名变化时，只在日志里告警一次，伤害照常生效，不影响游戏。
 */
public final class ArcClientRenderer {

    /**
     * 目标模组里闪电链渲染器的全名。
     * <p>
     * 它是 {@code LightningChainRenderer} 包下的 {@code LightningChainRenderer} 类，
     * 不是内部类，所以用点号而不是 {@code $}。
     */
    private static final String RENDERER_CLASS =
        "net.royling.lightningsuperpeashooter.LightningChainRenderer.LightningChainRenderer";

    /** 目标模组里生成一条闪电链的静态方法名。 */
    private static final String CREATE_METHOD = "createLightningChain";

    private static final double POINT_Y_OFFSET = 0.0D;

    /** 同一种失败只告警一次。 */
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    private static volatile Method createMethod;
    private static volatile boolean resolved;
    private static volatile boolean firstChainLogged;

    private ArcClientRenderer() {
    }

    /** 收到服务端的电弧包时调用；没有目标模组就直接返回。 */
    public static void draw(ArcSyncPayload payload) {
        if (!ModList.get().isLoaded(ArcHandler.TARGET_MOD_ID)) {
            return;
        }
        Method method = createMethod();
        if (method == null) {
            return;
        }
        try {
            method.invoke(null,
                new net.minecraft.world.phys.Vec3(payload.x1(), payload.y1() + POINT_Y_OFFSET, payload.z1()),
                new net.minecraft.world.phys.Vec3(payload.x2(), payload.y2() + POINT_Y_OFFSET, payload.z2()),
                payload.maxAge());
            if (!firstChainLogged) {
                firstChainLogged = true;
                Potatocannon_neo.LOGGER.info("[potatocannon_neo] 电弧渲染器已连接，第一条闪电链已创建。");
            }
        } catch (ReflectiveOperationException | RuntimeException exception) {
            warnOnce("call", "调用闪电链渲染器失败：" + exception);
        }
    }

    /** 解析并缓存目标方法；失败返回 null 并只告警一次。 */
    private static Method createMethod() {
        if (resolved) {
            return createMethod;
        }
        synchronized (ArcClientRenderer.class) {
            if (resolved) {
                return createMethod;
            }
            try {
                Class<?> renderer = Class.forName(RENDERER_CLASS);
                createMethod = renderer.getMethod(CREATE_METHOD,
                    net.minecraft.world.phys.Vec3.class, net.minecraft.world.phys.Vec3.class, int.class);
            } catch (ClassNotFoundException | NoSuchMethodException | RuntimeException exception) {
                createMethod = null;
                warnOnce("resolve", "找不到闪电链渲染器 " + RENDERER_CLASS + "#" + CREATE_METHOD
                    + "（目标模组版本不一致？）：" + exception);
            }
            resolved = true;
            return createMethod;
        }
    }

    private static void warnOnce(String key, String message) {
        if (WARNED.add(key)) {
            Potatocannon_neo.LOGGER.warn("[potatocannon_neo] {}", message);
        }
    }
}
