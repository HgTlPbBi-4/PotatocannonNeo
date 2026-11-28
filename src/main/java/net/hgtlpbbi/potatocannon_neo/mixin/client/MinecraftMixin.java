package net.hgtlpbbi.potatocannon_neo.mixin.client;

import com.simibubi.create.content.equipment.potatoCannon.PotatoCannonItem;
import net.hgtlpbbi.potatocannon_neo.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * 破掉原版客户端写死的右键间隔。
 * <p>
 * {@code Minecraft#startUseItem} 一进来就 {@code iconst_4; putfield rightClickDelay}，
 * 于是任何"右键即发"的物品按住右键最多 5 发/秒（20 tick / 4），
 * 比它更快的 reload_ticks 完全体现不出来。这里只在手持土豆加农炮时改写这个常量。
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {

    @ModifyConstant(method = "startUseItem", constant = @Constant(intValue = 4))
    private int pcn$rightClickDelay(int original) {
        if (!Config.bypassClickDelay) {
            return original;
        }
        Minecraft mc = (Minecraft) (Object) this;
        if (mc.player == null) {
            return original;
        }
        ItemStack main = mc.player.getMainHandItem();
        ItemStack off = mc.player.getOffhandItem();
        boolean holdingCannon = main.getItem() instanceof PotatoCannonItem
            || off.getItem() instanceof PotatoCannonItem;
        return holdingCannon ? Config.clickDelayTicks : original;
    }
}
