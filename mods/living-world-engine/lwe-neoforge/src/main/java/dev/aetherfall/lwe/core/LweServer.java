package dev.aetherfall.lwe.core;

import dev.aetherfall.lwe.life.FoodBooks;
import dev.aetherfall.lwe.life.ItemCatalogs;
import dev.aetherfall.lwe.sim.economy.AnimalDef;
import dev.aetherfall.lwe.sim.economy.CropDef;
import dev.aetherfall.lwe.sim.economy.GatherDef;
import dev.aetherfall.lwe.world.RegionSurveyor;
import dev.aetherfall.lwe.build.Blueprint;
import dev.aetherfall.lwe.build.BlueprintAnalyzer;
import dev.aetherfall.lwe.build.BlueprintReader;
import dev.aetherfall.lwe.build.MaterialBooks;
import dev.aetherfall.lwe.sim.build.BuildingDef;
import dev.aetherfall.lwe.sim.build.BuildingPlan;
import dev.aetherfall.lwe.sim.build.Blueprints;
import dev.aetherfall.lwe.sim.id.Key;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
import dev.aetherfall.lwe.sim.civ.Definitions;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.LweSavedData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Optional;

/**
 * Estado do Living World enquanto um servidor está rodando. Criado em {@code ServerStarting},
 * descartado em {@code ServerStopped}. Nada aqui existe no cliente.
 */
public final class LweServer {
    private static volatile Definitions definitions = Definitions.EMPTY;
    private static volatile LweServer instance;
    private static volatile List<CropDef> crops = List.of();
    private static volatile List<AnimalDef> animals = List.of();
    private static volatile List<GatherDef> gatherables = List.of();
    private static volatile List<BuildingDef> buildingDefs = List.of();
    private static volatile List<dev.aetherfall.lwe.sim.settlement.FoundingDef> foundingDefs = List.of();

    public static void setFoundingDefinitions(List<dev.aetherfall.lwe.sim.settlement.FoundingDef> defs) { foundingDefs = List.copyOf(defs); }
    public static List<dev.aetherfall.lwe.sim.settlement.FoundingDef> foundingDefinitions() { return foundingDefs; }
    /** Blocos de cada construção, na ordem de obra (só do lado do jogo; a simulação vê o BuildingPlan). */
    private final java.util.Map<Key, Blueprint> blueprintBlocks = new java.util.HashMap<>();
    private dev.aetherfall.lwe.build.WoodPalettes woodPalettes = new dev.aetherfall.lwe.build.WoodPalettes(java.util.Map.of());

    private final MinecraftServer server;
    private final LweSavedData saved;
    private final WorldSim sim;
    private final EmbodimentManager embodiment;
    private final BudgetScheduler scheduler;
    private final RegionSurveyor surveyor;
    private final dev.aetherfall.lwe.world.Founder founder;
    private final dev.aetherfall.lwe.build.BuildPlacer placer;
    private final dev.aetherfall.lwe.build.RoadBuilder roads;
    private final dev.aetherfall.lwe.build.wall.WallBuilder walls;
    private final dev.aetherfall.lwe.build.Lookout lookout;
    private final dev.aetherfall.lwe.gather.WoodCutter woodCutter;
    private final dev.aetherfall.lwe.gather.Herder herder;
    private long lastTickNanos;
    private long maxTickNanos;
    private long ticks;

