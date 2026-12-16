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
    /** Пока true — мод пишет в чат отладочные сообщения (версия мода и запуск музыки). Для релиза поставьте false. */
    public static final boolean DEBUG = true;
    public static final String VERSION = "1.3.1";

    private static ChaseSoundInstance chase;
    private static boolean announced;

    @Mod.EventBusSubscriber(modid = HorrorMod.MODID, value = Dist.CLIENT)
    public static class MusicForgeEvents {
        @SubscribeEvent
        public static void onClientTickMusic(TickEvent.ClientTickEvent e) {
            if (e.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null) {
                chase = null; announced = false; ClientFear.nearestDist = Double.MAX_VALUE; return;
            }

            if (DEBUG && !announced) {
                announced = true;
                mc.player.displayClientMessage(Component.literal("[HorrorMod " + VERSION + "] мод загружен"), false);
            }

            // расстояние до ближайшего монстра (для музыки и виньетки)
            double best = Double.MAX_VALUE;
            for (StalkerEntity s : mc.level.getEntitiesOfClass(StalkerEntity.class,
                    mc.player.getBoundingBox().inflate(ChaseSoundInstance.HEAR_DISTANCE))) {
                best = Math.min(best, s.distanceToSqr(mc.player));
            }
            ClientFear.nearestDist = best == Double.MAX_VALUE ? best : Math.sqrt(best);

            if (chase != null && !mc.getSoundManager().isActive(chase)) chase = null;   // доиграл/остановлен
            if (chase != null || best == Double.MAX_VALUE || ClientScare.isActive()) return;

            // музыка играет всегда, пока монстр рядом (до 64 блоков); громкость — по расстоянию
            chase = new ChaseSoundInstance(ChaseSoundInstance.volumeFor(ClientFear.nearestDist));
            mc.getSoundManager().play(chase);
            LOGGER.info("[horrormod] music started, monster distance {}", ClientFear.nearestDist);
            if (DEBUG) {
                mc.player.displayClientMessage(Component.literal(
                        "[HorrorMod] музыка запущена, расстояние " + (int) ClientFear.nearestDist + " блоков"), false);
            }
        }
    }

    @Mod.EventBusSubscriber(modid = HorrorMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class RendererModEvents {
        @SubscribeEvent
        public static void registerRenderers(EntityRenderersEvent.RegisterRenderers e) {
            e.registerEntityRenderer(HorrorMod.STALKER.get(), StalkerRenderer::new);
        }
    }
}
