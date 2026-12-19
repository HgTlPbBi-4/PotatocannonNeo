package net.hgtlpbbi.potatocannon_neo;

import com.mojang.logging.LogUtils;
import net.hgtlpbbi.potatocannon_neo.network.ArcNetwork;
import net.hgtlpbbi.potatocannon_neo.render.ProjectileRenderModes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import org.slf4j.Logger;

/**
 * PotatocannonNeo —— 让 Create 马铃薯加农炮的散弹伤害不再"每颗满伤"。
 * <p>
 * 战斗逻辑主要在 {@link SplitDamageHandler}（伤害摊平）与 {@link ArcHandler}（电弧光环），
 * 数据包字段的解析在 {@link ProjectileTypeData}；这里只负责挂配置文件、注册电弧同步包，
 * 并把配置加载监听器挂到 mod 总线上。
 */
@Mod(Potatocannon_neo.MODID)
public class Potatocannon_neo {

    public static final String MODID = "potatocannon_neo";

    public static final Logger LOGGER = LogUtils.getLogger();

    public Potatocannon_neo(IEventBus modEventBus, ModContainer modContainer) {
        modEventBus.addListener(Config::onLoad);
        modEventBus.addListener(ArcNetwork::register);
        ProjectileRenderModes.REGISTRY.register(modEventBus);
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        LOGGER.info("[potatocannon_neo] loaded: potato cannon split damage is normalized.");
    }
}
