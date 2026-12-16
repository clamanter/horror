package com.horrormod.client;

import com.horrormod.HorrorMod;
import com.horrormod.entity.StalkerEntity;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

public class ClientEvents {
    private static ChaseSoundInstance chase;

    @Mod.EventBusSubscriber(modid = HorrorMod.MODID, value = Dist.CLIENT)
    public static class ForgeEvents {
        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent e) {
            if (e.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null) { chase = null; return; }
            if (chase != null && !chase.isStopped()) return;

            boolean near = !mc.level.getEntitiesOfClass(StalkerEntity.class,
                    mc.player.getBoundingBox().inflate(ChaseSoundInstance.HEAR_DISTANCE)).isEmpty();
            if (near) {
                chase = new ChaseSoundInstance();
                mc.getSoundManager().play(chase);
            }
        }
    }

    @Mod.EventBusSubscriber(modid = HorrorMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class ModEvents {
        @SubscribeEvent
        public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
            e.registerEntityRenderer(HorrorMod.STALKER.get(), StalkerRenderer::new);
        }
    }
}
