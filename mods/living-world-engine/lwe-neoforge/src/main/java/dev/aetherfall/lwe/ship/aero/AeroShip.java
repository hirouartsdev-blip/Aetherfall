package dev.aetherfall.lwe.ship.aero;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Uma nave do Aeronautics que o mod conhece. As posições são as do "plot" do Sable (o lugar fixo onde os
 * blocos da nave ficam guardados); elas não mudam quando a nave voa. Com a posição do timão o Sable diz
 * em que nave ela está e onde essa nave está no mundo.
 */
public final class AeroShip {
    public enum State {
        /** Com tripulação viva. */
        CREWED,
        /** Toda a tripulação morreu: controles soltos, queimador e hélice desligados, ela cai. */
        LOST,
        /** Caiu e virou destroço. */
        WRECKED
    }

    public final int id;
    public final String template;
    public final BlockPos helm;
    /** Onde o capitão fica de pé: na frente do timão. */
    public final BlockPos post;
    @Nullable public final BlockPos throttle;
    @Nullable public final BlockPos engineLever;
    @Nullable public final BlockPos engine;
    @Nullable public final BlockPos burner;
    /** Lugares no convés para o resto da tripulação. */
    public final List<BlockPos> deck;
    /** Caixa da nave no plot (para achar todos os blocos dela). */
    @Nullable public BlockPos min, max;

    /** Tripulantes (Personas) em ordem de comando: o primeiro vivo é o capitão. */
    public final List<UUID> crew = new ArrayList<>();
    /** Destino (nulo: manter posição). */
    @Nullable public Vec3 target;
    /** Altitude a manter quando parada. */
    public double holdY = Double.NaN;
    /** Carvão a bordo para o motor. */
    public int coal;
    public State state = State.CREWED;

    // Transitório (não salvo)
    float manualHelm = Float.NaN;
    long lastThrottleChange;
    long lostAt = -1;
    /** Altura extra que o capitão pede quando a nave fica presa (transitória). */
    double climb = 0;
    long stuckSince = -1;
    double fallPeak;
    @Nullable UUID lastCaptain;
    String status = "";

    public AeroShip(int id, String template, BlockPos helm, BlockPos post, @Nullable BlockPos throttle, @Nullable BlockPos engineLever,
                    @Nullable BlockPos engine, @Nullable BlockPos burner, List<BlockPos> deck) {
        this.id = id;
        this.template = template;
        this.helm = helm;
        this.post = post;
        this.throttle = throttle;
        this.engineLever = engineLever;
        this.engine = engine;
        this.burner = burner;
        this.deck = List.copyOf(deck);
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("id", id);
        t.putString("template", template);
        t.putLong("helm", helm.asLong());
        t.putLong("post", post.asLong());
        put(t, "throttle", throttle);
        put(t, "engine_lever", engineLever);
        put(t, "engine", engine);
        put(t, "burner", burner);
        ListTag d = new ListTag();
        for (BlockPos p : deck) d.add(LongTag.valueOf(p.asLong()));
        t.put("deck", d);
        ListTag c = new ListTag();
        for (UUID u : crew) {
            CompoundTag e = new CompoundTag();
            e.putUUID("id", u);
            c.add(e);
        }
        t.put("crew", c);
        if (target != null) {
            t.putDouble("tx", target.x);
            t.putDouble("ty", target.y);
            t.putDouble("tz", target.z);
        }
        if (!Double.isNaN(holdY)) t.putDouble("hold_y", holdY);
        t.putInt("coal", coal);
        t.putString("state", state.name());
        put(t, "min", min);
        put(t, "max", max);
        return t;
    }

    public static AeroShip load(CompoundTag t) {
        List<BlockPos> deck = new ArrayList<>();
        for (Tag x : t.getList("deck", Tag.TAG_LONG)) deck.add(BlockPos.of(((LongTag) x).getAsLong()));
        AeroShip s = new AeroShip(t.getInt("id"), t.getString("template"), BlockPos.of(t.getLong("helm")), BlockPos.of(t.getLong("post")),
                get(t, "throttle"), get(t, "engine_lever"), get(t, "engine"), get(t, "burner"), deck);
        for (Tag x : t.getList("crew", Tag.TAG_COMPOUND)) s.crew.add(((CompoundTag) x).getUUID("id"));
        if (t.contains("tx")) s.target = new Vec3(t.getDouble("tx"), t.getDouble("ty"), t.getDouble("tz"));
        if (t.contains("hold_y")) s.holdY = t.getDouble("hold_y");
        s.coal = t.getInt("coal");
        s.min = get(t, "min");
        s.max = get(t, "max");
        try {
            s.state = State.valueOf(t.getString("state"));
        } catch (IllegalArgumentException e) {
            s.state = State.CREWED;
        }
        return s;
    }

    private static void put(CompoundTag t, String k, @Nullable BlockPos p) {
        if (p != null) t.putLong(k, p.asLong());
    }

    @Nullable
    private static BlockPos get(CompoundTag t, String k) {
        return t.contains(k) ? BlockPos.of(t.getLong(k)) : null;
    }
}
