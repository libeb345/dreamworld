package com.dreamworld.entity;

import com.dreamworld.dream.DreamManager;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * "另一个你" — a low-sanity hallucination wearing the player's own skin.
 * It stands behind the player, mirrors nothing, and vanishes when approached or stared at.
 */
public class EchoPlayerEntity extends Monster {
    private static final EntityDataAccessor<Optional<UUID>> DATA_OWNER =
            SynchedEntityData.defineId(EchoPlayerEntity.class, EntityDataSerializers.OPTIONAL_UUID);

    private int lifeTicks;
    private int staredTicks;
    private boolean vanished;

    public EchoPlayerEntity(EntityType<? extends Monster> entityType, Level level) {
        super(entityType, level);
        this.setNoGravity(true);
        this.setPersistenceRequired();
        this.setInvulnerable(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_OWNER, Optional.empty());
    }

    @Override
    protected void registerGoals() {
        // no AI goals; ticked manually
    }

    public void setOwner(ServerPlayer player) {
        this.entityData.set(DATA_OWNER, Optional.of(player.getUUID()));
    }

    public Optional<UUID> getOwnerUuid() {
        return this.entityData.get(DATA_OWNER);
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        this.setDeltaMovement(Vec3.ZERO);
        Optional<UUID> ownerId = this.getOwnerUuid();
        if (ownerId.isEmpty()) {
            this.discard();
            return;
        }
        ServerPlayer owner = serverLevel.getServer().getPlayerList().getPlayer(ownerId.get());
        if (owner == null || owner.level() != serverLevel || !owner.isAlive()) {
            this.discard();
            return;
        }
        if (DreamManager.sessionFor(serverLevel) == null) {
            this.discard();
            return;
        }
        this.lifeTicks++;

        // face the owner
        Vec3 delta = owner.getEyePosition().subtract(this.getEyePosition());
        float yaw = (float) (Mth.atan2(delta.z, delta.x) * (180.0F / (float) Math.PI)) - 90.0F;
        float nextYaw = this.getYRot() + Mth.wrapDegrees(yaw - this.getYRot()) * 0.2F;
        this.setYRot(nextYaw);
        this.yBodyRot = nextYaw;
        this.yHeadRot = nextYaw;

        double dist = this.distanceTo(owner);
        if (dist < 4.6) {
            this.vanish(serverLevel, owner, true);
            return;
        }
        Vec3 eyeToEcho = this.getBoundingBox().getCenter().subtract(owner.getEyePosition());
        boolean staring = false;
        if (dist < 26.0) {
            double dot = owner.getLookAngle().dot(eyeToEcho.normalize());
            staring = dot > 0.86 && owner.hasLineOfSight(this);
        }
        if (staring) {
            this.staredTicks++;
        } else {
            this.staredTicks = Math.max(0, this.staredTicks - 1);
        }
        if (this.staredTicks >= FOV_TICKS) {
            this.vanish(serverLevel, owner, true);
            return;
        }
        if (this.lifeTicks > 200) {
            this.vanish(serverLevel, owner, false);
        }
    }

    private static final int FOV_TICKS = 14;

    private void vanish(ServerLevel level, ServerPlayer owner, boolean noticed) {
        if (this.vanished) {
            return;
        }
        this.vanished = true;
        level.sendParticles(ParticleTypes.SMOKE, this.getX(), this.getY() + 1.0, this.getZ(), 18, 0.3, 0.6, 0.3, 0.02);
        level.sendParticles(ParticleTypes.END_ROD, this.getX(), this.getY() + 1.2, this.getZ(), 6, 0.2, 0.5, 0.2, 0.01);
        if (noticed) {
            level.playSound(null, this.getX(), this.getY() + 1.0, this.getZ(),
                    SoundEvents.ENDERMAN_STARE, SoundSource.HOSTILE, 0.55F, 1.45F);
            DreamManager.onEchoVanished(owner, this);
        }
        this.discard();
    }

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
        // managed by the dream session
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    public boolean requiresCustomPersistence() {
        return true;
    }
}
