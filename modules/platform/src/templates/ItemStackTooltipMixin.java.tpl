package dev.nightclient.platform.mixin;

import dev.nightclient.platform.WorldFeatureBridge;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemStack.class)
public abstract class ItemStackTooltipMixin {
    @Inject(method="@@TOOLTIP_HOOK@@",at=@At("RETURN"))
    private void nightclient$tooltip(Item.TooltipContext context,Player player,TooltipFlag flag,CallbackInfoReturnable<List<Component>> callback){
        if(player==null)return;
        Minecraft mc=Minecraft.getInstance();
        if(mc==null||!mc.isSameThread()||player!=mc.player)return;
        WorldFeatureBridge.formatTooltipLines((ItemStack)(Object)this,callback.getReturnValue());
    }
}
