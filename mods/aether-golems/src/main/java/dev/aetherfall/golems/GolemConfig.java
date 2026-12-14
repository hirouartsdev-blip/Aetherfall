package dev.aetherfall.golems;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class GolemConfig {
    private GolemConfig() {}

    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();

    public static final ModConfigSpec.IntValue MAX_FLYING_BLOCKS = B
            .comment("Quantos blocos podem estar voando até o golem ao mesmo tempo (cada um é um corpo físico)")
            .defineInRange("maxFlyingBlocks", 64, 1, 128);
    public static final ModConfigSpec.IntValue PULL_RADIUS = B
            .comment("Raio, em blocos, de onde o golem arranca blocos do terreno")
            .defineInRange("pullRadius", 14, 4, 32);
    public static final ModConfigSpec.IntValue FOOT_PROTECTION = B
            .comment("Margem em volta dos pés que nunca é arrancada (para ele não afundar)")
            .defineInRange("footProtection", 2, 0, 6);
    public static final ModConfigSpec.DoubleValue BLOCK_MAX_HARDNESS = B
            .comment("Blocos mais duros que isto não são puxados (obsidiana = 50)")
            .defineInRange("blockMaxHardness", 50.0, 0.0, 1000.0);

    public static final ModConfigSpec.DoubleValue BASE_MANA = B
            .comment("Mana inicial do núcleo no nível 1 da magia")
            .defineInRange("baseMana", 3000.0, 1.0, 1e6);
    public static final ModConfigSpec.DoubleValue MANA_PER_LEVEL = B
            .defineInRange("manaPerSpellLevel", 750.0, 0.0, 1e6);
    public static final ModConfigSpec.DoubleValue MANA_DRAIN_BASE = B
            .comment("Mana gasta por segundo só para o núcleo existir")
            .defineInRange("manaDrainBase", 1.0, 0.0, 1e4);
    public static final ModConfigSpec.DoubleValue MANA_DRAIN_PER_BLOCK = B
            .comment("Mana gasta por segundo para cada bloco do corpo")
            .defineInRange("manaDrainPerBlock", 0.01, 0.0, 100.0);

    public static final ModConfigSpec.DoubleValue FLY_SPEED = B
            .comment("Velocidade máxima (blocos/s) dos blocos voando até o corpo")
            .defineInRange("flySpeed", 30.0, 1.0, 100.0);
    public static final ModConfigSpec.DoubleValue PART_SPEED = B
            .comment("Velocidade máxima (blocos/s) com que uma parte do corpo corrige a posição")
            .defineInRange("partSpeed", 8.0, 0.5, 100.0);
    public static final ModConfigSpec.DoubleValue PART_ACCEL = B
            .comment("Variação máxima de velocidade por tick (blocos/s) das partes: a 'força' dos músculos")
            .defineInRange("partAccel", 2.5, 0.05, 50.0);
    public static final ModConfigSpec.DoubleValue PART_TURN = B
            .comment("Rotação máxima (rad/s) com que uma parte se endireita")
            .defineInRange("partTurn", 3.0, 0.1, 50.0);

    public static final ModConfigSpec.BooleanValue REFINE_SOIL = B
            .comment("A magia transforma terra e grama em bloco de musgo quando encaixam no corpo")
            .define("refineSoil", true);
    public static final ModConfigSpec.BooleanValue BEVEL_EDGES = B
            .comment("Quinas de cima viram escada/laje do mesmo material, para arredondar a silhueta")
            .define("bevelEdges", true);

    public static final ModConfigSpec.IntValue COLLAPSE_TICKS = B
            .comment("Ticks entre o golem desmoronar e os blocos voltarem a ser blocos do mundo")
            .defineInRange("collapseTicks", 200, 20, 20 * 60 * 10);

    public static final ModConfigSpec.DoubleValue WALK_SPEED = B
            .comment("Velocidade de caminhada do golem (blocos/s)")
            .defineInRange("walkSpeed", 1.6, 0.1, 10.0);
    public static final ModConfigSpec.DoubleValue TURN_SPEED = B
            .comment("Velocidade com que o golem vira (graus/s)")
            .defineInRange("turnSpeed", 40.0, 1.0, 360.0);
    public static final ModConfigSpec.DoubleValue PUNCH_DAMAGE = B
            .defineInRange("punchDamage", 14.0, 0.0, 1000.0);
    public static final ModConfigSpec.DoubleValue SLAM_DAMAGE = B
            .comment("Dano da onda de choque do golpe no chão")
            .defineInRange("slamDamage", 18.0, 0.0, 1000.0);
    public static final ModConfigSpec.BooleanValue BREAK_BLOCKS = B
            .comment("Socos e a clava trincam e quebram blocos (paredes, árvores) conforme a resistência; o chão onde ele pisa nunca quebra")
            .define("breakBlocks", true);
    public static final ModConfigSpec.DoubleValue BLOCK_TOUGHNESS = B
            .comment("Quanto mais alto, mais golpes cada bloco aguenta (pedra = 2 golpes no padrão)")
            .defineInRange("blockToughness", 1.0, 0.1, 20.0);
    public static final ModConfigSpec.BooleanValue GROUND_SHATTER = B
            .comment("Efeito de blocos do chão saltando desalinhados nos impactos (só visual)")
            .define("groundShatter", true);
    public static final ModConfigSpec.DoubleValue COMMAND_RANGE = B
            .comment("Distância máxima para comandar um golem")
            .defineInRange("commandRange", 64.0, 4.0, 256.0);

    public static final ModConfigSpec.DoubleValue REGEN_PER_SECOND = B
            .comment("Depois de montado, quantos blocos por segundo o golem repõe quando perde partes (montando a primeira vez é sem limite)")
            .defineInRange("regenPerSecond", 4.0, 0.0, 200.0);
    public static final ModConfigSpec.DoubleValue REGEN_SUPPRESSED_FACTOR = B
            .comment("Multiplica a regeneração enquanto o golem está marcado pelo Zoltraak (0 = não regenera nada)")
            .defineInRange("regenSuppressedFactor", 0.1, 0.0, 1.0);
    public static final ModConfigSpec.DoubleValue GOLEM_VS_GOLEM_BLOCKS = B
            .comment("Quantos blocos um soco arranca do corpo de outro golem")
            .defineInRange("golemPunchBlocks", 10.0, 0.0, 64.0);
    public static final ModConfigSpec.BooleanValue SHAKE_OFF_RIDERS = B
            .comment("O golem tenta tirar de cima (ou de dentro) dele quem não é o dono nem aliado do dono")
            .define("shakeOffRiders", true);

    public static final ModConfigSpec.DoubleValue NATURE_LIFETIME = B
            .comment("Quantos segundos dura o Golem da Natureza no nível 1 da magia")
            .defineInRange("natureLifetime", 90.0, 5.0, 3600.0);
    public static final ModConfigSpec.DoubleValue NATURE_LIFETIME_PER_LEVEL = B
            .defineInRange("natureLifetimePerLevel", 30.0, 0.0, 3600.0);

    public static final ModConfigSpec SPEC = B.build();
}
