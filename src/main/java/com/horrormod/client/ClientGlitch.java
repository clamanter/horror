package com.horrormod.client;

import com.horrormod.HorrorMod;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Эффекты «поехавшей крыши» во время погони: глитч-полосы с цветным сдвигом, помехи, строчная развёртка,
 * короткие вспышки лиц монстров, белые вспышки и шёпот-надписи. Чем ближе монстр — тем сильнее.
 * ВНИМАНИЕ: эффект содержит мигание. Чтобы выключить — поставь ENABLED = false.
 */
public class ClientGlitch {
    public static final boolean ENABLED = true;
    /** С какого расстояния (блоки) глитчи начинают появляться. */
    public static final double GLITCH_DISTANCE = 40.0D;

    private static final RandomSource RNG = RandomSource.create();
    private static final String[] WHISPERS = {
            "ОН ЗА ТОБОЙ", "НЕ ОБОРАЧИВАЙСЯ", "БЕГИ", "Я ВИЖУ ТЕБЯ", "ТЫ УЖЕ МЁРТВ",
            "ОНИ В СТЕНАХ", "ТЫ НЕ ОДИН", "ОНИ ВСЕ СМОТРЯТ", "ПОЧЕМУ ТЫ НЕ СПИШЬ", "ТЕБЯ НЕТ"
    };
    private static final int[] COLORS = {0x00FFFF, 0xFF0040, 0xFFFF00, 0xFFFFFF, 0x000000, 0xFF00FF};

    private static final int MAX_BARS = 16;
    private static float shown = 0F;

    // глитч-полосы (доли экрана), обновляются каждые 1-3 тика
    private static int barCount = 0, regenTimer = 0;
    private static final float[] barY = new float[MAX_BARS], barH = new float[MAX_BARS],
            barX = new float[MAX_BARS], barW = new float[MAX_BARS];
    private static final int[] barColor = new int[MAX_BARS];

    // вспышка лица монстра
    private static int flashTicks = 0, flashVariant = 0;
    private static float flashX, flashY, flashScale, flashAlpha;
    // белая вспышка
    private static int whiteFlash = 0;
    // надпись-шёпот
    private static int textTicks = 0, textIdx = 0;
    private static float textX, textY, textScale;

    @Mod.EventBusSubscriber(modid = HorrorMod.MODID, value = Dist.CLIENT)
    public static class GlitchForgeEvents {
        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent e) {
            if (e.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            float target = 0F;
            if (ENABLED && mc.player != null && ClientFear.chasing && !ClientScare.isActive()) {
                target = (float) Mth.clamp(1.0D - ClientFear.nearestDist / GLITCH_DISTANCE, 0.2D, 1.0D);
            }
            shown += (target - shown) * 0.08F;
            if (shown < 0.02F) { shown = 0F; flashTicks = 0; whiteFlash = 0; textTicks = 0; return; }

            // полосы
            if (--regenTimer <= 0) {
                regenTimer = 1 + RNG.nextInt(3);
                barCount = 1 + (int) (shown * (MAX_BARS - 1) * RNG.nextFloat());
                for (int i = 0; i < barCount; i++) {
                    barY[i] = RNG.nextFloat(); barH[i] = RNG.nextFloat();
                    barX[i] = RNG.nextFloat(); barW[i] = RNG.nextFloat();
                    barColor[i] = COLORS[RNG.nextInt(COLORS.length)];
                }
            }
            // вспышка лица случайного монстра
            if (flashTicks > 0) flashTicks--;
            else if (RNG.nextFloat() < 0.012F + 0.05F * shown) {
                flashTicks = 2 + RNG.nextInt(4);
                flashVariant = RNG.nextInt(Textures.NAMES.length);
                flashX = RNG.nextFloat(); flashY = RNG.nextFloat();
                flashScale = 0.25F + RNG.nextFloat() * 0.4F;
                flashAlpha = (0.25F + RNG.nextFloat() * 0.35F) * (0.5F + 0.5F * shown);
            }
            // белая вспышка
            if (whiteFlash > 0) whiteFlash--;
            else if (RNG.nextFloat() < 0.01F * shown) whiteFlash = 1 + RNG.nextInt(2);
            // шёпот
            if (textTicks > 0) textTicks--;
            else if (RNG.nextFloat() < 0.01F + 0.025F * shown) {
                textTicks = 8 + RNG.nextInt(14);
                textIdx = RNG.nextInt(WHISPERS.length);
                textX = 0.1F + RNG.nextFloat() * 0.6F; textY = 0.1F + RNG.nextFloat() * 0.8F;
                textScale = 1.5F + RNG.nextFloat() * 2.5F;
            }
        }
    }

