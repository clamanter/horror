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
    public static final boolean DEBUG = false;
    public static final String VERSION = "1.5.0";

    private static ChaseSoundInstance chase;
    private static boolean announced;
    /** Пауза до следующей фразы монстра в чате (тики). */
    private static int phraseCooldown = 0;

    @Mod.EventBusSubscriber(modid = HorrorMod.MODID, value = Dist.CLIENT)
    public static class MusicForgeEvents {
        @SubscribeEvent
        public static void onClientTickMusic(TickEvent.ClientTickEvent e) {
            if (e.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null) {
                chase = null; announced = false; ClientFear.nearestDist = Double.MAX_VALUE; ClientFear.chasing = false; return;
            }

            if (DEBUG && !announced) {
                announced = true;
                mc.player.displayClientMessage(Component.literal("[HorrorMod " + VERSION + "] мод загружен"), false);
            }

            // расстояние до ближайшего монстра (для музыки и виньетки)
            double best = Double.MAX_VALUE;
            int nearestVariant = 0;
            boolean nearestChasing = false;
            for (StalkerEntity s : mc.level.getEntitiesOfClass(StalkerEntity.class,
                    mc.player.getBoundingBox().inflate(ChaseSoundInstance.HEAR_DISTANCE))) {
                double dd = s.distanceToSqr(mc.player);
                if (dd < best) { best = dd; nearestVariant = s.getVariant(); nearestChasing = s.isChasing(); }
            }

            // фразы в чате: пока монстр гонится и он ближе 40 блоков
            if (phraseCooldown > 0) phraseCooldown--;
            if (nearestChasing && best < 40.0D * 40.0D && phraseCooldown <= 0 && !ClientScare.isActive()) {
                mc.player.displayClientMessage(
                        Phrases.chat(nearestVariant, Phrases.random(nearestVariant, mc.player.getRandom())), false);
                phraseCooldown = 100 + mc.player.getRandom().nextInt(100);
            }
            ClientFear.nearestDist = best == Double.MAX_VALUE ? best : Math.sqrt(best);
            ClientFear.chasing = nearestChasing;

            if (chase != null && !mc.getSoundManager().isActive(chase)) chase = null;   // доиграл/остановлен
            if (chase != null || best == Double.MAX_VALUE || ClientScare.isActive()) return;

            // музыка играет всегда, пока монстр рядом (до 64 блоков); громкость — по расстоянию
            chase = new ChaseSoundInstance(ChaseSoundInstance.volumeFor(ClientFear.nearestDist), nearestVariant);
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
