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

    /** Звуки одинаковые для всех персонажей (оригинальные spawn/chase/scream). */
    public static SoundEvent spawnSound(int variant) { return SPAWN_SOUND.get(); }
    public static SoundEvent chaseSound(int variant) { return CHASE_SOUND.get(); }
    public static SoundEvent screamSound(int variant) { return SCREAM_SOUND.get(); }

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
