package com.horrormod.client;

import com.horrormod.HorrorMod;
import com.horrormod.entity.StalkerEntity;
import com.horrormod.network.Network;
import com.horrormod.network.ScareEndPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Полноэкранный скример: картинка наезжает на игрока, остальные звуки заглушены, крик на полной. */
public class ClientScare {
    private static int variant = -1;
    private static int ticksLeft = 0;
    private static final RandomSource RNG = RandomSource.create();

    public static boolean isActive() { return ticksLeft > 0; }

    public static void start(int v) {
        variant = Math.floorMod(v, Textures.NAMES.length);
        ticksLeft = StalkerEntity.SCARE_TICKS;
        muteEverythingExceptScream();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.displayClientMessage(Phrases.chat(variant, Phrases.random(variant, RNG)), false);
        }
    }

    /** Останавливает звуки всех категорий, кроме VOICE (там играет крик) и MASTER. */
    private static void muteEverythingExceptScream() {
        Minecraft mc = Minecraft.getInstance();
        for (SoundSource src : SoundSource.values()) {
            if (src != SoundSource.VOICE && src != SoundSource.MASTER) {
                mc.getSoundManager().stop(null, src);
            }
        }
    }

    @Mod.EventBusSubscriber(modid = HorrorMod.MODID, value = Dist.CLIENT)
    public static class ScareForgeEvents {
        @SubscribeEvent
        public static void onClientTickScare(TickEvent.ClientTickEvent e) {
            if (e.phase != TickEvent.Phase.END || ticksLeft <= 0) return;
            muteEverythingExceptScream();                // новые звуки (шаги, ветер) тоже глушим
            if (--ticksLeft == 0) {
                Network.CHANNEL.sendToServer(new ScareEndPacket());   // сервер убивает игрока сразу
            }
        }
    }

    @Mod.EventBusSubscriber(modid = HorrorMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class ScareModEvents {
        @SubscribeEvent
        public static void registerScareOverlay(RegisterGuiOverlaysEvent e) {
            e.registerAboveAll("scare", (gui, g, partialTick, sw, sh) -> render(g, partialTick, sw, sh));
        }
    }

    private static void render(GuiGraphics g, float partialTick, int sw, int sh) {
        if (ticksLeft <= 0 || variant < 0) return;
        g.fill(0, 0, sw, sh, 0xFF000000);

        // t: 0 -> 1 за время скримера; квадрат даёт плавный старт и резкий рывок к концу
        float t = Mth.clamp((StalkerEntity.SCARE_TICKS - ticksLeft + partialTick) / StalkerEntity.SCARE_TICKS, 0F, 1F);
        float zoom = 0.55F + 1.65F * t * t;

        int tw = Textures.W[variant], th = Textures.H[variant];
        float base = Math.min(sw / (float) tw, sh / (float) th);
        int w = (int) (tw * base * zoom), h = (int) (th * base * zoom);

        int shake = 2 + (int) (10 * t);
        int x = (sw - w) / 2 + RNG.nextInt(shake * 2 + 1) - shake;
        int y = (sh - h) / 2 + RNG.nextInt(shake * 2 + 1) - shake;
        g.blit(Textures.gui(variant), x, y, w, h, 0, 0, tw, th, tw, th);
    }
}
