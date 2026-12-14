package dev.aetherfall.mana.mixin;

import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Player.class)
public interface PlayerSleepCounterAccess {
    @Accessor("sleepCounter") void aetherfall$setSleepCounter(int value);
}
