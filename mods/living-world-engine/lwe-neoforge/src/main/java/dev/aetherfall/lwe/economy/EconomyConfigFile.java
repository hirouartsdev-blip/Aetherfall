package dev.aetherfall.lwe.economy;

import dev.aetherfall.lwe.sim.caravan.CaravanConfig;
import dev.aetherfall.lwe.sim.diplomacy.DiplomacyConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Configuração da economia, das caravanas e da diplomacia, num arquivo próprio
 * ({@code world/serverconfig/livingworld-economy-server.toml}), separado do principal para não misturar com o
 * trabalho das outras partes do mod.
 */
public final class EconomyConfigFile {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.IntValue WAR_INTENSITY;
    public static final ModConfigSpec.IntValue WAR_MIN_PEACE_DAYS;
    public static final ModConfigSpec.IntValue WAR_MAX_DAYS;
    public static final ModConfigSpec.IntValue TRUCE_DAYS;
    public static final ModConfigSpec.IntValue TALK_DAYS;
    public static final ModConfigSpec.BooleanValue CONQUEST;
    public static final ModConfigSpec.BooleanValue CARAVANS_ENABLED;
    public static final ModConfigSpec.IntValue CARAVAN_RANGE;
    public static final ModConfigSpec.IntValue CARAVAN_EVERY_DAYS;
    public static final ModConfigSpec.IntValue CARAVAN_ESCORTS;
    public static final ModConfigSpec.DoubleValue CARAVAN_RISK;
    public static final ModConfigSpec.IntValue CARAVAN_MAX;
    public static final ModConfigSpec.BooleanValue CARAVAN_PACK_ANIMAL;
    public static final ModConfigSpec.BooleanValue DEPOT_ENABLED;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Guerra e diplomacia entre povos. Guerra só acontece com motivo (caravana atacada, vila atacada,",
                "terra disputada, aliança com o inimigo) e acaba em trégua, negociação e paz.").push("war");
        WAR_INTENSITY = b.comment("0 = nunca há guerra sozinha (só por comando), 1 = rara (padrão), 2 = normal, 3 = frequente.")
                .defineInRange("intensity", 1, 0, 3);
        WAR_MIN_PEACE_DAYS = b.comment("Dias mínimos de paz entre duas guerras dos mesmos povos (com intensidade 1;",
                        "intensidade maior divide este número).")
                .defineInRange("minPeaceDays", 10, 0, 365);
        WAR_MAX_DAYS = b.comment("Uma guerra não passa disto sem trégua (dias de jogo).").defineInRange("maxWarDays", 12, 1, 365);
        TRUCE_DAYS = b.comment("Dias de trégua antes dos emissários negociarem.").defineInRange("truceDays", 3, 0, 60);
        TALK_DAYS = b.comment("Dias de negociação até a paz.").defineInRange("talkDays", 2, 0, 60);
        CONQUEST = b.comment("Vila vencida na guerra, sem defensores armados, muda de dono (quem não pode ficar vai embora a pé).",
                "Desligado: só é saqueada.").define("conquest", true);
        b.pop();

        b.comment("Caravanas terrestres entre vilas amigas (sobra de uma, falta da outra)").push("caravans");
        CARAVANS_ENABLED = b.comment("Liga as caravanas.").define("enabled", true);
        CARAVAN_RANGE = b.comment("Distância máxima (blocos) entre as duas vilas.").defineInRange("range", 900, 64, 10000);
        CARAVAN_EVERY_DAYS = b.comment("Dias entre duas caravanas da mesma vila.").defineInRange("everyDays", 2, 1, 60);
        CARAVAN_ESCORTS = b.comment("Guardas de escolta, no máximo (a vila nunca tira a guarnição toda).")
                .defineInRange("escorts", 2, 0, 8);
        CARAVAN_RISK = b.comment("Chance de emboscada por hora de estrada, de dia, longe de inimigos (de noite é 3×).")
                .defineInRange("riskPerHour", 0.006, 0.0, 0.5);
        CARAVAN_MAX = b.comment("Caravanas e patrulhas na estrada ao mesmo tempo no mundo inteiro.").defineInRange("maxCaravans", 8, 0, 100);
        CARAVAN_PACK_ANIMAL = b.comment("Perto de um jogador, a caravana leva um burro de carga (animal comum do jogo) com a carga.")
                .define("packAnimal", true);
        b.pop();

        b.comment("Depósito da vila: os baús vazios das construções da vila mostram o estoque dela").push("depot");
        DEPOT_ENABLED = b.comment("Abrir o baú do depósito mostra o estoque da vila; deixar é doação, levar é roubo.")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private EconomyConfigFile() {}

    public static DiplomacyConfig diplomacy() {
        var d = DiplomacyConfig.DEFAULT;
        return new DiplomacyConfig(WAR_INTENSITY.get(), WAR_MIN_PEACE_DAYS.get(), d.warTension(), d.truceWeariness(),
                WAR_MAX_DAYS.get(), TRUCE_DAYS.get(), TALK_DAYS.get(), d.allianceScore(), CONQUEST.get());
    }

    public static CaravanConfig caravans() {
        var d = CaravanConfig.DEFAULT;
        return new CaravanConfig(CARAVANS_ENABLED.get(), CARAVAN_RANGE.get(), CARAVAN_EVERY_DAYS.get(), d.minValue(), d.maxItems(),
                d.speedPerHour(), CARAVAN_ESCORTS.get(), CARAVAN_RISK.get().floatValue(), d.nightRisk(), d.hostileRisk(),
                d.hostileReach(), CARAVAN_MAX.get(), d.patrolReach());
    }
}
