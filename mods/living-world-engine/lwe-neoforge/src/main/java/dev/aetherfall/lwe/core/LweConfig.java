package dev.aetherfall.lwe.core;

import dev.aetherfall.lwe.sim.world.SimConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Configuração do servidor ({@code world/serverconfig/livingworld-server.toml}).
 * Cada mundo tem a sua; o administrador pode desligar módulos e ajustar limites.
 */
public final class LweConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.BooleanValue SIMULATION_ENABLED;
    public static final ModConfigSpec.BooleanValue ADMIN_CHAT;
    public static final ModConfigSpec.IntValue TICK_BUDGET_MICROS;
    public static final ModConfigSpec.IntValue MAX_PERSONAS;
    public static final ModConfigSpec.IntValue MEMORY_CAPACITY;
    public static final ModConfigSpec.IntValue RUMORS_PER_PERSONA;
    public static final ModConfigSpec.DoubleValue RETELL_RETENTION;
    public static final ModConfigSpec.IntValue MAX_TALKS_PER_DAY;

    public static final ModConfigSpec.BooleanValue EMBODIMENT_ENABLED;
    public static final ModConfigSpec.IntValue EMBODIMENT_RADIUS;
    public static final ModConfigSpec.IntValue MAX_BODIES;
    public static final ModConfigSpec.IntValue MAX_BODIES_PER_PLAYER;
    public static final ModConfigSpec.IntValue HOURS_UNTIL_HUNGRY;
    public static final ModConfigSpec.IntValue DAYS_TO_STARVE;
    public static final ModConfigSpec.IntValue WOOD_REACH;
    public static final ModConfigSpec.BooleanValue BUILDING_ENABLED;
    public static final ModConfigSpec.IntValue BLOCKS_PER_SECOND;
    public static final ModConfigSpec.DoubleValue WOOD_REGROWTH;
    public static final ModConfigSpec.DoubleValue WOOD_REGROWTH_DYNAMIC_TREES;
    public static final ModConfigSpec.IntValue CANNON_RELOAD_SECONDS;
    public static final ModConfigSpec.IntValue CANNON_RANGE;
    public static final ModConfigSpec.DoubleValue CANNON_DAMAGE;
    public static final ModConfigSpec.DoubleValue CANNON_EXPLOSION;
    public static final ModConfigSpec.BooleanValue CANNON_BREAKS_BLOCKS;
    public static final ModConfigSpec.BooleanValue CANNON_DAMAGES_SHIPS;
    public static final ModConfigSpec.BooleanValue SHIP_EXPLODES;
    public static final ModConfigSpec.IntValue SHIP_EXPLODE_DELAY;
    public static final ModConfigSpec.IntValue REPAIR_SECONDS;
    public static final ModConfigSpec.BooleanValue WAR_ENABLED;
    public static final ModConfigSpec.IntValue WAR_SCOUT_RANGE;
    public static final ModConfigSpec.IntValue WAR_MIN_FIGHTERS;
    public static final ModConfigSpec.DoubleValue WAR_GARRISON;
    public static final ModConfigSpec.DoubleValue WAR_ATTACK_RATIO;
    public static final ModConfigSpec.DoubleValue WAR_RETREAT_RATIO;
    public static final ModConfigSpec.IntValue WAR_MARCH_PER_HOUR;
    public static final ModConfigSpec.IntValue WAR_COOLDOWN_DAYS;
    public static final ModConfigSpec.IntValue WAR_MAX_BANDS;
    public static final ModConfigSpec.BooleanValue MINING_ENABLED;
    public static final ModConfigSpec.IntValue MINING_WORKERS;
    public static final ModConfigSpec.DoubleValue MINING_HOURS;
    public static final ModConfigSpec.IntValue MINING_DISTANCE;
    public static final ModConfigSpec.DoubleValue MINING_DANGER;
    public static final ModConfigSpec.IntValue MINING_CARRY;
    public static final ModConfigSpec.IntValue LOOKOUT_RANGE;
    public static final ModConfigSpec.BooleanValue ENGAGE;
    public static final ModConfigSpec.BooleanValue FOUNDING_ENABLED;
    public static final ModConfigSpec.IntValue FOUNDING_INTERVAL_MINUTES;
    public static final ModConfigSpec.IntValue FOUNDING_MAX_SETTLEMENTS;
    public static final ModConfigSpec.IntValue FOUNDING_MIN_DISTANCE;
    public static final ModConfigSpec.IntValue FOUNDING_PLAYER_MIN;
    public static final ModConfigSpec.IntValue FOUNDING_PLAYER_MAX;
    /** Teto de povoados por região (item 2.4). */
    public static final ModConfigSpec.IntValue FOUNDING_REGION_SIZE, FOUNDING_MAX_PER_REGION;
    /** Vilas que já existiam no mundo entram no sistema. */
    public static final ModConfigSpec.BooleanValue FOUNDING_ADOPT;
    /** Só para servidor de teste: comando /lwe testplayer. */
    public static final ModConfigSpec.BooleanValue DEBUG_TEST_PLAYERS;
    public static final ModConfigSpec.IntValue ENGAGE_LEASH;
    // Combate tático (formações, escudo, bando Goblin, Ogro, Simply Swords)
    public static final ModConfigSpec.BooleanValue COMBAT_TACTICS;
    public static final ModConfigSpec.BooleanValue GOBLIN_LOOT;
    public static final ModConfigSpec.BooleanValue GATE_BREAKING;
    public static final ModConfigSpec.BooleanValue BACKPACK_THEFT;
    public static final ModConfigSpec.IntValue ADVENTURE_EVERY_DAYS;
    public static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> ADVENTURE_STRUCTURES;
    public static final ModConfigSpec.DoubleValue HIGH_GROUND_BONUS, HIGH_GROUND_MAX_BONUS, HIGH_GROUND_PENALTY, HIGH_GROUND_MAX_PENALTY;
    public static final ModConfigSpec.BooleanValue SIMPLY_SWORDS_ARMS;
    public static final ModConfigSpec.BooleanValue SIMPLY_SWORDS_ABILITIES;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Núcleo da simulação").push("simulation");
        SIMULATION_ENABLED = b.comment("Liga ou desliga toda a simulação. Desligada, os dados continuam salvos e intactos.")
                .define("enabled", true);
        TICK_BUDGET_MICROS = b.comment("Tempo máximo de CPU por tick para a simulação, em microssegundos (2000 = 2 ms).",
                        "O trabalho que não couber continua no tick seguinte.")
                .defineInRange("tickBudgetMicros", 2000, 100, 20000);
        MAX_PERSONAS = b.comment("Limite de NPCs (Personas) vivos no servidor inteiro.")
                .defineInRange("maxPersonas", 2000, 0, 100000);
        ADMIN_CHAT = b.comment("Mostra no chat dos administradores os avisos da simulação (fera avistada, guerra, expedições).",
                        "Desligado: só no log do servidor. Notícias para os jogadores saem pela crônica e pelas conversas.")
                .define("adminChat", false);
        b.pop();

        b.comment("Povoados que surgem sozinhos no mundo (tipos em data/<ns>/livingworld/founding/)").push("founding");
        FOUNDING_ENABLED = b.comment("Liga o surgimento de povoados novos.").define("enabled", true);
        FOUNDING_INTERVAL_MINUTES = b.comment("Minutos reais entre uma tentativa e outra.")
                .defineInRange("intervalMinutes", 15, 1, 1440);
        FOUNDING_MAX_SETTLEMENTS = b.comment("Máximo de assentamentos no servidor inteiro (os criados por comando contam).")
                .defineInRange("maxSettlements", 24, 0, 1000);
        FOUNDING_MIN_DISTANCE = b.comment("Distância mínima, em blocos, entre dois assentamentos.")
                .defineInRange("minDistance", 400, 64, 10000);
        FOUNDING_PLAYER_MIN = b.comment("Um povoado novo surge a pelo menos esta distância de qualquer jogador (ninguém o vê aparecer).")
                .defineInRange("playerMinDistance", 96, 32, 1000);
        FOUNDING_PLAYER_MAX = b.comment("E no máximo a esta distância de algum jogador: só em área já carregada, sem forçar chunks.")
                .defineInRange("playerMaxDistance", 160, 48, 2000);
        FOUNDING_REGION_SIZE = b.comment("Lado (blocos) de uma região para o teto de povoados abaixo.")
                .defineInRange("regionSize", 1024, 256, 16384);
        FOUNDING_MAX_PER_REGION = b.comment("Máximo de povoados (ruínas contam) numa região: o servidor não lota onde os jogadores ficam.",
                "Povoados criados por comando também contam, mas o comando não é barrado.")
                .defineInRange("maxPerRegion", 4, 1, 100);
        FOUNDING_ADOPT = b.comment("Vilas que já existiam no mundo (geradas antes do mod) entram no sistema: viram povoados, os villagers",
                        "ganham memória e profissão e continuam sendo eles mesmos (nada é quebrado nem duplicado).")
                .define("adoptOldVillages", true);
        b.pop();

        b.comment("Guerra em terra entre assentamentos").push("war");
        WAR_ENABLED = b.comment("Assentamentos de civilizações hostis atacam uns aos outros.").define("enabled", true);
        WAR_SCOUT_RANGE = b.comment("Até onde (blocos) um assentamento conhece vizinhos para atacar.")
                .defineInRange("scoutRange", 640, 64, 4096);
        WAR_MIN_FIGHTERS = b.comment("Tropa mínima de um ataque.").defineInRange("minFighters", 3, 1, 64);
        WAR_GARRISON = b.comment("Parte dos lutadores que sempre fica defendendo a casa.").defineInRange("garrisonShare", 0.34, 0.0, 0.9);
        WAR_ATTACK_RATIO = b.comment("Vantagem mínima estimada (força da tropa ÷ defesa) para atacar um vizinho próximo.",
                "Quanto mais longe o alvo, maior a vantagem exigida.").defineInRange("attackRatio", 1.5, 1.0, 10.0);
        WAR_RETREAT_RATIO = b.comment("Um lado foge quando sobra menos que esta parte da força com que começou.")
                .defineInRange("retreatRatio", 0.45, 0.05, 0.95);
        WAR_MARCH_PER_HOUR = b.comment("Blocos que uma tropa anda por hora de jogo quando nenhum jogador está perto.")
                .defineInRange("marchPerHour", 120, 10, 2000);
        WAR_COOLDOWN_DAYS = b.comment("Dias de descanso de um assentamento depois de um ataque.").defineInRange("raidCooldownDays", 3, 0, 100);
        WAR_MAX_BANDS = b.comment("Tropas em marcha ao mesmo tempo no mundo inteiro.").defineInRange("maxBands", 6, 0, 100);
        b.pop();

        b.comment("Mineração em grupo (pedra, carvão, ferro e cobre só vêm daqui)").push("mining");
        MINING_ENABLED = b.comment("As vilas mandam grupos minerar em encostas e entradas de caverna.").define("enabled", true);
        MINING_WORKERS = b.comment("Trabalhadores por grupo (mais 1 guarda de escolta, se a vila tiver 2 ou mais).")
                .defineInRange("workers", 3, 2, 8);
        MINING_HOURS = b.comment("Horas de jogo cavando antes de voltar (de dia ou de noite).").defineInRange("workHours", 6.0, 1.0, 24.0);
        MINING_DISTANCE = b.comment("Até onde (blocos do centro da vila) vão procurar um lugar para minerar.")
                .defineInRange("maxDistance", 160, 16, 512);
        MINING_DANGER = b.comment("Chance por hora de topar com monstros na mina, longe dos jogadores (perto deles, os monstros são os de verdade).")
                .defineInRange("dangerPerHour", 0.05, 0.0, 1.0);
        MINING_CARRY = b.comment("Quanto cada trabalhador carrega de volta.").defineInRange("carryPerWorker", 64, 1, 1024);
        b.pop();

        b.comment("Memória e boatos").push("memory");
        MEMORY_CAPACITY = b.comment("Lembranças guardadas por NPC.").defineInRange("capacity", 32, 4, 256);
        RUMORS_PER_PERSONA = b.comment("Boatos que cada NPC consegue guardar.").defineInRange("rumorsPerPersona", 16, 1, 128);
        RETELL_RETENTION = b.comment("Fração da fidelidade que sobra cada vez que um boato é recontado.")
                .defineInRange("retellRetention", 0.8, 0.1, 1.0);
        MAX_TALKS_PER_DAY = b.comment("Conversas por dia do NPC mais sociável.").defineInRange("maxTalksPerDay", 4, 1, 32);
        b.pop();

        b.comment("Corpos: entidades que representam NPCs perto de jogadores").push("embodiment");
        EMBODIMENT_ENABLED = b.define("enabled", true);
        EMBODIMENT_RADIUS = b.comment("Distância (blocos) de um jogador em que um NPC ganha corpo. Nunca carrega chunks.")
                .defineInRange("radius", 48, 16, 128);
        MAX_BODIES = b.comment("Máximo de corpos ao mesmo tempo no servidor.").defineInRange("maxBodies", 200, 0, 5000);
        MAX_BODIES_PER_PLAYER = b.comment("Máximo de corpos criados em volta de cada jogador. Padrão 20: com 10 jogadores espalhados, 10 × 20 = maxBodies (200).").defineInRange("maxBodiesPerPlayer", 20, 0, 500);
        b.pop();

        b.comment("Necessidades dos NPCs (horas e dias de jogo)").push("life");
        HOURS_UNTIL_HUNGRY = b.comment("Horas depois de comer até o NPC sentir fome. Padrão 108 (4,5 dias): cerca de meio pão por NPC por dia.")
                .defineInRange("hoursUntilHungry", 108, 6, 2400);
        DAYS_TO_STARVE = b.comment("Dias de fome total até o NPC morrer.").defineInRange("daysToStarve", 4, 1, 100);
        b.pop();

        b.comment("Madeira: até onde os NPCs vão buscar e quanto podem tirar por dia sem desmatar").push("wood");
        WOOD_REACH = b.comment("Distância (blocos do centro do assentamento) até onde vão buscar madeira.",
                        "Árvores fora do assentamento rendem metade, por causa da caminhada. Só conta o que está carregado.")
                .defineInRange("reach", 128, 0, 512);
        WOOD_REGROWTH = b.comment("Fração das árvores achadas que a aldeia pode tirar por dia (árvores vanilla).")
                .defineInRange("regrowthPerDay", 0.05, 0.0, 1.0);
        WOOD_REGROWTH_DYNAMIC_TREES = b.comment("O mesmo, com o Dynamic Trees instalado (árvores crescem mais devagar).")
                .defineInRange("regrowthPerDayDynamicTrees", 0.03, 0.0, 1.0);
        b.pop();

        b.comment("Construções: blocos postos no mundo quando os chunks do lote estão carregados").push("building");
        BUILDING_ENABLED = b.comment("Desligado, as obras continuam no papel (a aldeia ganha a função) mas nenhum bloco é posto.")
                .define("enabled", true);
        BLOCKS_PER_SECOND = b.comment("Blocos postos por segundo no servidor inteiro, somando todas as obras.")
                .defineInRange("blocksPerSecond", 48, 1, 2000);
        b.pop();

        b.comment("Naves: canhões operados pela tripulação").push("ships");
        CANNON_RELOAD_SECONDS = b.comment("Segundos para o artilheiro recarregar o canhão.")
                .defineInRange("cannonReloadSeconds", 4, 1, 120);
        CANNON_RANGE = b.comment("Distância máxima em blocos para o artilheiro escolher um alvo.")
                .defineInRange("cannonRange", 110, 8, 160);
        CANNON_DAMAGE = b.comment("Dano do impacto direto da bala (corações x2).")
                .defineInRange("cannonDamage", 10.0, 0.0, 100.0);
        CANNON_EXPLOSION = b.comment("Força da explosão da bala (TNT = 4).")
                .defineInRange("cannonExplosion", 1.5, 0.0, 6.0);
        CANNON_BREAKS_BLOCKS = b.comment("Se a explosão da bala quebra blocos do mundo. Desligado por padrão para não estragar construções de jogadores.")
                .define("cannonBreaksBlocks", false);
        CANNON_DAMAGES_SHIPS = b.comment("Se a bala que acerta uma nave quebra um bloco dela (no máximo um por bala). Só naves; nunca construções.")
                .define("cannonDamagesShips", true);
        SHIP_EXPLODES = b.comment("Se a nave explode quando toda a tripulação morre. A explosão arranca blocos só da nave (sem soltar itens) e não quebra nada do mundo.")
                .define("explodeWhenCrewLost", true);
        SHIP_EXPLODE_DELAY = b.comment("Segundos entre a morte do último tripulante e a explosão (fumaça antes).")
                .defineInRange("explodeDelaySeconds", 5, 0, 120);
        LOOKOUT_RANGE = b.comment("Distância em blocos que o vigia com luneta enxerga inimigos.",
                        "Só existem inimigos onde o mundo está carregado (perto de jogadores); acima da distância de simulação do servidor não adianta.")
                .defineInRange("lookoutRange", 160, 16, 256);
        ENGAGE = b.comment("Se o capitão leva a nave para cima do inimigo que o vigia avistou.")
                .define("engage", true);
        ENGAGE_LEASH = b.comment("Distância máxima (blocos) do ponto onde a nave estava que o capitão aceita perseguir um inimigo.")
                .defineInRange("engageLeash", 192, 16, 1024);
        REPAIR_SECONDS = b.comment("Segundos de trabalho de um tripulante para consertar um bloco da nave.")
                .defineInRange("repairSeconds", 5, 1, 300);
        b.pop();

        b.comment("Ferramentas de teste (deixe desligado no servidor de verdade)").push("debug");
        DEBUG_TEST_PLAYERS = b.comment("Libera /lwe testplayer: jogadores falsos para testar vilas sem ninguém conectado.")
                .define("testPlayers", false);
        b.pop();

        b.comment("Combate tático: formações de Villagers e Pillagers, escudo, bando Goblin e Ogro").push("combat");
        COMBAT_TACTICS = b.comment("Grupos de 3+ Villagers ou Pillagers fazem formação (parede de escudos, roda, cerco, recuo);",
                "besteiros atiram de trás; Goblins atacam em bando e fogem; Ogros fazem investida. Desligado: luta simples",
                "(o escudo continua levantando).").define("tactics", true);
        GOBLIN_LOOT = b.comment("Goblins lutadores catam do chão itens que ninguém jogou (cai de volta se o Goblin morrer).")
                .define("goblinLoot", true);
        GATE_BREAKING = b.comment("Inimigos quebram o portão da vila (só os blocos que a vila registrou como portão; a vila repõe",
                "pela obra). Desligado: batem, mas o portão não quebra.").define("gateBreaking", true);
        ADVENTURE_EVERY_DAYS = b.comment("A cada quantos dias de jogo uma vila (nível Vila ou mais, 3+ lutadores) manda aventureiros à",
                "masmorra mais perto (até 96 blocos): explora e saqueia se tiver força, senão tapa as entradas. 0 desliga.")
                .defineInRange("adventureEveryDays", 3, 0, 365);
        ADVENTURE_STRUCTURES = b.comment("Estruturas que contam como masmorra para os aventureiros (id da estrutura).")
                .defineListAllowEmpty("adventureStructures", java.util.List.of("dungeoncrawl:dungeon"), () -> "dungeoncrawl:dungeon",
                        o -> o instanceof String);
        BACKPACK_THEFT = b.comment("Quem tenta mexer (agachado, por trás) na mochila de um NPC aventureiro tem o item da mão roubado.")
                .define("backpackTheft", true);
        HIGH_GROUND_BONUS = b.comment("Vantagem de altura: arqueiro, besteiro, vigia e mago acima do alvo (muro, torre, morro) alcançam",
                "mais longe. Ganho de alcance por bloco de altura (0.04 = 4% por bloco). 0 desliga.")
                .defineInRange("highGroundBonusPerBlock", 0.04, 0.0, 0.5);
        HIGH_GROUND_MAX_BONUS = b.comment("Ganho máximo de alcance pela altura (0.5 = +50%).")
                .defineInRange("highGroundMaxBonus", 0.5, 0.0, 3.0);
        HIGH_GROUND_PENALTY = b.comment("Quem está embaixo alcança menos para cima: perda por bloco (0.03 = 3% por bloco). 0 desliga.")
                .defineInRange("lowGroundPenaltyPerBlock", 0.03, 0.0, 0.5);
        HIGH_GROUND_MAX_PENALTY = b.comment("Perda máxima de alcance para quem atira para cima (0.3 = -30%).")
                .defineInRange("lowGroundMaxPenalty", 0.3, 0.0, 0.9);
        SIMPLY_SWORDS_ARMS = b.comment("Com o Simply Swords instalado: veteranos e campeões usam armas dele, pela facção e pelo nível.")
                .define("simplySwordsArms", true);
        SIMPLY_SWORDS_ABILITIES = b.comment("Com o Simply Swords instalado: NPCs usam os efeitos e habilidades especiais das armas.")
                .define("simplySwordsAbilities", true);
        b.pop();

        SPEC = b.build();
    }

    private LweConfig() {}

    /** Regra da vantagem de altura, da configuração (a padrão se a configuração ainda não carregou). */
    public static dev.aetherfall.lwe.sim.combat.HighGround.Settings highGround() {
        try {
            return new dev.aetherfall.lwe.sim.combat.HighGround.Settings(HIGH_GROUND_BONUS.get(), HIGH_GROUND_MAX_BONUS.get(),
                    HIGH_GROUND_PENALTY.get(), HIGH_GROUND_MAX_PENALTY.get());
        } catch (IllegalStateException notLoaded) {
            return dev.aetherfall.lwe.sim.combat.HighGround.Settings.DEFAULT;
        }
    }

    public static dev.aetherfall.lwe.sim.life.LifeConfig lifeConfig() {
        return dev.aetherfall.lwe.sim.life.LifeConfig.of(HOURS_UNTIL_HUNGRY.get(), DAYS_TO_STARVE.get());
    }

    public static dev.aetherfall.lwe.sim.war.WarConfig warConfig() {
        var d = dev.aetherfall.lwe.sim.war.WarConfig.DEFAULT;
        return new dev.aetherfall.lwe.sim.war.WarConfig(WAR_ENABLED.get(), WAR_SCOUT_RANGE.get(), WAR_MIN_FIGHTERS.get(),
                WAR_GARRISON.get().floatValue(), WAR_ATTACK_RATIO.get().floatValue(), WAR_RETREAT_RATIO.get().floatValue(),
                d.minReserveDays(), WAR_MARCH_PER_HOUR.get(), WAR_COOLDOWN_DAYS.get(), WAR_MAX_BANDS.get(),
                d.battleTimeoutTicks(), d.carryPerFighter());
    }

    public static dev.aetherfall.lwe.sim.work.MiningConfig miningConfig() {
        var d = dev.aetherfall.lwe.sim.work.MiningConfig.DEFAULT;
        return new dev.aetherfall.lwe.sim.work.MiningConfig(MINING_ENABLED.get(), MINING_WORKERS.get(),
                MINING_HOURS.get().floatValue(), d.walkPerHour(), MINING_DISTANCE.get(), MINING_DANGER.get().floatValue(),
                MINING_CARRY.get());
    }

    public static SimConfig simConfig() {
        SimConfig d = SimConfig.DEFAULT;
        return new SimConfig(MAX_PERSONAS.get(), MEMORY_CAPACITY.get(), RUMORS_PER_PERSONA.get(),
                RETELL_RETENTION.get().floatValue(), d.minRetellFidelity(), MAX_TALKS_PER_DAY.get(),
                d.courierCargo(), d.courierAudience());
    }
}
