package dev.aetherfall.lwe.ship.aero;

import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;

/**
 * Uma nave do Aeronautics que o mod conhece. As posições são as do "plot" do Sable (o lugar fixo onde os
 * blocos da nave ficam guardados); elas não mudam quando a nave voa. Com a posição do timão o Sable diz
 * em que nave ela está e onde essa nave está no mundo.
 */
public final class AeroShip {
    public final int id;
    public final String template;
    public final BlockPos helm;
    @Nullable public final BlockPos throttle;
    @Nullable public final BlockPos engineLever;
    @Nullable public final BlockPos engine;
    @Nullable public final BlockPos burner;

    /** Comando manual (teste de administrador): ângulo do timão em graus, ou NaN para soltar. */
    float manualHelm = Float.NaN;

    public AeroShip(int id, String template, BlockPos helm, @Nullable BlockPos throttle, @Nullable BlockPos engineLever,
                    @Nullable BlockPos engine, @Nullable BlockPos burner) {
        this.id = id;
        this.template = template;
        this.helm = helm;
        this.throttle = throttle;
        this.engineLever = engineLever;
        this.engine = engine;
        this.burner = burner;
    }
}
