package com.dreamworld.registry;

import com.dreamworld.DreamWorld;
import com.dreamworld.entity.EchoPlayerEntity;
import com.dreamworld.entity.SmilerEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModEntities {
    private ModEntities() {}

    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, DreamWorld.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<SmilerEntity>> SMILER = ENTITIES.register("smiler",
            () -> EntityType.Builder.of(SmilerEntity::new, MobCategory.MONSTER)
                    .sized(1.1F, 1.7F)
                    .eyeHeight(1.25F)
                    .clientTrackingRange(12)
                    .updateInterval(1)
                    .build(DreamWorld.id("smiler").toString()));

    public static final DeferredHolder<EntityType<?>, EntityType<EchoPlayerEntity>> ECHO_PLAYER = ENTITIES.register("echo_player",
            () -> EntityType.Builder.of(EchoPlayerEntity::new, MobCategory.MONSTER)
                    .sized(0.6F, 1.8F)
                    .eyeHeight(1.62F)
                    .clientTrackingRange(8)
                    .updateInterval(2)
                    .build(DreamWorld.id("echo_player").toString()));

    public static void onAttributes(EntityAttributeCreationEvent event) {
        event.put(SMILER.get(), Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 100.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.25D)
                .add(Attributes.FOLLOW_RANGE, 64.0D)
                .add(Attributes.ATTACK_DAMAGE, 3.0D)
                .build());
        event.put(ECHO_PLAYER.get(), Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 20.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.2D)
                .add(Attributes.FOLLOW_RANGE, 32.0D)
                .build());
    }
}
