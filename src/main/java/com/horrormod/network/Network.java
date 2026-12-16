package com.horrormod.network;

import com.horrormod.HorrorMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public class Network {
    private static final String VERSION = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(HorrorMod.MODID, "main"), () -> VERSION, VERSION::equals, VERSION::equals);

    public static void register() {
        CHANNEL.registerMessage(0, ScarePacket.class, ScarePacket::encode, ScarePacket::decode, ScarePacket::handle);
        CHANNEL.registerMessage(1, ScareEndPacket.class, ScareEndPacket::encode, ScareEndPacket::decode, ScareEndPacket::handle);
    }
}
