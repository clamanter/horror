package com.horrormod.client;

import com.horrormod.HorrorMod;
import com.horrormod.entity.StalkerEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/** Звук погони: зациклен, громкость растёт по мере приближения монстра. */
public class ChaseSoundInstance extends AbstractTickableSoundInstance {
    /** Дальше этого расстояния (блоки) звук не слышен вообще. */
    public static final float HEAR_DISTANCE = 48.0F;
    private static final float MIN_VOLUME = 0.02F;

    public ChaseSoundInstance() {
        super(HorrorMod.CHASE_SOUND.get(), SoundSource.HOSTILE, SoundInstance.createUnseededRandom());
        this.looping = true;
        this.delay = 0;
        this.volume = MIN_VOLUME;
        this.relative = true;                       // звучит "в голове", не привязан к позиции
        this.attenuation = SoundInstance.Attenuation.NONE;
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) { stop(); return; }

        StalkerEntity nearest = null;
        double best = Double.MAX_VALUE;
        for (StalkerEntity s : mc.level.getEntitiesOfClass(StalkerEntity.class,
                mc.player.getBoundingBox().inflate(HEAR_DISTANCE))) {
            double d = s.distanceToSqr(mc.player);
            if (d < best) { best = d; nearest = s; }
        }
        if (nearest == null) { stop(); return; }

        float closeness = 1.0F - (float) Math.sqrt(best) / HEAR_DISTANCE;   // 0 далеко ... 1 рядом
        closeness = Mth.clamp(closeness, 0.0F, 1.0F);
        this.volume = Mth.clamp(closeness * closeness, MIN_VOLUME, 1.0F);   // квадрат — нарастает к концу
        this.pitch = 1.0F;
    }
}
