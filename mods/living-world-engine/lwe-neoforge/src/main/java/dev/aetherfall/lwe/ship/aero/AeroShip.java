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
    /** Nave sem timão: alavancas de virar (nulas numa nave com timão) e o lado que cada uma vira (±1). */
    @Nullable public BlockPos turnLeft, turnRight;
    public int turnSign = 1;
    /** Nave sem timão: alavanca de aceleração da hélice principal (nula: a hélice é ligada pela alavanca do câmbio). */
    @Nullable public BlockPos thrust;
    /** Alavanca comum que inverte a hélice (nula: não tem) e o estado dela que leva a nave para a frente. */
    @Nullable public BlockPos reverse;
    public boolean reverseForward = true;
    /** Onde o capitão fica de pé, se o modelo diz (nulo: atrás do timão, no chão). */
    @Nullable public BlockPos captainSpot;
    /** Outras alavancas de queimador e outros motores (recebem o mesmo sinal e o mesmo carvão). */
    public final List<BlockPos> extraLift = new ArrayList<>();
    public final List<BlockPos> extraEngines = new ArrayList<>();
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
    /** Altitude de cruzeiro guardada enquanto a corda está ancorada (salva: o servidor pode reiniciar no meio). */
    public double ropeCruiseY = Double.NaN;
    /** Poste em terra onde a corda está amarrada (sobrevive a reinício do servidor). */
    public BlockPos moorPost;
    /** Logo depois de montar, alguns blocos somem do plot (barris, alçapões): até este tick, são recolocados. */
    public transient long restoreUntil;
    /** Há um mago vivo a bordo: a nave rodeia o inimigo mais perto, ao alcance das magias. */
    transient boolean mageAboard;
    /** Tripulantes que atiram de longe (besta, arco ou mago), contados a cada passo da tripulação. */
    transient int shootersAboard;
    /** Sem bala de canhão, seguindo a luta de perto com os atiradores (capitão corajoso e em vantagem). */
    transient boolean closeFight;
    /** Destino em que a nave vai pousar (ver {@link ShipApproach}): o capitão desce em rampa e olha o caminho. */
    public transient Vec3 landTarget;
    /** Ajuste fino para ancorar: andar uns blocos só para a frente ou para trás, sem virar (null = nenhum). */
    @Nullable transient Vec3 nudge;
    transient Vec3 routeFor;
    transient double routeY = Double.NaN;
    /** Raio do casco e quanto ele desce abaixo do centro (calculados uma vez por carga). */
    transient double hullR = Double.NaN, hullBelow = Double.NaN;
    /** Carvão a bordo para o motor. */
    public int coal;
    public State state = State.CREWED;
    /** Canhões a bordo (posição no plot e para onde a boca aponta no plot). */
    public final List<Cannon> cannons = new ArrayList<>();
    /** Balas de canhão a bordo (compartilhadas por todos os canhões). */
    public int ammo;
    /** Alvo pedido por comando (teste): o artilheiro atira nesse ponto até {@code fireUntil}. */
    @Nullable Vec3 fireAt;
    long fireUntil;

    /** Projeto da nave: cada bloco (posição no plot) e o estado que tinha ao ser montada. Base do reparo. */
    public final List<BlockPos> designPos = new ArrayList<>();
    public final List<net.minecraft.world.level.block.state.BlockState> designState = new ArrayList<>();
    /** Dados dos blocos com conteúdo (frequência do link de redstone, ajuste do queimador…), por posição no plot. */
    public final java.util.Map<BlockPos, CompoundTag> designData = new java.util.HashMap<>();
    /** Onde o vigia fica (com a luneta), no plot; nulo se o modelo não tem vigia. */
    @Nullable public BlockPos lookout;
    /** Até quando dura o alarme do vigia (tick do jogo) e quem ele avistou. */
    long alarmUntil;
    /** Desde quando (tick) a nave está sem tripulação e fora do mundo carregado; 0 = não está. */
    public long orphanSince;
    /** Até quando o porto amigo não tinha o que faltava (bala): não insiste. */
    transient long supplyDryUntil;
    /** Quando tentar de novo montar a nave do papel perto do jogador, e quando avisar de novo no log. */
    transient long unstowRetry, unstowLogAt;
    /** Lado em que o capitão está virando (+1/-1), para não hesitar com o alvo bem atrás. */
    transient int turnDir;
    long lastWatch;
    /** Para onde voltar quando o combate acabar (destino anterior ou ponto onde estava parada). */
    @Nullable Vec3 resume;
    /** Balão rasgando depois que a tripulação morreu: último bloco perdido e quantos já foram. */
    long lastTear;
    int torn;
    /** Já explodiu depois de perder a tripulação. */
    boolean exploded;
    /** Última notícia de combate (vigia e canhões), mostrada no info. */
    String combat = "";
    @Nullable UUID alarmTarget;
    /** Lugar de folga de cada tripulante fora do posto (troca de tempos em tempos). */
    final java.util.Map<UUID, BlockPos> idleSpot = new java.util.HashMap<>();
    long idleShuffle;

    /**
     * Giro com que o modelo foi montado (quartos de volta). O Sable monta sem girar o plot, então a proa
     * no plot é o +X do modelo girado por isto.
     */
    public int bowRot;
    /** Corda de embarque: carretel, manivela e onde fica quem gira (no plot); gancho solto (no plot do gancho). */
    @Nullable public BlockPos winch, crank, crankPost, hook;
    /** Outras peças da corda (caixa de engrenagens e eixo, quando o carretel fica embaixo do balão). */
    public final List<BlockPos> ropeParts = new ArrayList<>();
    /** A beirada da portinhola: onde se fica de pé para passar do convés para a corda (no plot). */
    @Nullable public BlockPos board;

    /** Serviço da nave (patrulha, cargueiro, transporte); null: só obedece a ordens. */
    @Nullable public ShipMission mission;
    /** Escolta: número da nave que esta acompanha; -1 nenhuma. */
    public int escortOf = -1;
    /** Jogadores a bordo com contrato de escolta. */
    public final List<ShipContract.Contract> contracts = new ArrayList<>();

    /** Para onde a proa aponta no modelo antes de girar (os primeiros modelos, +X; o Starter, +Z). */
    public net.minecraft.core.Direction bowBase = net.minecraft.core.Direction.EAST;
    /**
     * O leme do modelo não vira a nave sozinho (o do Starter fica num rolamento e as velas dele não pegam vento no
     * Sable): quem segura o timão faz a curva pela física, numa velocidade de giro proporcional ao timão.
     */
    public boolean turnAssist;
    /** Sem ordem, o diretor manda a nave conforme a facção (ShipDirector). */
    public boolean auto = true;
    /** Quantos tripulantes cabem no convés (0: sem limite). Num convés pequeno e sem amurada, gente demais cai. */
    public int maxCrew;
    /** Último ângulo pedido ao timão (NaN: ninguém segurando). */
    transient float helmCmd = Float.NaN;
    /** Velocidade à frente que o capitão quer (blocos/s; negativa = ré). Só vale com a hélice ligada e o motor inteiro. */
    transient double thrustWant;
    /** Guinada de combate: até quando, e quanto de rumo (graus) e altura (blocos). */
    transient long jinkUntil;
    transient double jinkYaw, jinkY;
    /** Último alvo de canhão na nave inimiga (para o status) e a distância dele. */
    transient String aimWhat = "";
    transient double aimDist;
    /** Ordem em que os artilheiros ocupam os canhões (índices de {@link #cannons}) e quando foi decidida. */
    transient final List<Integer> gunOrder = new ArrayList<>();
    transient long gunOrderAt = -100000;

    /** Direção da proa no plot. */
    public net.minecraft.world.phys.Vec3 bowLocal() {
        net.minecraft.core.Direction d = net.minecraft.world.level.block.Rotation.values()[bowRot & 3].rotate(bowBase);
        return new net.minecraft.world.phys.Vec3(d.getStepX(), 0, d.getStepZ());
    }

    /**
     * Nave "no papel" (ver {@link PaperShips}): longe de qualquer jogador ela não existe no Sable, só como este
     * registro, que voa em linha reta, gasta carvão, cumpre a missão e luta por conta. Volta a ser nave de verdade
     * quando um jogador chega perto.
     */
    public boolean paper;
    public Vec3 paperPos = Vec3.ZERO;
    public float paperYaw;
    /** Blocos do projeto que estavam quebrados (índices de {@link #designPos}; vale para o mesmo modelo e giro). */
    public final List<Integer> paperBroken = new ArrayList<>();
    /** Canhões e corda que a nave tem (para o diretor decidir a missão sem a nave montada). */
    public int paperGuns;
    public boolean paperRope;
    /** Vila que construiu a nave (estaleiro); nula para naves postas por comando. */
    @Nullable public UUID home;
    /** No papel: descansa na vila até este tick depois de uma missão (não é salvo). */
    transient long paperRest;
    /** Velocidade de cruzeiro medida (blocos/s; NaN: ainda não voou). */
    public double cruise = Double.NaN;

    /** Material de reparo a bordo (1 por bloco consertado). */
    public int repairStock;
    /** Reabastecimento na vila amiga (ver {@link ShipSupply}). */
    public final ShipSupply.State supply = new ShipSupply.State();

    // Reparo (transitório: refeito pela varredura depois de reiniciar)
    final java.util.LinkedHashSet<Integer> damaged = new java.util.LinkedHashSet<>();
    final java.util.Map<UUID, ShipRepair.Job> jobs = new java.util.HashMap<>();
    int scanAt;

    public static final class Cannon {
        public final BlockPos pos;
        public final net.minecraft.core.Direction facing;
        long lastShot = -100000;

        public Cannon(BlockPos pos, net.minecraft.core.Direction facing) {
            this.pos = pos;
            this.facing = facing;
        }

        /** Onde o artilheiro fica: atrás da culatra. */
        public BlockPos post() {
            return pos.relative(facing.getOpposite());
        }
    }

    // Transitório (não salvo)
    float manualHelm = Float.NaN;
    long lastThrottleChange;
    /** Para o capitão prever a subida/descida: a última velocidade vertical medida e quando. */
    double lastVy = Double.NaN;
    long lastVyAt;
    /** Alavanca do queimador "contínua" que o capitão quer (NaN: começa da atual) e o resto para alternar pontos. */
    double burnerWant = Double.NaN, dither;
    long lostAt = -1;
    /** Os links de redstone da nave já ganharam a frequência própria dela nesta carga do mundo. */
    boolean linksTuned;
    /** Altura extra que o capitão pede quando a nave fica presa (transitória). */
    double climb = 0;
    long stuckSince = -1;
    /** Caíram da nave e estão em terra: só voltam subindo pela corda quando a nave ancorar (ou morrem lá). */
    public final java.util.Set<UUID> fallen = new java.util.HashSet<>();
    /** Mapa andável da nave e o que cada tripulante de folga está fazendo (ShipWalk, ShipLife). */
    transient ShipWalk.Grid walkGrid;
    final transient java.util.Map<UUID, ShipLife.Life> life = new java.util.HashMap<>();
    /** Dando ré até este tick (bateu de frente ou ia bater); e se a hélice está invertida agora. */
    transient long backUntil;
    transient boolean backing;
    double fallPeak;
    @Nullable UUID lastCaptain;
    /** Altura em que a nave ficou sem ninguém no timão (o balão segura ali até alguém assumir). */
    transient double orphanY = Double.NaN;
    String status = "";
    /** Combate (transitório): manobra atual do capitão, desde quando, próxima reavaliação e forças estimadas. */
    ShipTactics.Tactic tactic = ShipTactics.Tactic.CRUISE;
    long tacticSince;
    long nextAssess;
    long corneredSince = -1;
    /** Lado da volta em torno do inimigo (+1 ou -1; 0 = ainda não escolhido). */
    int orbitSign;
    double myPower, foePower;
    /** Onde a nave estava quando o combate começou (o limite de perseguição conta daqui). */
    @Nullable Vec3 engagedFrom;
    /** Tripulantes vivos na última contagem. */
    int aliveCrew;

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

    public boolean leverHelm() {
        return turnLeft != null && turnRight != null;
    }

    private static void putList(CompoundTag t, String k, List<BlockPos> l) {
        long[] a = new long[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i).asLong();
        t.putLongArray(k, a);
    }

    private static void getList(CompoundTag t, String k, List<BlockPos> into) {
        for (long v : t.getLongArray(k)) into.add(BlockPos.of(v));
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        if (turnLeft != null) t.putLong("turn_l", turnLeft.asLong());
        if (turnRight != null) t.putLong("turn_r", turnRight.asLong());
        t.putInt("turn_sign", turnSign);
        if (exploded) t.putBoolean("exploded", true);
        if (thrust != null) t.putLong("thrust", thrust.asLong());
        if (reverse != null) t.putLong("reverse", reverse.asLong());
        t.putBoolean("reverse_fwd", reverseForward);
        if (captainSpot != null) t.putLong("captain_spot", captainSpot.asLong());
        putList(t, "extra_lift", extraLift);
        putList(t, "extra_engines", extraEngines);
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
            if (fallen.contains(u)) e.putBoolean("fallen", true);
            c.add(e);
        }
        t.put("crew", c);
        if (target != null) {
            t.putDouble("tx", target.x);
            t.putDouble("ty", target.y);
            t.putDouble("tz", target.z);
        }
        if (!Double.isNaN(holdY)) t.putDouble("hold_y", holdY);
        if (!Double.isNaN(ropeCruiseY)) t.putDouble("rope_cruise_y", ropeCruiseY);
        if (resume != null) {
            t.putDouble("rx", resume.x);
            t.putDouble("ry", resume.y);
            t.putDouble("rz", resume.z);
        }
        var ropeOp = ShipRope.save(this);
        if (ropeOp != null) t.put("rope_op", ropeOp);
        t.putInt("coal", coal);
        t.putInt("ammo", ammo);
        ListTag cs = new ListTag();
        for (Cannon cn : cannons) {
            CompoundTag e = new CompoundTag();
            e.putLong("pos", cn.pos.asLong());
            e.putString("facing", cn.facing.getSerializedName());
            cs.add(e);
        }
        t.put("cannons", cs);
        t.putInt("repair_stock", repairStock);
        if (orphanSince > 0) t.putLong("orphan_since", orphanSince);
        // Fora do papel guarda a última posição vista: depois de reiniciar, a nave em serviço recarrega o chunk dali.
        t.putDouble("px", paperPos.x); t.putDouble("py", paperPos.y); t.putDouble("pz", paperPos.z);
        if (paper) {
            t.putBoolean("paper", true);
            t.putFloat("pyaw", paperYaw);
            t.putIntArray("pbroken", paperBroken.stream().mapToInt(Integer::intValue).toArray());
        }
        t.putInt("pguns", paperGuns);
        if (!Double.isNaN(cruise)) t.putDouble("cruise", cruise);
        if (paperRope) t.putBoolean("prope", true);
        if (home != null) t.putUUID("home", home);
        supply.save(t);
        if (bowRot != 0) t.putInt("bow_rot", bowRot);
        if (bowBase != net.minecraft.core.Direction.EAST) t.putString("bow_base", bowBase.getName());
        if (turnAssist) t.putBoolean("turn_assist", true);
        if (!auto) t.putBoolean("manual", true);
        if (maxCrew > 0) t.putInt("max_crew", maxCrew);
        put(t, "lookout", lookout);
        put(t, "winch", winch);
        put(t, "crank", crank);
        put(t, "crank_post", crankPost);
        put(t, "hook", hook);
        put(t, "moor_post", moorPost);
        putList(t, "rope_parts", ropeParts);
        put(t, "board", board);
        if (!designPos.isEmpty()) {
            java.util.Map<net.minecraft.world.level.block.state.BlockState, Integer> index = new java.util.HashMap<>();
            ListTag palette = new ListTag();
            int[] idx = new int[designPos.size()];
            long[] pos = new long[designPos.size()];
            for (int i = 0; i < designPos.size(); i++) {
                var st = designState.get(i);
                Integer k = index.get(st);
                if (k == null) {
                    k = palette.size();
                    index.put(st, k);
                    palette.add(net.minecraft.nbt.NbtUtils.writeBlockState(st));
                }
                idx[i] = k;
                pos[i] = designPos.get(i).asLong();
            }
            CompoundTag dz = new CompoundTag();
            dz.put("palette", palette);
            dz.putIntArray("state", idx);
            dz.putLongArray("pos", pos);
            ListTag data = new ListTag();
            for (var e : designData.entrySet()) {
                CompoundTag x = new CompoundTag();
                x.putLong("p", e.getKey().asLong());
                x.put("d", e.getValue());
                data.add(x);
            }
            dz.put("data", data);
            t.put("design", dz);
        }
        t.putString("state", state.name());
        put(t, "min", min);
        put(t, "max", max);
        if (mission != null) t.put("mission", mission.save());
        if (escortOf >= 0) t.putInt("escort_of", escortOf);
        if (!contracts.isEmpty()) {
            net.minecraft.nbt.ListTag cl = new net.minecraft.nbt.ListTag();
            for (ShipContract.Contract k : contracts) cl.add(k.save());
            t.put("contracts", cl);
        }
        return t;
    }

    public static AeroShip load(CompoundTag t) {
        List<BlockPos> deck = new ArrayList<>();
        for (Tag x : t.getList("deck", Tag.TAG_LONG)) deck.add(BlockPos.of(((LongTag) x).getAsLong()));
        AeroShip s = new AeroShip(t.getInt("id"), t.getString("template"), BlockPos.of(t.getLong("helm")), BlockPos.of(t.getLong("post")),
                get(t, "throttle"), get(t, "engine_lever"), get(t, "engine"), get(t, "burner"), deck);
        for (Tag x : t.getList("crew", Tag.TAG_COMPOUND)) {
            s.crew.add(((CompoundTag) x).getUUID("id"));
            if (((CompoundTag) x).getBoolean("fallen")) s.fallen.add(((CompoundTag) x).getUUID("id"));
        }
        if (t.contains("tx")) s.target = new Vec3(t.getDouble("tx"), t.getDouble("ty"), t.getDouble("tz"));
        if (t.contains("hold_y")) s.holdY = t.getDouble("hold_y");
        if (t.contains("rope_cruise_y")) s.ropeCruiseY = t.getDouble("rope_cruise_y");
        s.exploded = t.getBoolean("exploded");
        s.turnLeft = get(t, "turn_l");
        s.turnRight = get(t, "turn_r");
        if (t.contains("turn_sign")) s.turnSign = t.getInt("turn_sign");
        s.thrust = get(t, "thrust");
        s.reverse = get(t, "reverse");
        if (t.contains("reverse_fwd")) s.reverseForward = t.getBoolean("reverse_fwd");
        s.captainSpot = get(t, "captain_spot");
        getList(t, "extra_lift", s.extraLift);
        getList(t, "extra_engines", s.extraEngines);
        if (t.contains("rx")) s.resume = new Vec3(t.getDouble("rx"), t.getDouble("ry"), t.getDouble("rz"));
        s.coal = t.getInt("coal");
        s.ammo = t.getInt("ammo");
        s.repairStock = t.getInt("repair_stock");
        s.orphanSince = t.getLong("orphan_since");
        s.paper = t.getBoolean("paper");
        s.paperPos = new Vec3(t.getDouble("px"), t.getDouble("py"), t.getDouble("pz"));
        if (s.paper) {
            s.paperYaw = t.getFloat("pyaw");
            for (int i : t.getIntArray("pbroken")) s.paperBroken.add(i);
        }
        s.paperGuns = t.getInt("pguns");
        if (t.contains("cruise")) s.cruise = t.getDouble("cruise");
        s.paperRope = t.getBoolean("prope");
        if (t.hasUUID("home")) s.home = t.getUUID("home");
        s.supply.load(t);
        s.bowRot = t.getInt("bow_rot");
        if (t.contains("bow_base")) {
            net.minecraft.core.Direction b = net.minecraft.core.Direction.byName(t.getString("bow_base"));
            if (b != null && b.getAxis().isHorizontal()) s.bowBase = b;
        }
        s.turnAssist = t.getBoolean("turn_assist");
        s.auto = !t.getBoolean("manual");
        s.maxCrew = t.getInt("max_crew");
        s.lookout = get(t, "lookout");
        s.winch = get(t, "winch");
        s.crank = get(t, "crank");
        s.crankPost = get(t, "crank_post");
        s.hook = get(t, "hook");
        s.moorPost = get(t, "moor_post");
        getList(t, "rope_parts", s.ropeParts);
        s.board = get(t, "board");
        if (t.contains("design")) {
            CompoundTag d = t.getCompound("design");
            ListTag palette = d.getList("palette", Tag.TAG_COMPOUND);
            List<net.minecraft.world.level.block.state.BlockState> states = new ArrayList<>();
            for (Tag x : palette)
                states.add(net.minecraft.nbt.NbtUtils.readBlockState(net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup(), (CompoundTag) x));
            int[] idx = d.getIntArray("state");
            long[] pos = d.getLongArray("pos");
            for (int i = 0; i < Math.min(idx.length, pos.length); i++) {
                if (idx[i] < 0 || idx[i] >= states.size()) continue;
                s.designPos.add(BlockPos.of(pos[i]));
                s.designState.add(states.get(idx[i]));
            }
            for (Tag x : d.getList("data", Tag.TAG_COMPOUND))
                s.designData.put(BlockPos.of(((CompoundTag) x).getLong("p")), ((CompoundTag) x).getCompound("d"));
        }
        for (Tag x : t.getList("cannons", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) x;
            net.minecraft.core.Direction f = net.minecraft.core.Direction.byName(e.getString("facing"));
            if (f != null) s.cannons.add(new Cannon(BlockPos.of(e.getLong("pos")), f));
        }
        s.min = get(t, "min");
        s.max = get(t, "max");
        try {
            s.state = State.valueOf(t.getString("state"));
        } catch (IllegalArgumentException e) {
            s.state = State.CREWED;
        }
        if (t.contains("mission")) s.mission = ShipMission.load(t.getCompound("mission"));
        s.escortOf = t.contains("escort_of") ? t.getInt("escort_of") : -1;
        for (net.minecraft.nbt.Tag e : t.getList("contracts", net.minecraft.nbt.Tag.TAG_COMPOUND))
            s.contracts.add(ShipContract.Contract.load((CompoundTag) e));
        if (t.contains("rope_op")) ShipRope.restore(s, t.getCompound("rope_op"));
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
