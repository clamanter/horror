package com.horrormod.network;

import com.horrormod.entity.StalkerEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Клиент → сервер: картинка скримера закончилась, можно убивать игрока. */
public class ScareEndPacket {
    public static void encode(ScareEndPacket p, FriendlyByteBuf buf) { }
    public static ScareEndPacket decode(FriendlyByteBuf buf) { return new ScareEndPacket(); }

    public static void handle(ScareEndPacket p, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        ctx.get().enqueueWork(() -> {
            if (sender == null) return;
            for (StalkerEntity m : sender.serverLevel().getEntitiesOfClass(StalkerEntity.class,
                    sender.getBoundingBox().inflate(16))) {
                m.finishScare(sender);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
