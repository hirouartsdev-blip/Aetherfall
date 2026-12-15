package dev.aetherfall.lwe.beast;

import dev.aetherfall.lwe.sim.threat.ThreatConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Configuração das feras ({@code world/serverconfig/livingworld-beasts-server.toml}). Arquivo separado do principal
 * para não misturar com os ajustes das outras partes do mod.
 */
public final class BeastConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.DoubleValue FREQUENCY;
    public static final ModConfigSpec.IntValue VILLAGE_REST_DAYS;
    public static final ModConfigSpec.IntValue LAIR_REST_DAYS;
    public static final ModConfigSpec.DoubleValue MAX_DEAD_SHARE;
    public static final ModConfigSpec.BooleanValue REBUILD;
    public static final ModConfigSpec.IntValue ALARM_RANGE;
    public static final ModConfigSpec.DoubleValue SHIP_HUNT;
    public static final ModConfigSpec.IntValue SHIP_REST_MINUTES;
    public static final ModConfigSpec.EnumValue<ManaRule> MAGE_MANA;

    /** Como a mana dos magos NPC volta. Padrão FAST (o dono não quer NPC levando 8 horas para recarregar). */
    public enum ManaRule { AUTO, FAST, SCARCE }

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Feras grandes (Ice and Fire): dragões, trolls, ciclopes, hidras, górgonas, Dread, serpentes e sereias.",
                "Sem o Ice and Fire instalado nada disto tem efeito.").push("beasts");
        ENABLED = b.comment("Liga o módulo das feras (alarme, registro de covis, ataques em números, reconstrução).")
                .define("enabled", true);
        FREQUENCY = b.comment("Frequência dos ataques em números, longe dos jogadores. 0 = nunca; 1 = padrão (raro); 2 = o dobro.")
                .defineInRange("raidFrequency", 1.0, 0.0, 10.0);
        VILLAGE_REST_DAYS = b.comment("Dias mínimos entre dois ataques de fera à mesma vila.")
                .defineInRange("villageRestDays", 6, 0, 365);
        LAIR_REST_DAYS = b.comment("Dias mínimos entre dois ataques saídos do mesmo covil.")
                .defineInRange("lairRestDays", 4, 0, 365);
        MAX_DEAD_SHARE = b.comment("No máximo esta fração dos moradores morre num ataque em números.")
                .defineInRange("maxDeadShare", 0.34, 0.0, 1.0);
        REBUILD = b.comment("A vila repõe os blocos que a fera queimou ou quebrou nas construções dela (só as da vila, nunca as do jogador).")
                .define("rebuild", true);
        ALARM_RANGE = b.comment("A quantos blocos além do raio da vila uma fera acordada faz tocar o sino.")
                .defineInRange("alarmRange", 64, 8, 256);
        SHIP_HUNT = b.comment("Chance, a cada 10 segundos, de um dragão selvagem crescido perto de uma nave tripulada mergulhar contra ela.",
                        "0 = dragões nunca atacam naves sozinhos.")
                .defineInRange("dragonsHuntShips", 0.2, 0.0, 1.0);
        SHIP_REST_MINUTES = b.comment("Minutos de sossego de uma nave depois de um dragão atacá-la.")
                .defineInRange("shipRestMinutes", 8, 0, 1440);
        b.pop();
        b.comment("Magos NPC (Iron's Spells).").push("mages");
        MAGE_MANA = b.comment("Como a mana dos magos volta. FAST (padrão, pedido do dono) = rápida, alguns pontos por segundo:",
                        "o mago cansa numa luta longa e volta logo. SCARCE = igual à do jogador com o Aetherfall Mana Economy",
                        "(8 horas para encher). AUTO = SCARCE só se o Aetherfall Mana Economy estiver instalado.")
                .defineEnum("manaRegen", ManaRule.FAST);
        b.pop();
        SPEC = b.build();
    }

    private BeastConfig() {}

    public static ThreatConfig threatConfig() {
        if (!SPEC.isLoaded()) return ThreatConfig.DEFAULT;
        return new ThreatConfig(ENABLED.get() ? FREQUENCY.get() : 0, VILLAGE_REST_DAYS.get(), LAIR_REST_DAYS.get(), MAX_DEAD_SHARE.get());
    }

    /** Aplica a regra de mana dos magos (no início do servidor e ao recarregar a configuração). */
    public static void applyManaRule() {
        ManaRule r = SPEC.isLoaded() ? MAGE_MANA.get() : ManaRule.FAST;
        boolean economy = net.neoforged.fml.ModList.get() != null && net.neoforged.fml.ModList.get().isLoaded("aetherfall_mana");
        var rule = r == ManaRule.SCARCE || (r == ManaRule.AUTO && economy)
                ? dev.aetherfall.lwe.sim.magic.ManaPool.Rule.SCARCE : dev.aetherfall.lwe.sim.magic.ManaPool.Rule.FAST;
        dev.aetherfall.lwe.sim.magic.ManaPool.setRule(rule);
        dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: mana dos magos {}", rule == dev.aetherfall.lwe.sim.magic.ManaPool.Rule.SCARCE
                ? "na regra do jogador (8 horas para encher)" : "rápida");
    }

    static double shipHuntChance() { return !SPEC.isLoaded() ? 0.2 : ENABLED.get() ? SHIP_HUNT.get() : 0; }
    static long shipRestTicks() { return 20L * 60 * (SPEC.isLoaded() ? SHIP_REST_MINUTES.get() : 8); }

    static boolean enabled() { return !SPEC.isLoaded() || ENABLED.get(); }
    static boolean rebuild() { return !SPEC.isLoaded() || REBUILD.get(); }
    static int alarmRange() { return SPEC.isLoaded() ? ALARM_RANGE.get() : 64; }
}
