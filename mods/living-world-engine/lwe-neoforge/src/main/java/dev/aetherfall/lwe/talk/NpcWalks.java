package dev.aetherfall.lwe.talk;

import dev.aetherfall.lwe.entity.CivilianBody;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * NPC que sai andando por causa de uma conversa (o goblin enganado indo para casa, o porteiro dando passagem). Anda
 * pela navegação normal (sem teleporte) e é solto quando chega ou quando o tempo acaba.
 */
final class NpcWalks {
    private record Walk(CivilianBody body, Vec3 target, long until, double reach) {}

    private static final List<Walk> walks = new ArrayList<>();

    private NpcWalks() {}

    /** Manda o NPC andar até {@code target}; solta quando chegar (a {@code reach} blocos) ou depois de {@code ticks}. */
    static void start(CivilianBody body, Vec3 target, long now, long ticks, double reach) {
        walks.removeIf(w -> w.body == body);
        body.setDutyWalk(target, null);
        walks.add(new Walk(body, target, now + ticks, reach));
    }

    static boolean walking(CivilianBody body) {
        for (Walk w : walks) if (w.body == body) return true;
        return false;
    }

    static void tick(long now) {
        if (walks.isEmpty() || now % 10 != 0) return;
        walks.removeIf(w -> {
            if (w.body.isRemoved() || !w.body.isAlive()) return true;
            double dx = w.body.getX() - w.target.x, dz = w.body.getZ() - w.target.z;
            if (now >= w.until || dx * dx + dz * dz <= w.reach * w.reach) {
                w.body.setDuty(null, null); // de volta à rotina
                return true;
            }
            return false;
        });
    }

    static void clear() {
        walks.clear();
    }
}
