package com.horrormod.client;

import com.horrormod.HorrorMod;
import com.horrormod.entity.StalkerEntity;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.util.List;

public class ClientEvents {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static ChaseSoundInstance chase;

    @Mod.EventBusSubscriber(modid = HorrorMod.MODID, value = Dist.CLIENT)
    public static class ForgeEvents {
        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent e) {
            if (e.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null) { chase = null; return; }
            if (chase != null && !mc.getSoundManager().isActive(chase)) chase = null;   // доиграл/остановлен
            if (chase != null) return;

            List<StalkerEntity> near = mc.level.getEntitiesOfClass(StalkerEntity.class,
                    mc.player.getBoundingBox().inflate(ChaseSoundInstance.HEAR_DISTANCE));
            if (near.isEmpty()) return;

            double best = Double.MAX_VALUE;
            for (StalkerEntity s : near) best = Math.min(best, s.distanceToSqr(mc.player));
            chase = new ChaseSoundInstance(ChaseSoundInstance.volumeFor(Math.sqrt(best)));
            mc.getSoundManager().play(chase);
            LOGGER.info("[horrormod] chase sound started, monster distance {}", Math.sqrt(best));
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
