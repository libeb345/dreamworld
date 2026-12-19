package com.dreamworld.entity;

import com.dreamworld.dream.DreamManager;
import com.dreamworld.dream.DreamSession;
import com.dreamworld.dream.Layer;
import com.dreamworld.dream.Stage;
import com.dreamworld.dream.StationLayout;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The Smiler ("笑靥").
 *
 * Two variants share this entity:
 *  - cloud watcher (variant 1): stationary, giant, perched on a cloud island outside the station,
 *    slowly turning to watch the player. It never chases.
 *  - stalker (variant 0): roams the tunnel. It is completely frozen while a player is looking at it
 *    (view cone + line of sight) and advances quickly the moment nobody is watching. Lights and
 *    noise can alert it, which temporarily lets it move even while observed.
 *
 * Original design: a yellow cloud spirit with hollow black eyes, a fixed enormous grin and two
 * white cloud tufts. No copyrighted character assets are used.
 */
public class SmilerEntity extends Monster {
    public static final int VARIANT_STALKER = 0;
    public static final int VARIANT_CLOUD_WATCHER = 1;

    private static final EntityDataAccessor<Integer> DATA_VARIANT =
            SynchedEntityData.defineId(SmilerEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_FROZEN =
            SynchedEntityData.defineId(SmilerEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_ALERT =
            SynchedEntityData.defineId(SmilerEntity.class, EntityDataSerializers.BOOLEAN);

    private static final int FOV_TICKS = 12;

    public int alertTicks;
    private int attackCooldown;
    private int stuckTicks;
    private int freezeSoundCooldown;
    private int pathTicks;

    public SmilerEntity(EntityType<? extends Monster> entityType, Level level) {
        super(entityType, level);
        this.setNoGravity(true);
        this.setPersistenceRequired();
        this.noCulling = false;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 100.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.25D)
                .add(Attributes.FOLLOW_RANGE, 64.0D)
                .add(Attributes.ATTACK_DAMAGE, 3.0D);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_VARIANT, VARIANT_STALKER);
        builder.define(DATA_FROZEN, Boolean.TRUE);
        builder.define(DATA_ALERT, Boolean.FALSE);
    }

    @Override
    protected void registerGoals() {
        // All movement is driven manually in tickSmiler().
    }

    public int getVariant() {
        return this.entityData.get(DATA_VARIANT);
    }

    public void setVariant(int variant) {
        this.entityData.set(DATA_VARIANT, variant);
        if (variant == VARIANT_CLOUD_WATCHER) {
            this.entityData.set(DATA_FROZEN, Boolean.TRUE);
        }
    }

    public boolean isCloudWatcher() {
        return this.getVariant() == VARIANT_CLOUD_WATCHER;
    }

    public boolean isFrozen() {
        return this.entityData.get(DATA_FROZEN);
    }

    private void setFrozen(boolean frozen) {
        if (this.isFrozen() != frozen) {
            this.entityData.set(DATA_FROZEN, frozen);
        }
    }

    public boolean isAlert() {
        return this.entityData.get(DATA_ALERT);
    }

    private void setAlertVisual(boolean alert) {
        if (this.isAlert() != alert) {
            this.entityData.set(DATA_ALERT, alert);
        }
    }

