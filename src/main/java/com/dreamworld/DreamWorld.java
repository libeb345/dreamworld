package com.dreamworld;

import com.dreamworld.registry.ModBlocks;
import com.dreamworld.registry.ModCreativeTabs;
import com.dreamworld.registry.ModEffects;
import com.dreamworld.registry.ModEntities;
import com.dreamworld.registry.ModItems;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.dimension.DimensionType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(DreamWorld.MODID)
public class DreamWorld {
    public static final String MODID = "dreamworld";
    public static final Logger LOGGER = LoggerFactory.getLogger("DreamWorld");

    /** Data-pack dimension type used by every ephemeral dream level. */
    public static final ResourceKey<DimensionType> DREAM_TYPE_KEY = ResourceKey.create(
            Registries.DIMENSION_TYPE, id("dreamscape"));

    public DreamWorld(IEventBus modBus, ModContainer container) {
        ModBlocks.BLOCKS.register(modBus);
        ModItems.ITEMS.register(modBus);
        ModEffects.EFFECTS.register(modBus);
        ModEntities.ENTITIES.register(modBus);
        ModCreativeTabs.TABS.register(modBus);
        modBus.addListener(ModEntities::onAttributes);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