    @Mod.EventBusSubscriber(modid = HorrorMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class GlitchModEvents {
        @SubscribeEvent
        public static void registerGlitchOverlay(RegisterGuiOverlaysEvent e) {
            e.registerAboveAll("glitch", (gui, g, partialTick, sw, sh) -> render(g, sw, sh));
        }
    }

    private static int argb(float alpha, int rgb) {
        return (Mth.clamp((int) (alpha * 255F), 0, 255) << 24) | (rgb & 0xFFFFFF);
    }

    private static void render(GuiGraphics g, int sw, int sh) {
        Minecraft mc = Minecraft.getInstance();
        if (!ENABLED || shown < 0.02F || mc.player == null || ClientScare.isActive()) return;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        // кровавый оттенок, пульсирует
        float pulse = 0.5F + 0.5F * (float) Math.sin(System.currentTimeMillis() / 140.0D);
        g.fill(0, 0, sw, sh, argb(0.05F + 0.12F * shown * pulse, 0x800000));

        // строчная развёртка
        int lineA = argb(0.10F + 0.10F * shown, 0x000000);
        for (int y = 0; y < sh; y += 4) g.fill(0, y, sw, y + 1, lineA);

        // глитч-полосы с хроматическим сдвигом (красная и голубая копии со смещением)
        for (int i = 0; i < barCount; i++) {
            int y = (int) (barY[i] * sh);
            int h = 2 + (int) (barH[i] * sh * 0.05F * (0.3F + shown));
            int x = (int) (barX[i] * sw * 0.5F);
            int w = (int) (sw * (0.25F + 0.75F * barW[i]));
            float a = 0.12F + 0.30F * shown;
            int off = 2 + (int) (6 * shown);
            g.fill(x + off, y, x + w + off, y + h, argb(a, 0xFF0030));
            g.fill(x - off, y, x + w - off, y + h, argb(a, 0x00FFFF));
            g.fill(x, y, x + w, y + h, argb(a * 0.7F, barColor[i]));
        }

        // помехи (зерно)
        int specks = (int) (80 * shown);
        for (int i = 0; i < specks; i++) {
            int x = RNG.nextInt(sw), y = RNG.nextInt(sh), sz = 1 + RNG.nextInt(3);
            int c = RNG.nextBoolean() ? 0xFFFFFF : 0x202020;
            g.fill(x, y, x + sz, y + sz, argb(0.25F + 0.3F * shown, c));
        }

        // лицо монстра на долю секунды
        if (flashTicks > 0) {
            int v = flashVariant;
            int tw = Textures.W[v], th = Textures.H[v];
            float base = sh * flashScale / th;
            int w = (int) (tw * base), h = (int) (th * base);
            int x = (int) ((sw - w) * flashX) + RNG.nextInt(7) - 3;
            int y = (int) ((sh - h) * flashY) + RNG.nextInt(7) - 3;
            RenderSystem.setShaderColor(1F, 1F, 1F, flashAlpha);
            g.blit(Textures.gui(v), x, y, w, h, 0, 0, tw, th, tw, th);
            RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        }

        // белая вспышка
        if (whiteFlash > 0) g.fill(0, 0, sw, sh, argb(0.18F + 0.12F * shown, 0xFFFFFF));

        // шёпот-надпись
        if (textTicks > 0) {
            String t = WHISPERS[textIdx];
            int jitter = RNG.nextInt(5) - 2;
            g.pose().pushPose();
            g.pose().translate(textX * sw + jitter, textY * sh, 0);
            g.pose().scale(textScale, textScale, 1F);
            g.drawString(mc.font, t, 0, 0, argb(0.35F + 0.35F * shown, 0xB00000));
            g.pose().popPose();
        }

        RenderSystem.disableBlend();
    }
}