    public void alertFor(int ticks) {
        this.alertTicks = Math.max(this.alertTicks, ticks);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("SmilerVariant", this.getVariant());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        this.setVariant(tag.getInt("SmilerVariant"));
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        this.setDeltaMovement(Vec3.ZERO);
        if (this.attackCooldown > 0) {
            this.attackCooldown--;
        }
        if (this.freezeSoundCooldown > 0) {
            this.freezeSoundCooldown--;
        }

        DreamSession session = DreamManager.sessionFor(serverLevel);
        if (session == null) {
            this.facePoint(new Vec3(0.5, 66.0, 0.0), 0.04F);
            return;
        }
        if (session.stage == Stage.ENDING) {
            this.setFrozen(true);
            return;
        }
        if (session.shiftTicks > 0) {
            // The world is tearing between layers: nobody moves until it settles.
            this.setFrozen(true);
            return;
        }
        ServerPlayer player = serverLevel.getServer().getPlayerList().getPlayer(session.playerId);
        if (player == null || player.level() != serverLevel || !player.isAlive()) {
            return;
        }

        if (this.isCloudWatcher()) {
            this.tickCloudWatcher(player);
            return;
        }

        if (this.alertTicks > 0) {
            this.alertTicks--;
        }
        boolean finalChase = session.stage == Stage.FINAL_CHASE;
        boolean observed = !finalChase && this.alertTicks <= 0 && this.isObservedBy(player);
        this.setFrozen(observed);
        this.setAlertVisual(finalChase || this.alertTicks > 0);

        if (observed) {
            this.faceEntity(player, 0.3F);
            if (this.freezeSoundCooldown <= 0 && this.distanceTo(player) < 14.0F) {
                this.freezeSoundCooldown = 140;
                serverLevel.playSound(null, this.getX(), this.getY() + 1.2, this.getZ(),
                        SoundEvents.ENDERMAN_STARE, SoundSource.HOSTILE, 0.22F, 0.55F);
            }
            this.stuckTicks = 0;
            return;
        }

        this.tickStalker(serverLevel, player, session, finalChase);
    }

    private void tickCloudWatcher(ServerPlayer player) {
        this.setFrozen(true);
        this.setAlertVisual(false);
        this.faceEntity(player, 0.06F);
        // Keep the watcher pinned on its cloud perch.
        this.setDeltaMovement(Vec3.ZERO);
    }

    private void tickStalker(ServerLevel serverLevel, ServerPlayer player, DreamSession session, boolean finalChase) {
        this.pathTicks++;
        Vec3 goal = player.position();
        boolean targetInRoom = StationLayout.inControlRoom(player.getX(), player.getZ());
        boolean selfInRoom = StationLayout.inControlRoom(this.getX(), this.getZ());
        if (!finalChase && this.alertTicks <= 0 && targetInRoom != selfInRoom) {
            goal = StationLayout.CONTROL_DOOR_WAYPOINT;
        }
        // The otherworld maintenance room is a safe room: the stalker only waits at its door.
        boolean targetInSafe = StationLayout.inMaintenanceRoom(player.getX(), player.getZ());
        boolean selfInSafe = StationLayout.inMaintenanceRoom(this.getX(), this.getZ());
        if (!finalChase && targetInSafe && !selfInSafe) {
            goal = StationLayout.MAINT_DOOR_WAYPOINT;
        }

        double dx = goal.x - this.getX();
        double dz = goal.z - this.getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);

        double speed;
        if (finalChase) {
            speed = 0.235;
        } else if (this.alertTicks > 0) {
            speed = 0.155;
        } else {
            speed = session.sanity < 30.0F ? 0.145 : 0.105;
            if (session.layer == Layer.OTHERWORLD) {
                speed += 0.012;
            }
        }

        if (horizontal > 0.08) {
            double step = Math.min(speed, horizontal);
            double vx = dx / horizontal * step;
            double vz = dz / horizontal * step;
            double dy = Mth.clamp(goal.y - this.getY(), -0.14, 0.14);
            this.move(MoverType.SELF, new Vec3(vx, dy, vz));
            if (this.horizontalCollision) {
                this.stuckTicks++;
            } else {
                this.stuckTicks = Math.max(0, this.stuckTicks - 2);
            }
        } else {
            this.stuckTicks = 0;
        }

        this.faceEntity(player, 0.35F);

        double dist = this.position().distanceTo(player.position());
        double horizontalDist = Math.sqrt((this.getX() - player.getX()) * (this.getX() - player.getX())
                + (this.getZ() - player.getZ()) * (this.getZ() - player.getZ()));
        if (horizontalDist < 1.75 && Math.abs(this.getY() - player.getY()) < 2.2 && this.attackCooldown <= 0) {
            this.attackPlayer(serverLevel, player, session, finalChase);
            return;
        }

