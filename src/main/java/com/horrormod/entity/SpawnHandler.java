package com.horrormod.entity;

import com.horrormod.HorrorMod;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Arrays;

@Mod.EventBusSubscriber(modid = HorrorMod.MODID)
public class SpawnHandler {
    /** Раз в секунду шанс 1/SPAWN_CHANCE, что монстр появится (300 = в среднем раз в 5 минут). */
    private static final int SPAWN_CHANCE = 300;

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof ServerPlayer sp)) return;
        if (sp.tickCount % 20 != 0 || sp.isCreative() || sp.isSpectator()) return;
        if (sp.getRandom().nextInt(SPAWN_CHANCE) != 0) return;
        spawn(sp, -1, 24, 32, false);
    }

    /**
     * @param variant номер монстра (-1 = случайный)
     * @param force   true — появиться, даже если рядом уже есть монстр
     */
    public static boolean spawn(ServerPlayer player, int variant, int minDist, int maxDist, boolean force) {
        ServerLevel level = player.serverLevel();
        if (!force && !level.getEntitiesOfClass(StalkerEntity.class, player.getBoundingBox().inflate(128)).isEmpty()) {
            return false;
        }

        double angle = player.getRandom().nextDouble() * Math.PI * 2;
        double dist = minDist + player.getRandom().nextInt(Math.max(1, maxDist - minDist + 1));
        int x = (int) (player.getX() + Math.cos(angle) * dist);
        int z = (int) (player.getZ() + Math.sin(angle) * dist);
        BlockPos pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));

        StalkerEntity mob = HorrorMod.STALKER.get().create(level);
        if (mob == null) return false;
        mob.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, player.getRandom().nextFloat() * 360F, 0F);
        mob.setVariant(variant >= 0 ? variant : player.getRandom().nextInt(StalkerEntity.VARIANTS));
        mob.setTarget(player);
        level.addFreshEntity(mob);

        // звук появления (teleport), слышно примерно на 64 блока
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(),
                HorrorMod.spawnSound(mob.getVariant()), SoundSource.HOSTILE, 4.0F, 1.0F);
        return true;
    }

    private static int runSpawn(CommandSourceStack src, String name) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        int variant = -1;
        if (name != null) {
            variant = Arrays.asList(StalkerEntity.NAMES).indexOf(name);
            if (variant < 0) {
                src.sendFailure(Component.literal("Неизвестный монстр. Доступно: " + String.join(", ", StalkerEntity.NAMES)));
                return 0;
            }
        }
        // "неподалёку": 14-22 блока от игрока, монстр сразу пойдёт искать укрытие
        spawn(p, variant, 14, 22, true);
        src.sendSuccess(() -> Component.literal("Монстр появился неподалёку"), false);
        return Command.SINGLE_SUCCESS;
    }

    /**
     *  /horror spawn            — случайный монстр неподалёку
     *  /horror spawn <имя>      — конкретный монстр (big_face, boar_tree, hamster, kazakh, nivea, shirtless)
     *  /horror clear            — убрать всех монстров в мире
     *  (нужны права оператора; монстр не трогает игроков в креативе — для теста играйте в выживании)
     */
    @SubscribeEvent
    public static void onCommands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("horror")
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("spawn")
                        .executes(ctx -> runSpawn(ctx.getSource(), null))
                        .then(Commands.argument("monster", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(StalkerEntity.NAMES, b))
                                .executes(ctx -> runSpawn(ctx.getSource(), StringArgumentType.getString(ctx, "monster")))))
                .then(Commands.literal("clear").executes(ctx -> {
                    int n = 0;
                    for (StalkerEntity s : ctx.getSource().getLevel()
                            .getEntities(EntityTypeTest.forClass(StalkerEntity.class), en -> true)) {
                        s.discard();
                        n++;
                    }
                    final int count = n;
                    ctx.getSource().sendSuccess(() -> Component.literal("Убрано монстров: " + count), false);
                    return count;
                })));
    }
}
