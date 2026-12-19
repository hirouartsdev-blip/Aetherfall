package dev.aetherfall.lwe.sim.settlement;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.persist.Codecs;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A muralha de uma vila (pedido do dono, 2026-12-16): por onde passa ({@link #loop()}, torta, em volta das casas), de
 * que é feita ({@link Stage}), quanto já foi feito no papel e no mundo, e o anel antigo que será desmanchado quando o
 * novo, maior, ficar pronto.
 *
 * <p>A obra anda nos números (blocos por dia, gastando material do estoque); o lado do jogo põe os blocos no mundo só
 * onde o chão está carregado e até onde o papel já chegou. Vai no save em {@code communities.walls} (campo novo e
 * opcional).
 */
public final class WallWork {
    /**
     * Do que é o muro agora: cerca básica colada nas casas (vila pequena), paliçada com corredor (15 moradores), pedra
     * (Cidade, só quem sabe). Pedido do dono, 2026-12-16: "um vilarejo simples começa com um muro e terreno pequeno e
     * depois vai expandindo".
     */
    public enum Stage { FENCE, PALISADE, STONE }

    public static final Codec<Stage> STAGE_CODEC = Codecs.enumCodec(Stage.class);

    public static final Codec<WallWork> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.UUID_CODEC.fieldOf("settlement").forGetter(w -> w.settlement),
            Codec.INT.optionalFieldOf("generation", 1).forGetter(w -> w.generation),
            STAGE_CODEC.optionalFieldOf("stage", Stage.PALISADE).forGetter(w -> w.stage),
            Codec.LONG.listOf().optionalFieldOf("loop", List.of()).forGetter(w -> w.loop),
            Codec.LONG.listOf().optionalFieldOf("old_loop", List.of()).forGetter(w -> w.oldLoop),
            Codec.INT.optionalFieldOf("total", 0).forGetter(w -> w.total),
            Codec.INT.optionalFieldOf("built", 0).forGetter(w -> w.built),
            Codec.INT.optionalFieldOf("placed", 0).forGetter(w -> w.placed),
            Codec.LONG.optionalFieldOf("started", 0L).forGetter(w -> w.started),
            Codec.LONG.optionalFieldOf("finished", -1L).forGetter(w -> w.finished),
            Codec.BOOL.optionalFieldOf("refined", false).forGetter(w -> w.refined)
    ).apply(i, (s, gen, stage, loop, old, total, built, placed, started, finished, refined) -> {
        WallWork w = new WallWork(s, gen, stage, new ArrayList<>(loop), started);
        w.oldLoop.addAll(old);
        w.total = total;
        w.built = built;
        w.placed = placed;
        w.finished = finished;
        w.refined = refined;
        return w;
    }));

    private final UUID settlement;
    private final int generation;
    private Stage stage;
    private final List<Long> loop;
    private final List<Long> oldLoop = new ArrayList<>();
    private int total, built, placed;
    private final long started;
    private long finished = -1;
    private boolean refined;

    public WallWork(UUID settlement, int generation, Stage stage, List<Long> loop, long started) {
        this.settlement = settlement;
        this.generation = generation;
        this.stage = stage;
        this.loop = loop;
        this.started = started;
    }

    public static long cell(int x, int z) { return ((long) x << 32) | (z & 0xffffffffL); }
    public static int x(long c) { return (int) (c >> 32); }
    public static int z(long c) { return (int) c; }

    public UUID settlement() { return settlement; }
    public int generation() { return generation; }
    public Stage stage() { return stage; }
    /** A linha do muro em ordem (cada passo 1 bloco para um lado), como {@link #cell}. */
    public List<Long> loop() { return loop; }
    /** O anel anterior, que é desmanchado quando este fica pronto (vazio na primeira muralha). */
    public List<Long> oldLoop() { return oldLoop; }
    public int total() { return total; }
    public int built() { return built; }
    public int placed() { return placed; }
    public long started() { return started; }
    public long finished() { return finished; }
    public boolean done() { return finished >= 0; }
    /** O lado do jogo já conferiu a linha no mundo (desviou de construções que existiam). */
    public boolean refined() { return refined; }

    public void setTotal(int t) { total = Math.max(1, t); }
    public void setPlaced(int p) { placed = Math.max(placed, p); }

    /** Troca a linha (só antes do primeiro bloco no mundo). */
    public boolean refine(List<Long> newLoop, int newTotal) {
        if (placed > 0) { refined = true; return false; }
        loop.clear();
        loop.addAll(newLoop);
        setTotal(newTotal);
        if (built >= total && finished < 0) finished = started; // já tinha material para tudo
        refined = true;
        return true;
    }

    /** A vila chegou a Cidade: o muro passa a ser de pedra; a obra recomeça trecho por trecho por cima da paliçada. */
    public void upgrade(Stage to, int newTotal, long now) {
        if (to == stage) return;
        stage = to;
        built = 0;
        placed = 0;
        finished = -1;
        setTotal(newTotal);
    }

    /** Avança no papel; devolve verdadeiro se terminou agora. */
    public boolean advance(int blocks, long now) {
        if (done() || blocks <= 0) return false;
        built = Math.min(total, built + blocks);
        if (built >= total) { finished = now; return true; }
        return false;
    }

    /** Fração pronta no papel (0..1). */
    public float progress() { return done() ? 1f : total <= 0 ? 0f : Math.min(1f, built / (float) total); }
}
