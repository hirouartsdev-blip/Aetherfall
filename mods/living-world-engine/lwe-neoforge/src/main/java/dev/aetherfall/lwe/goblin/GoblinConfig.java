package dev.aetherfall.lwe.goblin;

import dev.aetherfall.lwe.sim.goblin.PrankService;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Configuração das travessuras dos Goblins ({@code world/serverconfig/livingworld-goblins-server.toml}). Arquivo
 * separado do principal, como o das feras.
 */
public final class GoblinConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.BooleanValue AUTO_TARGET;
    public static final ModConfigSpec.DoubleValue AUTO_TARGET_CHANCE;
    public static final ModConfigSpec.DoubleValue PARTY_CHANCE;
    public static final ModConfigSpec.IntValue PARTY_COOLDOWN_DAYS;
    public static final ModConfigSpec.IntValue PARTY_MINUTES;
    public static final ModConfigSpec.IntValue MIN_MEMBERS;
    public static final ModConfigSpec.IntValue MAX_MEMBERS;
    public static final ModConfigSpec.IntValue FOOD_PER_GOBLIN;
    public static final ModConfigSpec.IntValue MAX_DISTANCE;
    public static final ModConfigSpec.BooleanValue DESTRUCTIVE;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Travessuras dos Goblins: um jogador-alvo, a casa dele achada por pistas e a festa Goblin.",
                "A festa é travessura, não ataque: nada é quebrado, queimado ou levado da casa.").push("goblins");
        ENABLED = b.comment("Liga as travessuras (pistas da casa, alvo, festa).").define("enabled", true);
        AUTO_TARGET = b.comment("Os Goblins escolhem um alvo sozinhos (raro). Desligado: só por /lwe goblins target.")
                .define("autoTarget", true);
        AUTO_TARGET_CHANCE = b.comment("Chance por dia de jogo de escolherem um alvo quando não há nenhum.")
                .defineInRange("autoTargetChancePerDay", 0.05, 0.0, 1.0);
        PARTY_CHANCE = b.comment("Chance por dia de jogo de uma festa (ou travessura) na casa do alvo, depois da espera.")
                .defineInRange("partyChancePerDay", 0.25, 0.0, 1.0);
        PARTY_COOLDOWN_DAYS = b.comment("Dias de jogo de espera entre duas festas na casa do mesmo jogador.")
                .defineInRange("partyCooldownDays", 3, 0, 365);
        PARTY_MINUTES = b.comment("Quanto dura a festa (minutos reais) antes de irem embora sozinhos.")
                .defineInRange("partyMinutes", 5, 1, 60);
        MIN_MEMBERS = b.comment("Goblins livres que a vila precisa ter para fazer festa.").defineInRange("minMembers", 3, 2, 12);
        MAX_MEMBERS = b.comment("Goblins na festa, no máximo (um deles é o porteiro).").defineInRange("maxMembers", 5, 2, 12);
        FOOD_PER_GOBLIN = b.comment("Comida que cada Goblin leva do estoque da vila para a festa (é tudo o que comem lá).")
                .defineInRange("foodPerGoblin", 1, 0, 4);
        MAX_DISTANCE = b.comment("Distância máxima (blocos) da vila Goblin até a casa do jogador.")
                .defineInRange("maxDistance", 320, 32, 2000);
        DESTRUCTIVE = b.comment("Reservado: travessuras que estragam algo. Desligado por padrão e, por enquanto, nenhuma existe.")
                .define("destructivePranks", false);
        b.pop();
        SPEC = b.build();
    }

    private GoblinConfig() {}

    public static PrankService.Config service() {
        try {
            return new PrankService.Config(ENABLED.get(), AUTO_TARGET.get(), AUTO_TARGET_CHANCE.get(), PARTY_CHANCE.get(),
                    PARTY_COOLDOWN_DAYS.get() * 24000L, PARTY_MINUTES.get() * 1200L, 600L, MIN_MEMBERS.get(),
                    Math.max(MIN_MEMBERS.get(), MAX_MEMBERS.get()), FOOD_PER_GOBLIN.get(), MAX_DISTANCE.get(), 3.5);
        } catch (IllegalStateException notLoaded) {
            return PrankService.Config.DEFAULT;
        }
    }
}