    private LweServer(MinecraftServer server, LweSavedData saved, WorldSim sim, BudgetScheduler scheduler) {
        this.server = server;
        this.saved = saved;
        this.sim = sim;
        this.scheduler = scheduler;
        this.embodiment = sim == null ? null : new EmbodimentManager(server, sim, scheduler);
        this.surveyor = sim == null ? null : new RegionSurveyor(server, sim, scheduler);
        this.placer = sim == null ? null : new dev.aetherfall.lwe.build.BuildPlacer(server, sim, scheduler);
        this.roads = sim == null ? null : new dev.aetherfall.lwe.build.RoadBuilder(server, sim, scheduler);
        this.walls = sim == null ? null : new dev.aetherfall.lwe.build.wall.WallBuilder(server, sim, scheduler);
        this.lookout = sim == null ? null : new dev.aetherfall.lwe.build.Lookout(server, sim, scheduler);
        this.woodCutter = sim == null ? null : new dev.aetherfall.lwe.gather.WoodCutter(server, sim, scheduler);
        if (sim != null) new dev.aetherfall.lwe.life.GravePlacer(server, sim, scheduler); // cemitério da vila
        if (sim != null) new dev.aetherfall.lwe.world.VillageAdopter(server, sim, scheduler); // vilas antigas do mundo
        if (sim != null) new dev.aetherfall.lwe.world.LooseVillagers(server, sim, scheduler); // villager do ovo vira aldeão do mod
        if (sim != null) new dev.aetherfall.lwe.economy.Gleaner(server, sim, scheduler); // item largado por jogador na vila: aldeão pega
        this.herder = sim == null ? null : new dev.aetherfall.lwe.gather.Herder(server, sim, scheduler);
        this.founder = sim == null ? null : new dev.aetherfall.lwe.world.Founder(server, sim, scheduler);
        if (sim != null) new dev.aetherfall.lwe.world.CampMover(server, sim, scheduler);
        if (sim != null) {
            sim.setCatalog(ItemCatalogs.fromRegistry());
            sim.setLifeConfig(LweConfig.lifeConfig());
            // As rotinas seguem o relógio do Overworld (dormir pula a noite, /time set muda a hora).
            sim.setDayTime(tick -> server.overworld().getDayTime());
            sim.setEmbodied(id -> embodiment.body(id).isPresent());
            sim.war().setConfig(LweConfig.warConfig());
            sim.mining().setConfig(LweConfig.miningConfig());
            // Magias que existem neste servidor (Iron's Spells e addons), para os magos aprenderem.
            var spells = dev.aetherfall.lwe.magic.Spellcaster.get().catalog();
            sim.magic().setCatalog(spells);
            LivingWorld.LOG.info("Living World: {} magias para os magos aprenderem", spells.size());
            dev.aetherfall.lwe.war.WarLog.attach(server, sim);
            rebuildFoodBook();
        }
    }

    /** Lavouras e animais lidos do datapack. O livro de comida é remontado quando as receitas também estiverem prontas. */
    public static void setBuildingDefinitions(List<BuildingDef> defs) {
        buildingDefs = List.copyOf(defs);
    }

    private static volatile List<dev.aetherfall.lwe.sim.economy.TradeDef> tradeDefs = List.of();

    /** Comerciantes das facções (osso, corantes e outros materiais que a vila não tira da região). */
    public static void setTradeDefinitions(List<dev.aetherfall.lwe.sim.economy.TradeDef> defs) {
        tradeDefs = List.copyOf(defs);
    }

    public static void setFoodDefinitions(List<CropDef> c, List<AnimalDef> a, List<GatherDef> g) {
        crops = List.copyOf(c);
        animals = List.copyOf(a);
        gatherables = List.copyOf(g);
    }

    /**
     * Remonta o livro de comida (lavouras, animais e receitas do jogo). Chamado ao iniciar o servidor
     * e depois de cada {@code /reload}, quando o gerenciador de receitas já tem as receitas novas.
     */
    public void rebuildFoodBook() {
        if (sim == null) return;
        var catalog = ItemCatalogs.fromRegistry();
        sim.setCatalog(catalog);
        FoodBooks.Result r = FoodBooks.build(crops, animals, server.getRecipeManager(), server.registryAccess(), catalog);
        for (String why : r.skipped()) LivingWorld.LOG.info("Living World: ignorado — {}", why);
        sim.setFoodBook(r.book());
        List<GatherDef> okGather = withDynamicTrees(gatherables.stream()
                .filter(g -> net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(ItemCatalogs.id(g.item()))).toList());
        sim.setGatherables(okGather);
        surveyor.setGatherables(okGather);
        dev.aetherfall.lwe.gather.Miner.setGatherables(okGather);
        LivingWorld.LOG.info("Living World: {} lavouras, {} animais de criação, {} receitas de comida, {} recursos coletáveis",
                r.book().crops().size(), r.book().animals().size(), r.book().recipes().size(), okGather.size());
        rebuildBlueprints(r.book(), okGather);
    }

