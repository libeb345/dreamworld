package com.dreamworld.item;

import com.dreamworld.dream.DreamManager;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

/**
 * The dream-entry food. Eating it does NOT shrink the stack: the pastry is kept in the
 * inventory as the "entry ticket" and is consumed at the moment the player falls asleep.
 * On a successful clear that consumed pastry is replaced by the Sacred Proof.
 */
public class DreamSnackItem extends Item {
    public DreamSnackItem(Properties properties) {
        super(properties);
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.EAT;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 32;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity livingEntity) {
        if (!level.isClientSide && livingEntity instanceof ServerPlayer player) {
            DreamManager.onDreamSnackEaten(player);
        }
        // Kept intentionally: the item is consumed when the player actually falls asleep.
        return stack;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.dreamworld.dream_snack.1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.dreamworld.dream_snack.2").withStyle(ChatFormatting.LIGHT_PURPLE));
    }
}
