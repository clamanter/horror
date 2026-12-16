package com.horrormod;

import com.horrormod.entity.StalkerEntity;
import com.horrormod.network.Network;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.List;

@Mod(HorrorMod.MODID)
public class HorrorMod {
    public static final String MODID = "horrormod";

    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MODID);
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, MODID);

    public static final RegistryObject<EntityType<StalkerEntity>> STALKER = ENTITIES.register("stalker",
            () -> EntityType.Builder.of(StalkerEntity::new, MobCategory.MONSTER)
                    .sized(0.8F, 2.0F)
                    .clientTrackingRange(16)
                    .build("stalker"));

    /** Звук появления монстра (teleport). */
    public static final RegistryObject<SoundEvent> SPAWN_SOUND = SOUNDS.register("spawn",
            () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(MODID, "spawn")));
    /** Звук погони (game over), громкость зависит от расстояния. */
    public static final RegistryObject<SoundEvent> CHASE_SOUND = SOUNDS.register("chase",
            () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(MODID, "chase")));

    /** Крик скримера. */
    public static final RegistryObject<SoundEvent> SCREAM_SOUND = SOUNDS.register("scream",
            () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(MODID, "scream")));

    /** Свои звуки у каждого персонажа (индекс = номер варианта). */
    private static final List<RegistryObject<SoundEvent>> SPAWN_SOUNDS = new ArrayList<>();
    private static final List<RegistryObject<SoundEvent>> CHASE_SOUNDS = new ArrayList<>();
    private static final List<RegistryObject<SoundEvent>> SCREAM_SOUNDS = new ArrayList<>();

    static {
        for (String n : Characters.NAMES) {
            SPAWN_SOUNDS.add(sound("spawn_" + n));
            CHASE_SOUNDS.add(sound("chase_" + n));
            SCREAM_SOUNDS.add(sound("scream_" + n));
        }
    }

    private static RegistryObject<SoundEvent> sound(String id) {
        return SOUNDS.register(id, () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(MODID, id)));
    }

    public static SoundEvent spawnSound(int variant) { return SPAWN_SOUNDS.get(Math.floorMod(variant, SPAWN_SOUNDS.size())).get(); }
    public static SoundEvent chaseSound(int variant) { return CHASE_SOUNDS.get(Math.floorMod(variant, CHASE_SOUNDS.size())).get(); }
    public static SoundEvent screamSound(int variant) { return SCREAM_SOUNDS.get(Math.floorMod(variant, SCREAM_SOUNDS.size())).get(); }

    public HorrorMod() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ENTITIES.register(bus);
        SOUNDS.register(bus);
        bus.addListener(this::commonSetup);
    }

    private void commonSetup(FMLCommonSetupEvent e) {
        e.enqueueWork(Network::register);
    }
}
