package dev.aetherfall.lwe.life;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.life.Activity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Fiscal dos moradores com corpo (item 1.6): conta quem ficou parado mais de 1 minuto <b>sem motivo</b> e quem ficou na
 * água. Motivo é dormir, comer, sentar, conversar, pescar, cortar, minerar, construir, lutar, estar num posto (vigia,
 * nave). Cada corpo se mede sozinho a cada 5 s; {@code /lwe diag idle} mostra o resultado e o log do servidor recebe um
 * resumo a cada 5 minutos se houver alguém parado ou na água. Só em memória.
 */
public final class IdleWatch {
    private IdleWatch() {}

    /** Parado mais que isso sem motivo conta (1 minuto). */
    public static final long IDLE_TICKS = 1200;
    /** Boiando parado na água mais que isso conta (10 s). */
    public static final long WET_TICKS = 200;

    private static final class Track {
        Vec3 pos, wetPos;
        long still, wetSince = -1;
        boolean flaggedIdle, flaggedWet;
    }

    private static final Map<UUID, Track> TRACKS = new HashMap<>();
    private static long idleEvents, wetEvents, samples, lastLog;
    private static final List<String> recent = new ArrayList<>();

    public static void sample(CivilianBody b, long now) {
        if (b.persona().isEmpty()) return; // corpo de prévia
        samples++;
        // Por morador (o corpo muda de id quando some e volta perto do jogador).
        Track t = TRACKS.computeIfAbsent(b.persona().get().id(), k -> new Track());
        if (t.pos == null || t.pos.distanceToSqr(b.position()) > 1.0 || excused(b)) {
            t.pos = b.position();
            t.still = now;
            t.flaggedIdle = false;
        } else if (now - t.still >= IDLE_TICKS && !t.flaggedIdle) {
            t.flaggedIdle = true;
            idleEvents++;
            note("parado", b, now - t.still);
        }
        boolean wet = b.isInWater() && b.fishing == null && b.getVehicle() == null && !b.onRope();
        // Atravessar um rio nadando é normal; problema é ficar boiando parado (andou menos de 2 blocos em 5 s).
        boolean swimming = wet && t.wetPos != null && t.wetPos.distanceToSqr(b.position()) > 4.0;
        t.wetPos = wet ? b.position() : null;
        if (!wet || swimming) {
            t.wetSince = -1;
            t.flaggedWet = false;
        } else {
            if (t.wetSince < 0) t.wetSince = now;
            if (now - t.wetSince >= WET_TICKS && !t.flaggedWet) {
                t.flaggedWet = true;
                wetEvents++;
                note("parado na água", b, now - t.wetSince);
            }
        }
        if (TRACKS.size() > 1024) TRACKS.clear();
        if (now - lastLog >= 6000) {
            lastLog = now;
            long idleNow = TRACKS.values().stream().filter(x -> x.flaggedIdle).count();
            long wetNow = TRACKS.values().stream().filter(x -> x.flaggedWet).count();
            if (idleNow + wetNow > 0)
                LivingWorld.LOG.info("Living World: moradores com problema agora: {} parados >1 min sem motivo, {} na água "
                        + "(desde o início: {} e {}). {}", idleNow, wetNow, idleEvents, wetEvents, VillageLeisure.summary());
        }
    }

    /** Há quantos ticks este morador está parado sem motivo (0 se está andando ou ocupado de propósito). */
    public static long idleTicks(CivilianBody b, long now) {
        Track t = b.persona().map(p -> TRACKS.get(p.id())).orElse(null);
        if (t == null || t.pos == null || t.pos.distanceToSqr(b.position()) > 1.0 || excused(b)) return 0;
        return Math.max(0, now - t.still);
    }

    /** Parado de propósito: dormindo, comendo, sentado, conversando, trabalhando no lugar, lutando, num posto. */
    static boolean excused(CivilianBody b) {
        Activity a = b.activity().orElse(null);
        return a == Activity.SLEEP || b.isEating() || b.hands() != 0 || VillageLeisure.busy(b) || b.fishing != null
                || b.treeTarget() != null || b.mineTarget() != null || b.getTarget() != null || b.onDuty()
                || b.climbing() || b.workedRecently() || b.isLookout() || b.getVehicle() != null;
    }

    private static void note(String what, CivilianBody b, long ticks) {
        String line = String.format(Locale.ROOT, "%s %s %ds em %d %d %d (%s, mãos %d)", b.getName().getString(), what, ticks / 20,
                b.getBlockX(), b.getBlockY(), b.getBlockZ(), b.activity().map(Enum::name).orElse("?"), b.hands());
        recent.add(line);
        if (recent.size() > 20) recent.remove(0);
    }

    /** Linhas para o comando {@code /lwe diag idle}. */
    public static List<String> report() {
        List<String> out = new ArrayList<>();
        long idleNow = TRACKS.values().stream().filter(x -> x.flaggedIdle).count();
        long wetNow = TRACKS.values().stream().filter(x -> x.flaggedWet).count();
        out.add(String.format(Locale.ROOT, "Moradores olhados: %d (%d amostras). Agora: %d parados >1 min sem motivo, %d na água.",
                TRACKS.size(), samples, idleNow, wetNow));
        out.add(String.format(Locale.ROOT, "Desde o início: %d vezes parado sem motivo, %d vezes na água. %s",
                idleEvents, wetEvents, VillageLeisure.summary()));
        if (!recent.isEmpty()) out.add("Últimos casos: " + String.join(" · ", recent.subList(Math.max(0, recent.size() - 8), recent.size())));
        return out;
    }

    public static long idleEvents() { return idleEvents; }
    public static long wetEvents() { return wetEvents; }

    public static void reset() {
        TRACKS.clear();
        recent.clear();
        idleEvents = wetEvents = samples = 0;
    }
}
