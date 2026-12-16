package com.horrormod.network;

import com.horrormod.client.ClientScare;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ScarePacket {
    private final int variant;

    public ScarePacket(int variant) { this.variant = variant; }

    public static void encode(ScarePacket p, FriendlyByteBuf buf) { buf.writeInt(p.variant); }
    public static ScarePacket decode(FriendlyByteBuf buf) { return new ScarePacket(buf.readInt()); }

    public static void handle(ScarePacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientScare.start(p.variant)));
        ctx.get().setPacketHandled(true);
    }
}
