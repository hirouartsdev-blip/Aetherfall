package dev.aetherfall.mana;
import net.neoforged.neoforge.common.ModConfigSpec;
public final class ManaConfig {
    private static final ModConfigSpec.Builder B=new ModConfigSpec.Builder();
    public static final ModConfigSpec.DoubleValue FULL_SECONDS=B.comment("Real seconds to recover a complete reserve at normal rate; offline always uses this rate.").defineInRange("fullRecoverySeconds",28800d,1d,31536000d);
    public static final ModConfigSpec.DoubleValue HUNGER=B.comment("Online only, when food level is exactly 20. No mana is granted by eating.").defineInRange("fullHungerMultiplier",1.5d,1d,10d);
    public static final ModConfigSpec.DoubleValue DAY_REST_BONUS=B.comment("Additional normal-rate recovery while lying in a bed. Additive with full hunger: 1 + 0.5 + 0.5 = 2, not 3. Offline gets neither bonus.").defineInRange("bedRestAdditionalMultiplier",0.5d,0d,10d);
    public static final ModConfigSpec.DoubleValue SLEEP_SECONDS_PER_TICK=B.comment("Recovery seconds per game-time tick actually skipped by valid nighttime sleep. Vanilla nominal time is 1/20 second per tick. Uses the sleeper's hunger plus bed-rest rate; no fixed three-minute bonus. Once per increasing wake-up day.").defineInRange("sleepSkipSecondsPerGameTick",0.05d,0d,60d);
    public static final ModConfigSpec.IntValue CHECKPOINT_SECONDS=B.defineInRange("onlineCheckpointSeconds",30,1,300);
    public static final ModConfigSpec.IntValue POTION_I=B.defineInRange("potionManaI",2,0,1000);
    public static final ModConfigSpec.IntValue POTION_II=B.defineInRange("potionManaII",4,0,1000);
    public static final ModConfigSpec.IntValue POTION_III=B.defineInRange("potionManaIII",6,0,1000);
    public static final ModConfigSpec.IntValue POTION_IV=B.defineInRange("potionManaIV",8,0,1000);
    public static final ModConfigSpec SPEC=B.build();
    private ManaConfig(){}
}
