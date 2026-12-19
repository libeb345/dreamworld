package com.dreamworld.registry;

import com.dreamworld.DreamWorld;
import com.dreamworld.item.DreamFuseItem;
import com.dreamworld.item.DreamSnackItem;
import com.dreamworld.item.SacredProofItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    private ModItems() {}

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, DreamWorld.MODID);

    public static final DeferredHolder<Item, DreamSnackItem> DREAM_SNACK = ITEMS.register("dream_snack",
            () -> new DreamSnackItem(new Item.Properties()
                    .stacksTo(16)
                    .food(new FoodProperties.Builder().nutrition(4).saturationModifier(0.6F).alwaysEdible().build())));

    public static final DeferredHolder<Item, SacredProofItem> SACRED_PROOF = ITEMS.register("sacred_proof",
            () -> new SacredProofItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant()));

    /** Rusty fuse picked up in the otherworld maintenance room and installed into the lighting breaker. */
    public static final DeferredHolder<Item, DreamFuseItem> FUSE = ITEMS.register("fuse",
            () -> new DreamFuseItem(new Item.Properties().stacksTo(1)));

    public static final DeferredHolder<Item, Item> KEYPAD = blockItem("keypad", ModBlocks.KEYPAD);
    public static final DeferredHolder<Item, Item> LIGHT_SWITCH = blockItem("light_switch", ModBlocks.LIGHT_SWITCH);
    public static final DeferredHolder<Item, Item> RECORDER = blockItem("recorder", ModBlocks.RECORDER);
    public static final DeferredHolder<Item, Item> MEDICAL_RECORD = blockItem("medical_record", ModBlocks.MEDICAL_RECORD);
    public static final DeferredHolder<Item, Item> CLAW_MARKS = blockItem("claw_marks", ModBlocks.CLAW_MARKS);
    public static final DeferredHolder<Item, Item> SIGNAL_LAMP = blockItem("signal_lamp", ModBlocks.SIGNAL_LAMP);
    public static final DeferredHolder<Item, Item> MIRROR = blockItem("mirror", ModBlocks.MIRROR);
    public static final DeferredHolder<Item, Item> FUSE_BOX = blockItem("fuse_box", ModBlocks.FUSE_BOX);

    private static DeferredHolder<Item, Item> blockItem(String name, DeferredHolder<net.minecraft.world.level.block.Block, ?> block) {
        return ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
    }
}
