package com.horrormod.client;

import com.horrormod.HorrorMod;
import com.horrormod.entity.StalkerEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Полноэкранный скример (картинка на весь экран с тряской). */
public class ClientScare {
    private static int variant = -1;
    private static int ticksLeft = 0;
    private static final RandomSource RNG = RandomSource.create();

    public static void start(int v) {
        variant = Math.floorMod(v, Textures.NAMES.length);
        ticksLeft = StalkerEntity.SCARE_TICKS;
    }

    @Mod.EventBusSubscriber(modid = HorrorMod.MODID, value = Dist.CLIENT)
    public static class ForgeEvents {
        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent e) {
            if (e.phase == TickEvent.Phase.END && ticksLeft > 0) ticksLeft--;
        }
    }

    @Mod.EventBusSubscriber(modid = HorrorMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class ModEvents {
        @SubscribeEvent
        public static void overlays(RegisterGuiOverlaysEvent e) {
            e.registerAboveAll("scare", (gui, g, partialTick, sw, sh) -> render(g, sw, sh));
        }
    }

    private static void render(GuiGraphics g, int sw, int sh) {
        if (ticksLeft <= 0 || variant < 0) return;
        g.fill(0, 0, sw, sh, 0xFF000000);

        int tw = Textures.W[variant], th = Textures.H[variant];
        float scale = Math.min(sw / (float) tw, sh / (float) th);
        int w = (int) (tw * scale), h = (int) (th * scale);
        int shake = 6;
        int x = (sw - w) / 2 + RNG.nextInt(shake * 2 + 1) - shake;
        int y = (sh - h) / 2 + RNG.nextInt(shake * 2 + 1) - shake;
        g.blit(Textures.gui(variant), x, y, w, h, 0, 0, tw, th, tw, th);
    }
}
