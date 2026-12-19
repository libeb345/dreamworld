package com.dreamworld.item;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * A rusty fuse found in the otherworld maintenance room. It is installed into the lighting
 * breaker of the control room, which is what finally lets the lamps come on.
 */
public class DreamFuseItem extends Item {
    public DreamFuseItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.dreamworld.fuse.1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.dreamworld.fuse.2").withStyle(ChatFormatting.GOLD));
    }
}
