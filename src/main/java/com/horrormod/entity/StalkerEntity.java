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
import net.minecraft.sounds.SoundSource;
import com.horrormod.HorrorMod;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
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
    public static final int SCARE_TICKS = 70;
    /** Через сколько тиков монстр исчезает, если никого не догнал (5 минут). */
    public static final int MAX_LIFETIME = 6000;
    /** С какого расстояния (в блоках) монстр "поймал" игрока. */
    public static final double CATCH_DISTANCE = 1.8D;

    /** Имена монстров = имена PNG-файлов. Порядок должен совпадать с Textures.W/H/WORLD_HEIGHT. */
    public static final String[] NAMES = {"big_face", "boar_tree", "hamster", "kazakh", "nivea", "shirtless", "microwave", "cat", "blue_king"};
    public static final int VARIANTS = NAMES.length;

    /** Ближе этого расстояния (блоки) монстр выходит из укрытия и бежит за игроком. */
    public static final double TRIGGER_DIST = 9.0D;
    /** Если игрок смотрит на монстра дольше SPOT_TICKS и ближе SPOT_DIST — монстр бросается в погоню. */
    public static final double SPOT_DIST = 24.0D;
    public static final int SPOT_TICKS = 50;
    /** Как часто (тики) монстр, пока его не видно, перебегает в укрытие поближе к игроку. */
    public static final int APPROACH_INTERVAL = 140;
    private static final int COVER_SAMPLES = 28;
    /** Во время погони при прямой видимости монстр делает рывок: скорость x LUNGE_MULT. */
    private static final double LUNGE_MULT = 1.0D;
    /** Если игрок дальше (блоки) — монстр теряет его и снова прячется. */
    private static final double LOSE_DIST = 90.0D;
    /** Если монстр отстал дальше (блоки) или застрял — он телепортируется поближе к игроку (за укрытие). */
    private static final double RELOCATE_DIST = 45.0D;
    private static final EntityDataAccessor<Integer> VARIANT =
            SynchedEntityData.defineId(StalkerEntity.class, EntityDataSerializers.INT);
    /** Бежит ли монстр за игроком сейчас (синхронизируется с клиентом — по нему играет музыка погони). */
    private static final EntityDataAccessor<Boolean> CHASING =
            SynchedEntityData.defineId(StalkerEntity.class, EntityDataSerializers.BOOLEAN);

    private ServerPlayer victim;
    private int scareTimer = -1;

    private int seenTicks = 0;
    private int hideTimer = 0;
    private int stuckTicks = 0;
    private int relocateCooldown = 0;
    @Nullable
    private Vec3 lastPos;
    @Nullable
    private Vec3 cover;

    public StalkerEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.xpReward = 0;
        this.setMaxUpStep(1.1F);                 // поднимается на блок без прыжка
        if (this.getNavigation() instanceof GroundPathNavigation nav) {
            nav.setCanOpenDoors(true);
            nav.setCanFloat(true);
        }
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 20.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.40D)   // заметно быстрее спринта игрока
                .add(Attributes.FOLLOW_RANGE, 96.0D);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(VARIANT, 0);
        this.entityData.define(CHASING, false);
    }

    public boolean isChasing() { return this.entityData.get(CHASING); }
    public void setChasing(boolean v) { this.entityData.set(CHASING, v); }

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
        this.goalSelector.addGoal(1, new OpenDoorGoal(this, false));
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
            // игрока убивает пакет "скример закончился" от клиента (см. finishScare);
            // это запасной вариант на случай, если пакет не дошёл
            if (++scareTimer >= SCARE_TICKS + 40) {
                finishScare(victim);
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

        if (isChasing()) {
            chaseLogic(sp);
        } else {
            hideLogic(sp);
        }
    }

    // ---------- Погоня ----------

    private void chaseLogic(ServerPlayer sp) {
        double d = Math.sqrt(this.distanceToSqr(sp));
        if (d <= CATCH_DISTANCE) { startScare(sp); return; }

        // потерял игрока — возвращается к пряткам
        if (d > LOSE_DIST) {
            setChasing(false); seenTicks = 0; hideTimer = 0;
            this.getNavigation().stop();
            return;
        }

        if (relocateCooldown > 0) relocateCooldown--;

        // детектор застревания: за секунду почти не сдвинулся
        if (this.tickCount % 20 == 0) {
            if (lastPos != null && this.position().distanceToSqr(lastPos) < 1.0D && d > 4.0D) stuckTicks += 20;
            else stuckTicks = 0;
            lastPos = this.position();
        }
        // отстал или застрял — появляется ближе к игроку, вне поля зрения
        if (relocateCooldown == 0 && (stuckTicks >= 60 || d > RELOCATE_DIST)) {
            if (relocate(sp)) { relocateCooldown = 200; stuckTicks = 0; return; }
        }

        breakObstacles(sp);

        boolean los = this.hasLineOfSight(sp);
        double speed = (los && d < 20.0D) ? LUNGE_MULT : 1.0D;
        if (stuckTicks >= 20) {
            // застрял — идёт напролом по прямой, ломая всё на пути
            this.getNavigation().stop();
            this.getMoveControl().setWantedPosition(sp.getX(), sp.getY(), sp.getZ(), speed);
        } else if (los && d < 12.0D) {
            // рядом и видит игрока — бежит напрямую, без пересчёта пути
            this.getNavigation().stop();
            this.getMoveControl().setWantedPosition(sp.getX(), sp.getY(), sp.getZ(), speed);
        } else if (this.tickCount % 3 == 0 || this.getNavigation().isDone()) {
            this.getNavigation().moveTo(sp, speed);
        }
        this.getLookControl().setLookAt(sp);
    }

    /** Ломает блоки перед собой (на уровне ног и головы), чтобы не обходить и не перепрыгивать препятствия. */
    private void breakObstacles(ServerPlayer sp) {
        if (!net.minecraftforge.event.ForgeEventFactory.getMobGriefingEvent(this.level(), this)) return;   // gamerule mobGriefing
        Vec3 mv = this.getDeltaMovement();
        double dx = mv.x, dz = mv.z;
        if (dx * dx + dz * dz < 0.0004D) { dx = sp.getX() - this.getX(); dz = sp.getZ() - this.getZ(); }
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0E-4D) return;
        dx /= len; dz /= len;
        for (double ahead : new double[]{0.6D, 1.2D, 1.8D}) {
            for (int dy = 0; dy <= 1; dy++) {
                BlockPos pos = BlockPos.containing(this.getX() + dx * ahead, this.getY() + dy + 0.1D, this.getZ() + dz * ahead);
                net.minecraft.world.level.block.state.BlockState st = this.level().getBlockState(pos);
                if (st.isAir() || !st.getFluidState().isEmpty()) continue;
                if (st.getDestroySpeed(this.level(), pos) < 0.0F) continue;            // бедрок и т.п.
                if (st.getCollisionShape(this.level(), pos).isEmpty()) continue;       // трава, цветы — не мешают
                this.level().destroyBlock(pos, false, this);
            }
        }
    }

    /** Телепорт на 18-28 блоков от игрока в точку, которую он не видит. */
    private boolean relocate(ServerPlayer sp) {
        ServerLevel lvl = (ServerLevel) this.level();
        Vec3 eye = sp.getEyePosition();
        for (int i = 0; i < 30; i++) {
            double ang = this.random.nextDouble() * Math.PI * 2;
            double r = 18.0D + this.random.nextDouble() * 10.0D;
            int x = Mth.floor(sp.getX() + Math.cos(ang) * r);
            int z = Mth.floor(sp.getZ() + Math.sin(ang) * r);
            BlockPos g = lvl.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
            Vec3 p = new Vec3(x + 0.5D, g.getY(), z + 0.5D);
            if (!lvl.getBlockState(g.below()).blocksMotion()) continue;
            if (!hiddenFrom(eye, p, sp)) continue;
            if (!lvl.noCollision(this, this.getBoundingBox().move(p.x - getX(), p.y - getY(), p.z - getZ()))) continue;
            this.moveTo(p.x, p.y, p.z, this.getYRot(), this.getXRot());
            this.getNavigation().stop();
            lvl.playSound(null, p.x, p.y, p.z, HorrorMod.SPAWN_SOUND.get(), SoundSource.HOSTILE, 3.0F, 1.0F);
            return true;
        }
        return false;
    }

    // ---------- Прятки за деревьями и блоками ----------

    private void hideLogic(ServerPlayer sp) {
        double d = Math.sqrt(this.distanceToSqr(sp));
        if (d < TRIGGER_DIST) { setChasing(true); return; }

        boolean seen = isSeenBy(sp);
        seenTicks = seen ? seenTicks + 1 : Math.max(0, seenTicks - 1);
        if (seen && d < SPOT_DIST && seenTicks > SPOT_TICKS) { setChasing(true); return; }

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
        sp.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SCARE_TICKS + 60, 10, false, false));
        sp.addEffect(new MobEffectInstance(MobEffects.JUMP, SCARE_TICKS + 60, 128, false, false));
        Network.CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new ScarePacket(getVariant()));
        // крик скримера (категория VOICE: клиент глушит все остальные категории на время скримера)
        sp.playNotifySound(HorrorMod.SCREAM_SOUND.get(), SoundSource.VOICE, 1.0F, 1.0F);
    }

    /** Скример закончился: игрок умирает мгновенно, монстр исчезает. */
    public void finishScare(ServerPlayer p) {
        if (scareTimer < 0 || victim == null || victim != p) return;
        victim.hurt(this.damageSources().genericKill(), Float.MAX_VALUE);
        this.discard();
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
