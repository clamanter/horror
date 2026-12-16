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
    public static final float HEAR_DISTANCE = 64.0F;
    /** Тише этого звук не опускается, пока монстр в зоне слышимости. */
    private static final float MIN_VOLUME = 0.05F;

    public ChaseSoundInstance(float startVolume) {
        super(HorrorMod.CHASE_SOUND.get(), SoundSource.MASTER, SoundInstance.createUnseededRandom());
        this.looping = true;
        this.delay = 0;
        this.volume = startVolume;
        this.pitch = 1.0F;
        this.relative = true;                       // звучит "в голове", не привязан к позиции
        this.attenuation = SoundInstance.Attenuation.NONE;
    }

    /** Громкость по расстоянию: далеко — тихо, вплотную — максимум. */
    public static float volumeFor(double distance) {
        float closeness = Mth.clamp(1.0F - (float) distance / HEAR_DISTANCE, 0.0F, 1.0F);
        return Mth.clamp(MIN_VOLUME + (1.0F - MIN_VOLUME) * (float) Math.pow(closeness, 1.5D), MIN_VOLUME, 1.0F);
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || ClientScare.isActive()) { stop(); return; }

        double best = Double.MAX_VALUE;
        for (StalkerEntity s : mc.level.getEntitiesOfClass(StalkerEntity.class,
                mc.player.getBoundingBox().inflate(HEAR_DISTANCE))) {
            best = Math.min(best, s.distanceToSqr(mc.player));
        }
        if (best == Double.MAX_VALUE) { stop(); return; }

        this.volume = volumeFor(Math.sqrt(best));
    }
}
