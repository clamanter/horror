package com.horrormod.entity;

import com.horrormod.network.Network;
import com.horrormod.network.ScarePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import javax.annotation.Nullable;
import net.minecraftforge.network.PacketDistributor;

public class StalkerEntity extends Monster {
    /** Сколько тиков длится скример до смерти (60 тиков = 3 секунды). */
    public static final int SCARE_TICKS = 60;
    /** Через сколько тиков монстр исчезает, если никого не догнал (5 минут). */
    public static final int MAX_LIFETIME = 6000;
    /** С какого расстояния (в блоках) монстр "поймал" игрока. */
    public static final double CATCH_DISTANCE = 1.8D;

    /** Имена монстров = имена PNG-файлов. Порядок должен совпадать с Textures.W/H/WORLD_HEIGHT. */
    public static final String[] NAMES = {"big_face", "boar_tree", "hamster", "kazakh", "nivea", "shirtless"};
    public static final int VARIANTS = NAMES.length;

    /** Ближе этого расстояния (блоки) монстр выходит из укрытия и бежит за игроком. */
    public static final double TRIGGER_DIST = 9.0D;
    /** Если игрок смотрит на монстра дольше SPOT_TICKS и ближе SPOT_DIST — монстр бросается в погоню. */
    public static final double SPOT_DIST = 24.0D;
    public static final int SPOT_TICKS = 50;
    /** Как часто (тики) монстр, пока его не видно, перебегает в укрытие поближе к игроку. */
    public static final int APPROACH_INTERVAL = 140;
    private static final int COVER_SAMPLES = 28;
    private static final EntityDataAccessor<Integer> VARIANT =
            SynchedEntityData.defineId(StalkerEntity.class, EntityDataSerializers.INT);

    private ServerPlayer victim;
    private int scareTimer = -1;

    private boolean chasing = false;
    private int seenTicks = 0;
    private int hideTimer = 0;
    @Nullable
    private Vec3 cover;

