package com.horrormod.client;

import com.horrormod.HorrorMod;
import net.minecraft.resources.ResourceLocation;

/** Список картинок. Чтобы заменить картинку — подмени PNG с тем же именем (или поменяй размеры тут). */
public class Textures {
    public static final String[] NAMES = com.horrormod.entity.StalkerEntity.NAMES;
    // размеры PNG в пикселях
    public static final int[] W = {720, 558, 310, 1170, 736, 720, 708, 464, 415};
    public static final int[] H = {720, 648, 459, 902, 529, 672, 639, 641, 441};
    // высота монстра в мире, в блоках
    public static final float[] WORLD_HEIGHT = {2.0F, 2.2F, 1.8F, 2.0F, 1.6F, 2.0F, 1.6F, 1.5F, 2.2F};

    public static ResourceLocation entity(int v) {
        return new ResourceLocation(HorrorMod.MODID, "textures/entity/" + NAMES[v] + ".png");
    }
    public static ResourceLocation gui(int v) {
        return new ResourceLocation(HorrorMod.MODID, "textures/gui/" + NAMES[v] + ".png");
    }
}
