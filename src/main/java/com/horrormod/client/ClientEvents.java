package com.horrormod.client;

import com.horrormod.HorrorMod;
import com.horrormod.entity.StalkerEntity;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

public class ClientEvents {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Пока true — мод пишет в чат отладочные сообщения (версия мода и запуск музыки погони). */
    public static final boolean DEBUG = true;
    public static final String VERSION = "1.2";

    private static ChaseSoundInstance chase;
    private static boolean announced;

    @Mod.EventBusSubscriber(modid = HorrorMod.MODID, value = Dist.CLIENT)
    public static class ForgeEvents {
        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent e) {
            if (e.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null) { chase = null; announced = false; return; }

            if (DEBUG && !announced) {
                announced = true;
                mc.player.displayClientMessage(Component.literal("[HorrorMod " + VERSION + "] мод загружен"), false);
            }

            if (chase != null && !mc.getSoundManager().isActive(chase)) chase = null;   // доиграл/остановлен
            if (chase != null) return;

            double best = Double.MAX_VALUE;
            for (StalkerEntity s : mc.level.getEntitiesOfClass(StalkerEntity.class,
                    mc.player.getBoundingBox().inflate(ChaseSoundInstance.HEAR_DISTANCE))) {
                if (s.isChasing()) best = Math.min(best, s.distanceToSqr(mc.player));
            }
            if (best == Double.MAX_VALUE) return;     // никто не гонится — тишина

            double dist = Math.sqrt(best);
            chase = new ChaseSoundInstance(ChaseSoundInstance.volumeFor(dist));
            mc.getSoundManager().play(chase);
            LOGGER.info("[horrormod] chase sound started, monster distance {}", dist);
            if (DEBUG) {
                mc.player.displayClientMessage(Component.literal(
                        "[HorrorMod] музыка погони запущена, расстояние " + (int) dist + " блоков"), false);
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
