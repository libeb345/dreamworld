package com.dreamworld.registry;

import com.dreamworld.DreamWorld;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {
    private ModCreativeTabs() {}

    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, DreamWorld.MODID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.dreamworld.main"))
            .icon(() -> new ItemStack(ModItems.SACRED_PROOF.get()))
            .displayItems((params, output) -> {
                output.accept(ModItems.DREAM_SNACK.get());
                output.accept(ModItems.SACRED_PROOF.get());
                output.accept(ModItems.KEYPAD.get());
                output.accept(ModItems.LIGHT_SWITCH.get());
                output.accept(ModItems.RECORDER.get());
                output.accept(ModItems.MEDICAL_RECORD.get());
                output.accept(ModItems.CLAW_MARKS.get());
                output.accept(ModItems.SIGNAL_LAMP.get());
                output.accept(ModItems.MIRROR.get());
                output.accept(ModItems.FUSE_BOX.get());
                output.accept(ModItems.FUSE.get());
            })
            .build());
}
