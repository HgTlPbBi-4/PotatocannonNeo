package net.hgtlpbbi.potatocannon_neo.network;

import net.hgtlpbbi.potatocannon_neo.client.ArcClientRenderer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * 把 {@link ArcSyncPayload} 注册成"服务端 → 客户端"的包，客户端收到后交给
 * {@link ArcClientRenderer} 画闪电链。
 */
public final class ArcNetwork {

    private ArcNetwork() {
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(ArcSyncPayload.TYPE, ArcSyncPayload.STREAM_CODEC,
            (payload, context) -> context.enqueueWork(() -> ArcClientRenderer.draw(payload)));
    }
}