    public StalkerEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 20.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.26D)   // быстрее ходьбы игрока, но медленнее бега (спринтом можно убежать)
                .add(Attributes.FOLLOW_RANGE, 64.0D);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(VARIANT, 0);
    }

    public int getVariant() { return this.entityData.get(VARIANT); }
    public void setVariant(int v) { this.entityData.set(VARIANT, Math.floorMod(v, VARIANTS)); }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Variant", getVariant());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setVariant(tag.getInt("Variant"));
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, false));
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();

        if (this.tickCount > MAX_LIFETIME && scareTimer < 0) {
            this.discard();
            return;
        }

        // Идёт скример: монстр стоит рядом, через SCARE_TICKS игрок умирает
        if (scareTimer >= 0) {
            if (victim == null || !victim.isAlive() || victim.hasDisconnected()) {
                this.discard();
                return;
            }
            this.getNavigation().stop();
            this.getLookControl().setLookAt(victim);
            if (++scareTimer >= SCARE_TICKS) {
                victim.hurt(this.damageSources().genericKill(), Float.MAX_VALUE);
                this.discard();
            }
            return;
        }

        ServerPlayer sp = null;
        if (this.getTarget() instanceof ServerPlayer p && p.isAlive() && !p.isCreative() && !p.isSpectator()) {
            sp = p;
        }
        if (sp == null) {
            this.setTarget(null);
            this.getNavigation().stop();
            return;
        }

        if (chasing) {
            // Погоня
            this.getNavigation().moveTo(sp, 1.0D);
            if (this.distanceToSqr(sp) <= CATCH_DISTANCE * CATCH_DISTANCE) {
                startScare(sp);
            }
        } else {
            hideLogic(sp);
        }
    }

    // ---------- Прятки за деревьями и блоками ----------

    private void hideLogic(ServerPlayer sp) {
        double d = Math.sqrt(this.distanceToSqr(sp));
        if (d < TRIGGER_DIST) { chasing = true; return; }

        boolean seen = isSeenBy(sp);
        seenTicks = seen ? seenTicks + 1 : Math.max(0, seenTicks - 1);
        if (seen && d < SPOT_DIST && seenTicks > SPOT_TICKS) { chasing = true; return; }

        if (seen) {
            // заметили — быстро прячемся за ближайшее укрытие
            if (this.tickCount % 5 == 0) goToCover(sp, false);
        } else {
            // не видят — стоим за укрытием, время от времени перебегаем поближе
            if (++hideTimer > APPROACH_INTERVAL) {
                hideTimer = 0;
                goToCover(sp, true);
            }
        }
    }

    /** Видит ли игрок монстра: монстр в поле зрения и между ними нет блоков. */
    private boolean isSeenBy(ServerPlayer sp) {
        Vec3 to = this.getEyePosition().subtract(sp.getEyePosition());
        if (to.lengthSqr() < 1.0E-4) return true;
        return sp.getViewVector(1.0F).dot(to.normalize()) > 0.5D && sp.hasLineOfSight(this);
    }

    /** Закрыта ли точка (ноги/середина/голова) от глаз игрока блоками (деревья, стены, холмы). */
    private boolean hiddenFrom(Vec3 eye, Vec3 feet, ServerPlayer viewer) {
        for (double h : new double[]{0.4D, 1.0D, 1.7D}) {
            Vec3 t = feet.add(0, h, 0);
            ClipContext ctx = new ClipContext(eye, t, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, viewer);
            if (this.level().clip(ctx).getType() == HitResult.Type.MISS) return false;
        }
        return true;
    }

    /**
     * Ищет укрытие рядом с монстром, которое не видно игроку, и бежит туда.
     * approach=true — укрытие должно быть ближе к игроку, чем сейчас (подкрадывается от дерева к дереву).
     */
    private void goToCover(ServerPlayer sp, boolean approach) {
        ServerLevel lvl = (ServerLevel) this.level();
        Vec3 eye = sp.getEyePosition();
        double curDist = Math.sqrt(this.distanceToSqr(sp));
        Vec3 best = null;
        double bestScore = Double.MAX_VALUE;

        for (int i = 0; i < COVER_SAMPLES; i++) {
            double ang = this.random.nextDouble() * Math.PI * 2;
            double r = 3.0D + this.random.nextDouble() * 10.0D;
            int x = Mth.floor(this.getX() + Math.cos(ang) * r);
            int z = Mth.floor(this.getZ() + Math.sin(ang) * r);
            BlockPos g = lvl.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
            Vec3 p = new Vec3(x + 0.5D, g.getY(), z + 0.5D);

            double pd = p.distanceTo(sp.position());
            if (pd < TRIGGER_DIST + 3.0D) continue;                   // не подходить вплотную из укрытия
            if (approach ? pd >= curDist - 1.0D : pd > curDist + 8.0D) continue;
            if (!hiddenFrom(eye, p, sp)) continue;

            Path path = this.getNavigation().createPath(g, 0);
            if (path == null || !path.canReach()) continue;

            double score = approach ? pd : pd + p.distanceTo(this.position()) * 0.5D;
            if (score < bestScore) { bestScore = score; best = p; }
        }

        if (best != null) {
            this.cover = best;
            this.getNavigation().moveTo(best.x, best.y, best.z, 1.3D);
        }
    }

    private void startScare(ServerPlayer sp) {
        this.victim = sp;
        this.scareTimer = 0;
        // игрок не может убежать во время скримера
        sp.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SCARE_TICKS + 10, 10, false, false));
        sp.addEffect(new MobEffectInstance(MobEffects.JUMP, SCARE_TICKS + 10, 128, false, false));
        Network.CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new ScarePacket(getVariant()));
    }

    // Монстра нельзя убить (кроме команды /kill и пустоты)
    @Override
    public boolean hurt(DamageSource source, float amount) {
        return source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && super.hurt(source, amount);
    }

    @Override
    public boolean isPushable() { return false; }

    @Override
    public boolean removeWhenFarAway(double dist) { return true; }
}
