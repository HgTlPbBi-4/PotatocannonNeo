package net.hgtlpbbi.potatocannon_neo;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import org.slf4j.Logger;

/**
 * PotatocannonNeo —— 让 Create 马铃薯加农炮的散弹伤害不再"每颗满伤"。
 * <p>
 * 全部逻辑在 {@link SplitDamageHandler} 里，通过 NeoForge 游戏事件总线注册；
 * 这里只负责把配置文件挂上去、并把配置加载监听器挂到 mod 总线上。
 */
@Mod(Potatocannon_neo.MODID)
public class Potatocannon_neo {

    public static final String MODID = "potatocannon_neo";

    public static final Logger LOGGER = LogUtils.getLogger();

    public Potatocannon_neo(IEventBus modEventBus, ModContainer modContainer) {
        modEventBus.addListener(Config::onLoad);
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        LOGGER.info("[potatocannon_neo] loaded: potato cannon split damage is normalized.");
    }
}