        // It does not stay stuck behind corners when nobody is watching: it simply arrives elsewhere.
        // While the player hides in the maintenance safe room it just waits outside instead of
        // teleporting around trying to get in.
        boolean escaped = false;
        if (!finalChase && this.stuckTicks > 22) {
            if (targetInSafe && !selfInSafe) {
                this.stuckTicks = 0;
            } else {
                escaped = DreamManager.teleportSmilerNearPlayer(this, serverLevel, player, 9.0);
            }
        } else if (finalChase && this.stuckTicks > 45) {
            escaped = DreamManager.teleportSmilerBehindForChase(this, serverLevel, player);
        }
        if (escaped) {
            this.stuckTicks = 0;
        }
    }

    private void attackPlayer(ServerLevel serverLevel, ServerPlayer player, DreamSession session, boolean finalChase) {
        this.attackCooldown = finalChase ? 45 : 75;
        int damage = finalChase ? 6 : (this.alertTicks > 0 ? 4 : 3);
        serverLevel.playSound(null, this.getX(), this.getY() + 1.0, this.getZ(),
                SoundEvents.ENDERMAN_SCREAM, SoundSource.HOSTILE, 1.0F, 0.75F);
        player.hurt(serverLevel.damageSources().mobAttack(this), (float) damage);
        session.sanity = Math.max(0.0F, session.sanity - 18.0F);
        session.penaltyCooldown = Math.max(session.penaltyCooldown, 10);
        if (session.stage == Stage.ENDING || this.isRemoved()) {
            return;
        }
        if (finalChase) {
            DreamManager.teleportSmilerBehindForChase(this, serverLevel, player);
        } else {
            DreamManager.teleportSmilerNearPlayer(this, serverLevel, player, 9.0);
        }
    }

    private boolean isObservedBy(ServerPlayer player) {
        if (player.hasEffect(MobEffects.BLINDNESS)) {
            return false;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 target = this.getBoundingBox().getCenter();
        Vec3 delta = target.subtract(eye);
        double dist = delta.length();
        if (dist > 42.0 || dist < 0.05) {
            return false;
        }
        double dot = player.getLookAngle().dot(delta.normalize());
        if (dot < 0.45) {
            return false;
        }
        return player.hasLineOfSight(this);
    }

    private void faceEntity(ServerPlayer player, float turnSpeed) {
        this.facePoint(player.getEyePosition(), turnSpeed);
    }

    private void facePoint(Vec3 target, float turnSpeed) {
        Vec3 delta = target.subtract(this.getEyePosition());
        double horizontal = delta.horizontalDistance();
        float targetYaw = (float) (Mth.atan2(delta.z, delta.x) * (180.0F / (float) Math.PI)) - 90.0F;
        float targetPitch = (float) (-(Mth.atan2(delta.y, Math.max(horizontal, 0.001)) * (180.0F / (float) Math.PI)));
        float yaw = this.getYRot() + Mth.wrapDegrees(targetYaw - this.getYRot()) * turnSpeed;
        float pitch = this.getXRot() + (Mth.clamp(targetPitch, -35.0F, 35.0F) - this.getXRot()) * turnSpeed;
        this.setYRot(yaw);
        this.setXRot(pitch);
        this.yBodyRot = yaw;
        this.yHeadRot = yaw;
    }

    @Override
    protected float getFlyingSpeed() {
        return 0.1F;
    }

    // ---------------------------------------------------------------- watcher is untouchable / never despawns

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return true;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public void push(Entity entity) {
        // no pushing
    }

    @Override
    public void checkDespawn() {
        // never despawns
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    public boolean requiresCustomPersistence() {
        return true;
    }

    @Override
    public boolean canChangeDimensions(Level from, Level to) {
        return false;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        AABB box = super.getBoundingBoxForCulling();
        return this.isCloudWatcher() ? box.inflate(4.5) : box.inflate(1.0);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 160.0 * 160.0;
    }

    /** Render scale: cloud watchers are giant, the stalker is slightly taller than a player. */
    public float getRenderScale() {
        return this.isCloudWatcher() ? 3.0F : 1.0F;
    }
}
