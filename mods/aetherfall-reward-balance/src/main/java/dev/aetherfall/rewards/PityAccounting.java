package dev.aetherfall.rewards;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
public final class PityAccounting {
    public record Scope(ServerLevel level,BlockPos position,SimpleContainer originalInventory){}
    public static final ThreadLocal<Scope> CURRENT=new ThreadLocal<>();
    private PityAccounting(){}
}