    /**
     * Com o Dynamic Trees, as árvores do mundo são galhos e não troncos comuns. Cada coletável de
     * madeira passa a contar também os galhos que dão aquele tronco; troncos de outros mods
     * (Biomes O' Plenty, Quark...) que não têm coletável ganham um, com a mesma reposição
     * limitada da madeira vanilla.
     */
    private static List<GatherDef> withDynamicTrees(List<GatherDef> base) {
        var byLog = dev.aetherfall.lwe.compat.DynamicTreesCompat.branchesByLog();
        // Madeira (recurso com reposição limitada): alcance e reposição vêm da configuração do servidor.
        int reach = LweConfig.WOOD_REACH.get();
        float regrowth = (byLog.isEmpty() ? LweConfig.WOOD_REGROWTH.get() : LweConfig.WOOD_REGROWTH_DYNAMIC_TREES.get()).floatValue();
        base = base.stream().map(g -> g.regrowthPerDay() > 0 ? g.withRange(reach, regrowth) : g).toList();
        if (byLog.isEmpty()) return base;
        List<GatherDef> out = new java.util.ArrayList<>();
        java.util.Set<Key> covered = new java.util.HashSet<>();
        GatherDef model = null;
        for (GatherDef g : base) {
            var branches = byLog.get(ItemCatalogs.id(g.item()));
            if (branches != null) {
                g = g.withBlocks(branches.stream().map(Object::toString).toList());
                covered.add(g.item());
                if (model == null || g.id().path().equals("oak_wood")) model = g;
            }
            out.add(g);
        }
        for (var e : byLog.entrySet()) {
            Key log = ItemCatalogs.key(e.getKey());
            if (covered.contains(log)) continue;
            java.util.List<String> blocks = new java.util.ArrayList<>();
            e.getValue().forEach(b -> blocks.add(b.toString()));
            if (net.minecraft.core.registries.BuiltInRegistries.BLOCK.containsKey(e.getKey())) blocks.add(e.getKey().toString());
            out.add(new GatherDef(Key.lwe("tree/" + log.namespace() + "/" + log.path()), log,
                    model != null ? model.perWorkerHour() : 6f, model != null ? model.saturation() : 96, false, false,
                    List.copyOf(blocks), 0, regrowth, reach));
        }
        return List.copyOf(out);
    }

    /**
     * Lê as estruturas das construções, calcula os materiais e acha as receitas que levam do que a
     * aldeia coleta até cada material. Construção com material sem caminho fica marcada como não construível.
     */
    /** Enfeite sem custo: no máximo tantos blocos de cada material que a aldeia não faz... */
    static final int DECOR_MAX_EACH = 16;
    /** ...e no total, no máximo esta fração dos blocos da obra. */
    static final double DECOR_MAX_SHARE = 0.08;

    static boolean vegetation(Key k) {
        String path = k.toString();
        if (path.startsWith("block:")) return true; // bloco sem item (fogo, coluna de bolhas, caule preso): enfeite
        for (String w : new String[]{"leaves", "vine", "grass", "fern", "moss_carpet", "coral", "potted", "azalea", "lily_pad", "dead_bush",
                "banner", "candle", "carpet", "cobweb", "skull", "_head", "bell", "flower", "tulip", "lilac", "peony", "rose", "mushroom",
                "lichen", "roots", "sapling", "pile", "cave_painting", "jar", "_plant"})
            if (path.contains(w)) return true;
        return false;
    }

