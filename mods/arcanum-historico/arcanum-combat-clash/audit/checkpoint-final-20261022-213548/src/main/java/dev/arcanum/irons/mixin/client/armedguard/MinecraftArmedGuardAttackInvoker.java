package dev.arcanum.irons.mixin.client.armedguard;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Enter the ordinary vanilla/Better Combat attack path, including its native checks, animation and packets. */
@Mixin(Minecraft.class)
public interface MinecraftArmedGuardAttackInvoker {
    @Invoker("startAttack")
    boolean arcanum$startOrdinaryAttack();
}
