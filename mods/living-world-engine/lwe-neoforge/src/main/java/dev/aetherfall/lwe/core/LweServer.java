package dev.aetherfall.lwe.core;

import dev.aetherfall.lwe.life.FoodBooks;
import dev.aetherfall.lwe.life.ItemCatalogs;
import dev.aetherfall.lwe.sim.economy.AnimalDef;
import dev.aetherfall.lwe.sim.economy.CropDef;
import dev.aetherfall.lwe.sim.economy.GatherDef;
import dev.aetherfall.lwe.world.RegionSurveyor;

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

    private final MinecraftServer server;
    private final LweSavedData saved;
    private final WorldSim sim;
    private final EmbodimentManager embodiment;
    private final BudgetScheduler scheduler;
    private final RegionSurveyor surveyor;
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
        if (sim != null) {
            sim.setCatalog(ItemCatalogs.fromRegistry());
            sim.setLifeConfig(LweConfig.lifeConfig());
            // As rotinas seguem o relógio do Overworld (dormir pula a noite, /time set muda a hora).
            sim.setDayTime(tick -> server.overworld().getDayTime());
            sim.setEmbodied(id -> embodiment.body(id).isPresent());
            rebuildFoodBook();
        }
    }

    /** Lavouras e animais lidos do datapack. O livro de comida é remontado quando as receitas também estiverem prontas. */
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
        List<GatherDef> okGather = gatherables.stream()
                .filter(g -> net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(ItemCatalogs.id(g.item()))).toList();
        sim.setGatherables(okGather);
        surveyor.setGatherables(okGather);
        LivingWorld.LOG.info("Living World: {} lavouras, {} animais de criação, {} receitas de comida, {} recursos coletáveis",
                r.book().crops().size(), r.book().animals().size(), r.book().recipes().size(), okGather.size());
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
    public void markDirty() {
        if (sim != null) saved.setDirty();
    }

    public MinecraftServer server() { return server; }
    public Optional<WorldSim> sim() { return Optional.ofNullable(sim); }
    public Optional<EmbodimentManager> embodiment() { return Optional.ofNullable(embodiment); }
    public Optional<RegionSurveyor> surveyor() { return Optional.ofNullable(surveyor); }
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
