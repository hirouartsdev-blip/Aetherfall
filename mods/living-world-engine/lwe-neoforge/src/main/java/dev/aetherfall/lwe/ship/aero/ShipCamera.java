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

    /** Câmera da corda: de frente para o costado onde fica o carretel, enquadrando do carretel até o chão. */
    private static final Map<UUID, Integer> ROPE = new HashMap<>();

    static void watchRope(ServerPlayer p, int ship) {
        WATCH.remove(p.getUUID());
        ROPE.put(p.getUUID(), ship);
        CAM.remove(p.getUUID());
    }

    private static void tickRope(MinecraftServer server, ServerLevel level) {
        for (var e : ROPE.entrySet()) {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            AeroShip s = AeroShips.get(e.getValue()).orElse(null);
            if (p == null || s == null || s.winch == null) continue;
            Vec3 w = AeroShips.worldPos(level, s, s.winch).orElse(null), c = AeroShips.worldPos(level, s, s.helm).orElse(null);
            if (w == null || c == null) continue;
            double ground = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(w.x), (int) Math.floor(w.z));
            // O alvo é o meio da corda; a câmera fica para fora do costado, um pouco de lado, longe o bastante
            // para caber a corda inteira e o convés.
            Vec3 mid = new Vec3(w.x, (w.y + ground) / 2 + 1, w.z);
            // Para fora da portinhola: da caixa de engrenagens (do lado de dentro) para o carretel.
            Vec3 in = s.ropeParts.isEmpty() ? c : AeroShips.worldPos(level, s, s.ropeParts.get(0)).orElse(c);
            Vec3 out = new Vec3(w.x - in.x, 0, w.z - in.z);
            out = out.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : out.normalize();
            Vec3 side = new Vec3(-out.z, 0, out.x);
            double dist = Math.max(10, (w.y - ground) * 0.8);
            Vec3 want = mid.add(out.scale(dist)).add(side.scale(dist * 0.35)).add(0, 1.0, 0);
            Vec3 cam = CAM.getOrDefault(e.getKey(), want);
            cam = cam.add(want.subtract(cam).scale(0.04));
            CAM.put(e.getKey(), cam);
            Vec3 aim = LOOK.getOrDefault(e.getKey(), mid);
            aim = aim.add(mid.subtract(aim).scale(0.06));
            LOOK.put(e.getKey(), aim);
            Vec3 d = aim.subtract(cam);
            float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
            float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
            p.teleportTo(level, cam.x, cam.y - p.getEyeHeight(), cam.z, yaw, pitch);
        }
    }

    private static final Map<UUID, Vec3> LOOK = new HashMap<>();

    static void stop(ServerPlayer p) {
        ROPE.remove(p.getUUID());
        LOOK.remove(p.getUUID());
        WATCH.remove(p.getUUID());
        CAM.remove(p.getUUID());
    }

    static void tick(MinecraftServer server) {
        if (!ROPE.isEmpty()) tickRope(server, server.overworld());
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
