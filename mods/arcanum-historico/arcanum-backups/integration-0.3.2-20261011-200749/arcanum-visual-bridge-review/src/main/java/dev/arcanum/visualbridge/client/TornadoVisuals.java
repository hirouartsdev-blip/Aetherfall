package dev.arcanum.visualbridge.client;

import dev.arcanum.visualbridge.common.BridgeParticles;
import dev.arcanum.visualbridge.network.TornadoStatePayload;
import dev.arcanum.visualbridge.visual.ElementalStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.lang.ref.WeakReference;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;

/** Bounded particle-only mirror: no cone mesh, shell, ribbon or physical client force. */
public final class TornadoVisuals {
    record State(TornadoStatePayload packet, long born, long expires) {
        Vec3 base() { return new Vec3(packet.x(), packet.y(), packet.z()); }
        double growth(long now) { return Mth.clamp((now - born) / 20.0, 0, 1); }
        double fade(long now) { return Mth.clamp((expires - now) / 20.0, 0, 1); }
    }
    private static final Map<Integer, State> ACTIVE = new HashMap<>();
    private static WeakReference<ClientLevel> trackedWorld = new WeakReference<>(null);
    private static long emittedParticles, renderedFrames;
    private static int lastRenderedId = -1;
    public static void receive(TornadoStatePayload packet) {
        ClientLevel level = world();
        if (level == null || !level.dimension().location().equals(packet.dimension())) return;
        if (!packet.active() || packet.remainingTicks() <= 0) { ACTIVE.remove(packet.id()); return; }
        if (!Double.isFinite(packet.x()) || !Double.isFinite(packet.y()) || !Double.isFinite(packet.z())
                || !Float.isFinite(packet.radius()) || !Float.isFinite(packet.height())
                || !Float.isFinite(packet.power()) || packet.radius() <= 0 || packet.height() <= 0) return;
        State previous = ACTIVE.get(packet.id());
        if (previous == null && ACTIVE.size() >= 32) return;
        TornadoStatePayload safe = new TornadoStatePayload(packet.id(), packet.dimension(), packet.x(), packet.y(), packet.z(),
                Mth.clamp(packet.radius(), 0.25F, 24), Mth.clamp(packet.height(), 1, 48),
                Mth.clamp(packet.power(), 0.25F, 8), packet.elements() & 0xffff,
                Mth.clamp(packet.remainingTicks(), 1, 2400), true);
        long now = level.getGameTime();
        ACTIVE.put(safe.id(), new State(safe, previous == null ? now : previous.born(), now + safe.remainingTicks()));
    }
    public static void tick(ClientTickEvent.Post event) {
        ClientLevel level = world();
        if (level == null) return;
        long now = level.getGameTime();
        ACTIVE.values().removeIf(state -> now >= state.expires());
        Minecraft mc = Minecraft.getInstance();
        if (!BridgeConfig.ENABLED.get() || mc.player == null) return;
        double range = Math.min(96, BridgeConfig.MAX_DISTANCE.get());
        int budget = BridgeConfig.HURRICANE_PARTICLE_BUDGET.get();
        var near = ACTIVE.values().stream().filter(state -> state.base().distanceToSqr(mc.player.position()) <= range * range)
                .sorted(Comparator.comparingDouble(state -> state.base().distanceToSqr(mc.player.position()))).limit(8).toList();
        for (State state : near) {
            if (state.growth(now) <= 0 || state.fade(now) <= 0) continue;
            // Three staggered lanes establish a readable spiral. Extra density
            // remains bounded so overlapping smoke quads cannot become a solid column.
            int wanted = Mth.clamp((int) Math.ceil(3 * BridgeConfig.HURRICANE_DENSITY.get()), 1, 5);
            for (int i = 0; i < wanted && budget > 0; i++, budget--) {
                double fraction = level.random.nextDouble() * 0.92 + 0.04;
                double lane = i % 3;
                double phase = lane * Math.PI * 2 / 3.0;
                double angle = phase + fraction * 12.0 + (level.random.nextDouble() - 0.5) * 0.35;
                mc.particleEngine.createParticle(BridgeParticles.VORTEX_CLOUD.get(), state.packet().x(), state.packet().y(), state.packet().z(),
                        state.packet().id(), fraction, angle);
                emittedParticles++;
            }
            if ((state.packet().elements() & ElementalStyle.FIRE) != 0) {
                // DragonFireParticle has a broad projectile-like silhouette;
                // use Iron's small embers and fiery smoke so fire stays within
                // the vortex instead of reading as separate fireballs.
                int flames = Math.min(3, Math.max(0, budget));
                for (int i = 0; i < flames; i++, budget--) {
                    double fraction = level.random.nextDouble();
                    double angle = level.random.nextDouble() * Math.PI * 2;
                    double r = state.packet().radius() * (0.25 + 0.55 * fraction);
                    double x = state.packet().x() + Math.cos(angle) * r;
                    double z = state.packet().z() + Math.sin(angle) * r;
                    double y = state.packet().y() + fraction * state.packet().height();
                    Vec3 tangent = new Vec3(-Math.sin(angle), 0.045, Math.cos(angle)).scale(0.10);
                    mc.particleEngine.createParticle(IronVisualResources.embers(), x, y, z,
                            tangent.x, tangent.y, tangent.z);
                    emittedParticles++;
                }
                if (budget > 0) {
                    double fraction = level.random.nextDouble();
                    double angle = level.random.nextDouble() * Math.PI * 2;
                    double r = state.packet().radius() * level.random.nextDouble();
                    mc.particleEngine.createParticle(IronVisualResources.fierySmoke(),
                            state.packet().x() + Math.cos(angle) * r,
                            state.packet().y() + fraction * state.packet().height(),
                            state.packet().z() + Math.sin(angle) * r,
                            -Math.sin(angle) * 0.035, 0.025, Math.cos(angle) * 0.035);
                    budget--;
                    emittedParticles++;
                }
            }
        }
    }
    static State state(int id, ClientLevel level) {
        if (trackedWorld.get() != level || !BridgeConfig.ENABLED.get()) return null;
        State state = ACTIVE.get(id);
        return state != null && state.expires() > level.getGameTime() ? state : null;
    }
    public static boolean fire(int id, ClientLevel level) {
        State state = state(id, level);
        return state != null && (state.packet().elements() & ElementalStyle.FIRE) != 0;
    }
    // Called by actual particle render(), not merely by receipt of a field packet.
    static void particleRendered(int id) { renderedFrames++; lastRenderedId = id; }
    private static ClientLevel world() {
        ClientLevel current = Minecraft.getInstance().level;
        if (current == null || trackedWorld.get() != current) {
            ACTIVE.clear(); trackedWorld = new WeakReference<>(current); lastRenderedId = -1;
        }
        return current;
    }
    public static int activeCount() { return ACTIVE.size(); }
    public static long renderedFrames() { return renderedFrames; }
    public static long emittedParticles() { return emittedParticles; }
    public static int lastRenderedId() { return lastRenderedId; }
    private TornadoVisuals() {}
}
