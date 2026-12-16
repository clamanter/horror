package com.horrormod.client;

import com.horrormod.HorrorMod;
import com.horrormod.entity.StalkerEntity;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Эффект страха: тёмные края экрана, чем ближе монстр — тем сильнее, с пульсацией как сердцебиение. */
public class ClientFear {
    private static final ResourceLocation VIGNETTE = new ResourceLocation(HorrorMod.MODID, "textures/gui/vignette.png");
    /** С какого расстояния (блоки) эффект начинает появляться. */
    public static final double FEAR_DISTANCE = 40.0D;
    private static final float MAX_ALPHA = 0.9F;

    /** Расстояние до ближайшего монстра, обновляется каждый тик в ClientEvents. */
    public static double nearestDist = Double.MAX_VALUE;
    /** Гонится ли ближайший монстр за игроком прямо сейчас (для глитч-эффектов). */
    public static boolean chasing = false;
    private static float shown = 0F;

    @Mod.EventBusSubscriber(modid = HorrorMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class FearModEvents {
        @SubscribeEvent
        public static void registerFearOverlay(RegisterGuiOverlaysEvent e) {
            e.registerAboveAll("fear", (gui, g, partialTick, sw, sh) -> render(g, sw, sh));
        }
    }

    private static void render(GuiGraphics g, int sw, int sh) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || ClientScare.isActive()) return;

        float target = (float) Mth.clamp(1.0D - nearestDist / FEAR_DISTANCE, 0.0D, 1.0D);
        shown += (target - shown) * 0.05F;                       // плавно нарастает и спадает
        if (shown < 0.01F) return;

        // сердцебиение: чем ближе монстр, тем чаще
        double speed = 3.0D + 6.0D * shown;
        float pulse = 0.88F + 0.12F * (float) Math.sin(System.currentTimeMillis() / 1000.0D * speed);
        float alpha = Mth.clamp(MAX_ALPHA * (float) Math.pow(shown, 1.2D) * pulse, 0F, 1F);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1F, 1F, 1F, alpha);
        g.blit(VIGNETTE, 0, 0, sw, sh, 0, 0, 256, 256, 256, 256);
        RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        RenderSystem.disableBlend();
    }
}