    private void rebuildBlueprints(dev.aetherfall.lwe.sim.economy.FoodBook food, List<GatherDef> okGather) {
        java.util.Set<Key> base = new java.util.HashSet<>();
        okGather.forEach(g -> base.add(g.item()));
        // O que os comerciantes vendem também é material de partida (chega pronto, por comércio).
        java.util.List<dev.aetherfall.lwe.sim.economy.TradeDef> okTrade = new java.util.ArrayList<>();
        for (var d : tradeDefs) {
            var sells = d.sells().stream().filter(o -> ItemCatalogs.exists(o.item())).toList();
            var buys = d.buys().stream().filter(o -> ItemCatalogs.exists(o.item())).toList();
            if (sells.isEmpty() || buys.isEmpty()) { LivingWorld.LOG.info("Living World: comerciante {} ignorado — itens não existem", d.id()); continue; }
            okTrade.add(new dev.aetherfall.lwe.sim.economy.TradeDef(d.id(), d.faction(), sells, buys, d.everyDays(), d.range()));
            sells.forEach(o -> base.add(o.item()));
        }
        sim.setTradeDefinitions(okTrade);
        food.crops().forEach(c -> { base.add(c.seed()); base.add(c.product()); });
        food.animals().forEach(a -> { a.meat().forEach(d -> base.add(d.item())); a.product().ifPresent(d -> base.add(d.item())); });
        blueprintBlocks.clear();
        List<BuildingPlan> raw = new java.util.ArrayList<>();
        java.util.Set<Key> needed = new java.util.HashSet<>();
        for (BuildingDef def : buildingDefs) {
            var bp = BlueprintReader.read(server, ItemCatalogs.id(def.template()));
            if (bp.isEmpty()) {
                LivingWorld.LOG.warn("Living World: construção {} ignorada — estrutura {} não existe", def.id(), def.template());
                continue;
            }
            if (def.asIs() && !def.extraBlocks().isEmpty())
                LivingWorld.LOG.warn("Living World: construção {} é usada como está (as_is); blocos extras ignorados", def.id());
            Blueprint full = def.asIs() ? bp.get() : BlueprintReader.withExtras(bp.get(), def.extraBlocks(),
                    server.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BLOCK));
            blueprintBlocks.put(def.id(), full);
            BuildingPlan plan = BlueprintAnalyzer.analyze(def, full);
            raw.add(plan);
            needed.addAll(plan.materials().keySet());
        }
        // Madeira da região: cada tronco coletável que não é carvalho ganha uma paleta (tábua de carvalho →
        // tábua dessa madeira...). Os materiais novos entram na busca de receitas junto com os da planta.
        java.util.Set<Key> logs = new java.util.LinkedHashSet<>();
        okGather.stream().filter(g -> g.regrowthPerDay() > 0f).forEach(g -> logs.add(g.item()));
        buildingDefs.forEach(d -> d.wood().ifPresent(logs::add)); // madeira fixa de alguma construção
        var woodCandidates = dev.aetherfall.lwe.build.WoodPalettes.itemCandidates(needed, logs);
        java.util.Set<Key> allNeeded = new java.util.HashSet<>(needed);
        woodCandidates.values().forEach(m -> allNeeded.addAll(m.values()));
        // Reserva dos níveis (flechas, ferro...): também precisa de receita para a vila fabricar (item 3.7).
        for (var tier : dev.aetherfall.lwe.sim.settlement.SettlementTier.values()) allNeeded.addAll(tier.supplies().keySet());
        allNeeded.add(dev.aetherfall.lwe.sim.economy.PortReserve.CHARCOAL); // carvão das naves (madeira na fornalha)
        MaterialBooks.Result mats = MaterialBooks.resolve(allNeeded, base, server.getRecipeManager(), server.registryAccess());
        java.util.Map<Key, java.util.Map<Key, Key>> woods = new java.util.LinkedHashMap<>();
        woodCandidates.forEach((log, pal) -> {
            java.util.Map<Key, Key> ok = new java.util.LinkedHashMap<>();
            pal.forEach((from, to) -> { if (!mats.unobtainable().contains(to)) ok.put(from, to); });
            if (!ok.isEmpty()) woods.put(log, ok);
        });
        woodPalettes = new dev.aetherfall.lwe.build.WoodPalettes(woods);
        List<BuildingPlan> plans = new java.util.ArrayList<>();
        for (BuildingPlan p : raw) {
            java.util.Set<Key> missing = new java.util.TreeSet<>(java.util.Comparator.comparing(Key::toString));
            for (Key m : p.materials().keySet()) if (mats.unobtainable().contains(m)) missing.add(m);
            // Enfeite: material que a aldeia não sabe fazer (vaso de flor, vela, concreto colorido, folhas...),
            // em pouca quantidade, é posto sem custo. Se o que falta for parte grande da obra, ela não é construível.
            java.util.Map<Key, Integer> materials = new java.util.LinkedHashMap<>(p.materials());
            java.util.Set<Key> decor = new java.util.TreeSet<>(java.util.Comparator.comparing(Key::toString));
            // Cama não custa material: sem ovelha por perto a aldeia nunca teria lã, nunca terminaria a primeira
            // casa e nunca cresceria. Os moradores improvisam (palha); a cama aparece pronta na obra.
            materials.keySet().removeIf(m -> m.path().endsWith("_bed"));
            // Planta de enfeite (folhas, trepadeira, capim, vaso de flor, musgo, coral) sempre entra sem custo. Cama
            // colorida que a aldeia não sabe fazer (sem tinta) também: a casa não pode ficar sem onde dormir.
            for (java.util.Iterator<Key> it = missing.iterator(); it.hasNext(); ) {
                Key m = it.next();
                if (vegetation(m) || m.path().endsWith("_bed")) { decor.add(m); materials.remove(m); it.remove(); }
            }
            int decorBlocks = 0;
            for (Key m : missing) decorBlocks += p.materials().get(m);
            boolean fewEach = missing.stream().allMatch(m -> p.materials().get(m) <= DECOR_MAX_EACH);
            if (!missing.isEmpty() && fewEach && decorBlocks <= Math.max(4, p.steps() * DECOR_MAX_SHARE)) {
                decor.addAll(missing);
                decor.forEach(materials::remove);
                missing.clear();
            }
            plans.add(new BuildingPlan(p.def(), p.sizeX(), p.sizeY(), p.sizeZ(), p.steps(), materials, p.stations(),
                    p.beds(), p.storage(), missing, p.livable()));
            if (!decor.isEmpty()) LivingWorld.LOG.info("Living World: {} com enfeites sem custo: {}", p.id(), decor);
            if (!missing.isEmpty()) LivingWorld.LOG.info("Living World: {} ainda não construível — faltam {}", p.id(), missing);
        }
        sim.setBlueprints(new Blueprints(plans, List.copyOf(mats.recipes().values()), woods));
        LivingWorld.LOG.info("Living World: {} construções ({} construíveis), {} receitas de material, {} madeiras da região",
                plans.size(), plans.stream().filter(BuildingPlan::buildable).count(), mats.recipes().size(), woods.size());
    }

    /** Troca de carvalho pela madeira da obra (vazio até as plantas serem lidas). */
    public dev.aetherfall.lwe.build.WoodPalettes woodPalettes() { return woodPalettes; }

    public java.util.Optional<Blueprint> blueprintBlocks(Key building) {
        return java.util.Optional.ofNullable(blueprintBlocks.get(building));
    }

    public static void start(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        LweSavedData saved = overworld.getDataStorage().computeIfAbsent(LweSavedData.factory(overworld.getSeed()), LweSavedData.NAME);
        BudgetScheduler scheduler = new BudgetScheduler();
        WorldSim sim = saved.data()
                .map(d -> new WorldSim(definitions, LweConfig.simConfig(), d, scheduler))
                .orElse(null);
        instance = new LweServer(server, saved, sim, scheduler);
        if (sim != null) {
            LivingWorld.LOG.info("Living World ativo: {} Personas, {} assentamentos", sim.personas().size(),
                    sim.communities().settlements().size());
        }
    }

    public static void stop() {
        LweServer s = instance;
        if (s == null) return;
        if (s.embodiment != null) s.embodiment.disembodyAll();
        s.markDirty(); // o salvamento final do servidor vem depois deste evento
        instance = null;
    }

    public static Optional<LweServer> get() {
        return Optional.ofNullable(instance);
    }

    /** Recarga de datapack: novas definições valem imediatamente. */
    public static void setDefinitions(Definitions defs) {
        definitions = defs;
        LweServer s = instance;
        if (s != null && s.sim != null) s.sim.setDefinitions(defs);
    }

    public static Definitions definitions() {
        return definitions;
    }

    public void reloadConfig() {
        if (sim != null) sim.setConfig(LweConfig.simConfig());
    }

    public void tick() {
        if (sim == null || !LweConfig.SIMULATION_ENABLED.get()) return;
        long t0 = System.nanoTime();
        scheduler.tick(server.overworld().getGameTime(), LweConfig.TICK_BUDGET_MICROS.get() * 1000L);
        lastTickNanos = System.nanoTime() - t0;
        if (lastTickNanos > maxTickNanos) maxTickNanos = lastTickNanos;
        ticks++;
    }

    /** Marca para salvar no próximo salvamento automático do mundo. */
    public java.util.Optional<dev.aetherfall.lwe.build.Lookout> lookout() { return java.util.Optional.ofNullable(lookout); }

    public java.util.Optional<dev.aetherfall.lwe.build.RoadBuilder> roads() { return java.util.Optional.ofNullable(roads); }
    public java.util.Optional<dev.aetherfall.lwe.build.wall.WallBuilder> walls() { return java.util.Optional.ofNullable(walls); }

    public void markDirty() {
        if (sim != null) saved.setDirty();
    }

    public MinecraftServer server() { return server; }
    public Optional<WorldSim> sim() { return Optional.ofNullable(sim); }
    public Optional<EmbodimentManager> embodiment() { return Optional.ofNullable(embodiment); }
    public Optional<dev.aetherfall.lwe.gather.WoodCutter> woodCutter() { return Optional.ofNullable(woodCutter); }
    public Optional<dev.aetherfall.lwe.gather.Herder> herder() { return Optional.ofNullable(herder); }
    public Optional<RegionSurveyor> surveyor() { return Optional.ofNullable(surveyor); }
    public Optional<dev.aetherfall.lwe.world.Founder> founder() { return Optional.ofNullable(founder); }
    public LweSavedData saved() { return saved; }
    public BudgetScheduler scheduler() { return scheduler; }
    public long lastTickNanos() { return lastTickNanos; }
    public long maxTickNanos() { return maxTickNanos; }
    public long ticks() { return ticks; }

    public void resetTickStats() {
        maxTickNanos = 0;
        scheduler.resetStats();
    }
}
