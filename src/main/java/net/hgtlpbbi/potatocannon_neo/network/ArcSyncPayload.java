package net.hgtlpbbi.potatocannon_neo.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 一条电弧的渲染指令：起点、终点、存活刻数。服务端在每次放电成功时按目标各发一条。
 */
public record ArcSyncPayload(double x1, double y1, double z1, double x2, double y2, double z2, int maxAge)
    implements CustomPacketPayload {

    public static final Type<ArcSyncPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath("potatocannon_neo", "arc"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ArcSyncPayload> STREAM_CODEC = StreamCodec.of(
        (buffer, payload) -> {
            buffer.writeDouble(payload.x1);
            buffer.writeDouble(payload.y1);
            buffer.writeDouble(payload.z1);
            buffer.writeDouble(payload.x2);
            buffer.writeDouble(payload.y2);
            buffer.writeDouble(payload.z2);
            buffer.writeVarInt(payload.maxAge);
        },
        buffer -> new ArcSyncPayload(
            buffer.readDouble(), buffer.readDouble(), buffer.readDouble(),
            buffer.readDouble(), buffer.readDouble(), buffer.readDouble(),
            buffer.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
