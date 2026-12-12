package dev.aetherfall.lwe.ship.aero;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Câmera de acompanhamento (ferramenta de teste e de gravação): mantém o jogador, em modo espectador, de lado
 * para a linha entre duas naves, longe o bastante para as duas caberem na tela, e olhando para o meio delas.
 * A câmera desliza um pouco por tick, para o vídeo não tremer. Não faz nada para quem não pediu.
 */
final class ShipCamera {
    private record Watch(int a, int b, double side) {}

    private static final Map<UUID, Watch> WATCH = new HashMap<>();
    private static final Map<UUID, Vec3> CAM = new HashMap<>();

    private ShipCamera() {}

    static void watch(ServerPlayer p, int a, int b, double side) {
        WATCH.put(p.getUUID(), new Watch(a, b, side));
        CAM.remove(p.getUUID());
    }

    static void stop(ServerPlayer p) {
        WATCH.remove(p.getUUID());
        CAM.remove(p.getUUID());
    }

    static void tick(MinecraftServer server) {
        if (WATCH.isEmpty()) return;
        ServerLevel level = server.overworld();
        for (var e : WATCH.entrySet()) {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null) continue;
            Watch w = e.getValue();
            Vec3 a = center(level, w.a()), b = center(level, w.b());
            if (a == null && b == null) continue;
            if (a == null) a = b;
            if (b == null) b = a;
            Vec3 mid = a.add(b).scale(0.5);
            Vec3 ab = b.subtract(a);
            double span = Math.sqrt(ab.x * ab.x + ab.z * ab.z);
            Vec3 perp = span < 1 ? new Vec3(1, 0, 0) : new Vec3(-ab.z / span, 0, ab.x / span);
            double dist = Math.max(28, span * 0.85 + 12);
            Vec3 want = mid.add(perp.scale(dist * w.side())).add(0, dist * 0.35, 0);
            Vec3 cam = CAM.getOrDefault(e.getKey(), want);
            cam = cam.add(want.subtract(cam).scale(0.06));
            CAM.put(e.getKey(), cam);
            Vec3 d = mid.subtract(cam);
            float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
            float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
            p.teleportTo(level, cam.x, cam.y - p.getEyeHeight(), cam.z, yaw, pitch);
        }
    }

    private static Vec3 center(ServerLevel level, int id) {
        return AeroShips.get(id).flatMap(s -> AeroShips.worldPos(level, s, s.helm)).orElse(null);
    }
}
