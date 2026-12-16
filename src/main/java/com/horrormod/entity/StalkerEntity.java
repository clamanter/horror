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
    public static final String[] NAMES = com.horrormod.Characters.NAMES;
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
    private static final double FOLLOW_RANGE = 96.0D;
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
    /** Сколько тиков подряд монстр на виду и не нашёл укрытия (тогда не стоит столбом, а нападает). */
    private int noCoverTicks = 0;
    /** Пауза между мощными прыжками через препятствия (тики). */
    private int leapCooldown = 0;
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

        // каждые полсекунды выбираем ближайшего живого игрока (не держимся за одного)
        if (this.tickCount % 10 == 0) retargetNearest();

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

    /** Переключает цель на ближайшего игрока. Чтобы не метаться между двумя равноудалёнными — нужен выигрыш по расстоянию ~10%. */
    private void retargetNearest() {
        ServerPlayer best = null;
        double bestSq = FOLLOW_RANGE * FOLLOW_RANGE;
        for (ServerPlayer p : ((ServerLevel) this.level()).players()) {
            if (!p.isAlive() || p.isCreative() || p.isSpectator()) continue;
            double dd = this.distanceToSqr(p);
            if (dd < bestSq) { bestSq = dd; best = p; }
        }
        if (best == null || best == this.getTarget()) return;
        if (this.getTarget() instanceof ServerPlayer cur && cur.isAlive() && !cur.isCreative() && !cur.isSpectator()
                && bestSq > this.distanceToSqr(cur) * 0.81D) {
            return;     // текущий почти так же близко — не переключаемся
        }
        this.setTarget(best);
        stuckTicks = 0; seenTicks = 0; noCoverTicks = 0;
    }

    // ---------- Погоня ----------

    private void chaseLogic(ServerPlayer sp) {
        double d = Math.sqrt(this.distanceToSqr(sp));
        if (d <= CATCH_DISTANCE) { startScare(sp); return; }

        // потерял игрока — возвращается к пряткам
        if (d > LOSE_DIST) {
            setChasing(false); seenTicks = 0; hideTimer = 0; noCoverTicks = 0;
            this.getNavigation().stop();
            return;
        }

        if (relocateCooldown > 0) relocateCooldown--;

        // детектор застревания: проверяем каждые 5 тиков, сдвинулся ли монстр хотя бы на 0.3 блока
        if (this.tickCount % 5 == 0) {
            if (lastPos != null && this.position().distanceToSqr(lastPos) < 0.09D && d > 2.5D) stuckTicks += 5;
            else stuckTicks = 0;
            lastPos = this.position();
        }

        // сильно отстал — появляется ближе к игроку, вне поля зрения
        if (relocateCooldown == 0 && d > RELOCATE_DIST) {
            if (relocate(sp)) { relocateCooldown = 100; stuckTicks = 0; return; }
        }
        // долго стоит на месте (1.5 с) — ломаем всё вокруг и перескакиваем вперёд, а если не вышло — телепорт
        if (stuckTicks >= 30) {
            breakObstacles(sp, true);
            if (relocateCooldown == 0 && stuckTicks >= 60 && relocate(sp)) {
                relocateCooldown = 100; stuckTicks = 0; return;
            }
            if (hopTowards(sp)) { stuckTicks = 10; }
        }

        breakObstacles(sp, stuckTicks >= 10);
        verticalAssist(sp);

        boolean los = this.hasLineOfSight(sp);
        double speed = (los && d < 20.0D) ? LUNGE_MULT : 1.0D;
        boolean direct = stuckTicks >= 10 || (los && d < 12.0D);

        if (!direct && (this.tickCount % 3 == 0 || this.getNavigation().isDone())) {
            // путь не нашёлся (игрок на башне, за стеной и т.п.) — идём напрямую, а не стоим
            if (!this.getNavigation().moveTo(sp, speed)) direct = true;
        }
        if (!direct && this.getNavigation().isDone() && d > 2.0D) direct = true;   // путь кончился, а игрок далеко

        if (direct) {
            this.getNavigation().stop();
            this.getMoveControl().setWantedPosition(sp.getX(), sp.getY(), sp.getZ(), speed);
        }
        // не можем пройти препятствие (забор, стена, уступ, игрок выше) — перепрыгиваем
        if (leapCooldown > 0) leapCooldown--;
        tryLeap(sp, d);
        this.getLookControl().setLookAt(sp);
    }

    /**
     * Игрок выше монстра. Если выше 1.5 блока — копаем лестницу и шахту вверх (под землёй это единственный путь),
     * а если выше 3 блоков и мы в зоне прыжка (до 12 блоков по горизонтали) — прыгаем ровно туда, где игрок.
     */
    private void verticalAssist(ServerPlayer sp) {
        double up = sp.getY() - this.getY();
        if (up <= 1.5D) return;

        double dx = sp.getX() - this.getX(), dz = sp.getZ() - this.getZ();
        double hd = Math.sqrt(dx * dx + dz * dz);
        if (hd < 1.5D) {                         // игрок прямо над нами — лестницу копаем в сторону, куда смотрим
            dx = this.getDirection().getStepX(); dz = this.getDirection().getStepZ();
        } else { dx /= hd; dz /= hd; }

        int need = (int) Math.min(Math.ceil(up) + 1.0D, 6.0D);
        if (net.minecraftforge.event.ForgeEventFactory.getMobGriefingEvent(this.level(), this)) {
            // шахта над головой
            for (int dy = 2; dy <= need; dy++) breakAt(this.getX(), this.getY() + dy + 0.1D, this.getZ());
            // ступени: блок на уровне ног оставляем (это ступенька), над ним освобождаем 3 блока
            for (int dy = 1; dy <= 3; dy++) breakAt(this.getX() + dx * 0.8D, this.getY() + dy + 0.1D, this.getZ() + dz * 0.8D);
            for (int dy = 2; dy <= 4; dy++) breakAt(this.getX() + dx * 1.6D, this.getY() + dy + 0.1D, this.getZ() + dz * 1.6D);
        }

        if (up > 3.0D && hd <= 12.0D && leapCooldown <= 0 && this.onGround()
                && columnClear((int) Math.min(Math.ceil(up) + 2.0D, 8.0D))) {
            leapTo(up, hd, hd < 0.5D ? 0.0D : dx, hd < 0.5D ? 0.0D : dz);
        }
    }

    /** Свободен ли столб над головой до высоты h блоков. */
    private boolean columnClear(int h) {
        for (int dy = 2; dy <= h; dy++) {
            BlockPos pos = BlockPos.containing(this.getX(), this.getY() + dy + 0.1D, this.getZ());
            if (!this.level().getBlockState(pos).getCollisionShape(this.level(), pos).isEmpty()) return false;
        }
        return true;
    }

    /** Подъём (в блоках) за ticks тиков при начальной вертикальной скорости vy: гравитация 0.08, сопротивление 0.98. */
    private static double rise(double vy, int ticks) {
        double y = 0.0D, v = vy;
        for (int i = 0; i < ticks; i++) { y += v; v = (v - 0.08D) * 0.98D; }
        return y;
    }

    /** Баллистический прыжок: скорость подбирается так, чтобы приземлиться там, где стоит игрок (hd блоков по горизонтали, up блоков вверх). */
    private boolean leapTo(double up, double hd, double dx, double dz) {
        int ticks = 10;
        double v0;
        while (true) {                                   // горизонтальный путь за T тиков = v0 * (1 - 0.91^T) / 0.09
            v0 = hd * 0.09D / (1.0D - Math.pow(0.91D, ticks));
            if (v0 <= 1.3D || ticks >= 50) break;
            ticks++;
        }
        double target = up + 0.4D;
        double lo = 0.2D, hi = 3.0D;
        if (rise(hi, ticks) < target) return false;      // слишком высоко даже для максимального прыжка
        for (int i = 0; i < 24; i++) {
            double mid = (lo + hi) / 2.0D;
            if (rise(mid, ticks) < target) lo = mid; else hi = mid;
        }
        this.getNavigation().stop();
        this.setDeltaMovement(dx * v0, hi, dz * v0);
        this.hasImpulse = true;
        this.getJumpControl().jump();
        leapCooldown = 30;
        return true;
    }

    /** Сколько блоков подряд стоит впереди (от уровня ног), 0 — путь свободен. */
    private int obstacleHeight(double dx, double dz) {
        double x = this.getX() + dx * 0.8D, z = this.getZ() + dz * 0.8D;
        int h = 0;
        for (int i = 0; i < 5; i++) {
            BlockPos pos = BlockPos.containing(x, this.getY() + i + 0.1D, z);
            if (this.level().getBlockState(pos).getCollisionShape(this.level(), pos).isEmpty()) break;
            h++;
        }
        return h;
    }

    /**
     * Мощный прыжок вперёд-вверх, если впереди преграда, которую обычным шагом не взять.
     * Высота прыжка подбирается по высоте преграды (до 4 блоков).
     */
    private void tryLeap(ServerPlayer sp, double d) {
        if (leapCooldown > 0 || d <= 2.0D || !this.onGround()) return;
        double dx = sp.getX() - this.getX(), dz = sp.getZ() - this.getZ();
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0E-4D) return;
        dx /= len; dz /= len;

        int h = obstacleHeight(dx, dz);
        boolean blocked = h > 0 && (this.horizontalCollision || stuckTicks >= 5);
        boolean playerAbove = this.horizontalCollision && sp.getY() > this.getY() + 1.0D && d < 10.0D;
        if (!blocked && !playerAbove) return;

        int hh = Math.max(h, playerAbove ? 2 : 1);
        double vy = hh <= 1 ? 0.56D : hh == 2 ? 0.68D : hh == 3 ? 0.80D : 0.92D;
        this.setDeltaMovement(dx * 0.30D, vy, dz * 0.30D);
        this.hasImpulse = true;
        this.getJumpControl().jump();
        leapCooldown = 12;
    }

    /**
     * Ломает блоки на пути к игроку. Обычно — на уровне ног и головы на 3 шага вперёд;
     * если застрял (wide=true) — ещё и над головой, по бокам и под ногами игрока выше нас.
     */
    private void breakObstacles(ServerPlayer sp, boolean wide) {
        if (!net.minecraftforge.event.ForgeEventFactory.getMobGriefingEvent(this.level(), this)) return;   // gamerule mobGriefing
        // направление — на игрока (скорость может быть нулевой, когда мы стоим)
        double dx = sp.getX() - this.getX(), dz = sp.getZ() - this.getZ();
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0E-4D) return;
        dx /= len; dz /= len;
        double px = -dz, pz = dx;                       // перпендикуляр (для боковых блоков)
        int maxDy = wide ? 2 : 1;
        double[] sides = wide ? new double[]{0.0D, 0.6D, -0.6D} : new double[]{0.0D};
        for (double ahead : new double[]{0.6D, 1.2D, 1.8D}) {
            for (double side : sides) {
                for (int dy = 0; dy <= maxDy; dy++) {
                    breakAt(this.getX() + dx * ahead + px * side, this.getY() + dy + 0.1D, this.getZ() + dz * ahead + pz * side);
                }
            }
        }
        // игрок заметно выше — пробиваем потолок над собой, чтобы выбраться вверх
        if (wide && sp.getY() > this.getY() + 1.5D) {
            breakAt(this.getX(), this.getY() + 2.1D, this.getZ());
            breakAt(this.getX() + dx * 0.8D, this.getY() + 2.1D, this.getZ() + dz * 0.8D);
        }
    }

    private void breakAt(double x, double y, double z) {
        BlockPos pos = BlockPos.containing(x, y, z);
        net.minecraft.world.level.block.state.BlockState st = this.level().getBlockState(pos);
        if (st.isAir() || !st.getFluidState().isEmpty()) return;
        if (st.getDestroySpeed(this.level(), pos) < 0.0F) return;             // бедрок и т.п.
        if (st.getCollisionShape(this.level(), pos).isEmpty()) return;        // трава, цветы — не мешают
        this.level().destroyBlock(pos, false, this);
    }

    /** Короткий скачок (телепорт на 2-4 блока) в сторону игрока, если там свободно. */
    private boolean hopTowards(ServerPlayer sp) {
        double dx = sp.getX() - this.getX(), dz = sp.getZ() - this.getZ();
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0E-4D) return false;
        dx /= len; dz /= len;
        for (double dist : new double[]{4.0D, 3.0D, 2.0D}) {
            for (double dy : new double[]{0.0D, 1.0D, 2.0D}) {
                double nx = this.getX() + dx * dist, ny = this.getY() + dy, nz = this.getZ() + dz * dist;
                if (this.level().noCollision(this, this.getBoundingBox().move(nx - getX(), ny - getY(), nz - getZ()))) {
                    this.moveTo(nx, ny, nz, this.getYRot(), this.getXRot());
                    this.getNavigation().stop();
                    return true;
                }
            }
        }
        return false;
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
            lvl.playSound(null, p.x, p.y, p.z, HorrorMod.spawnSound(getVariant()), SoundSource.HOSTILE, 3.0F, 1.0F);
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
            if (this.tickCount % 5 == 0) {
                if (goToCover(sp, false)) noCoverTicks = 0;
                else noCoverTicks += 5;
            }
            // укрытия нет, а игрок смотрит — не стоим столбом, а нападаем
            if (noCoverTicks >= 40) { noCoverTicks = 0; setChasing(true); return; }
        } else {
            noCoverTicks = 0;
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
    private boolean goToCover(ServerPlayer sp, boolean approach) {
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
            return true;
        }
        return false;
    }

    private void startScare(ServerPlayer sp) {
        this.victim = sp;
        this.scareTimer = 0;
        // игрок не может убежать во время скримера
        sp.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SCARE_TICKS + 60, 10, false, false));
        sp.addEffect(new MobEffectInstance(MobEffects.JUMP, SCARE_TICKS + 60, 128, false, false));
        Network.CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new ScarePacket(getVariant()));
        // крик скримера (категория VOICE: клиент глушит все остальные категории на время скримера)
        sp.playNotifySound(HorrorMod.screamSound(getVariant()), SoundSource.VOICE, 1.0F, 1.0F);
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
