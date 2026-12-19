package dev.aetherfall.lwe.core;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Preferências de cada jogador ({@code config/livingworld-client.toml}). */
public final class LweClientConfig {
    public static final ModConfigSpec SPEC;
    /** A câmera vira suavemente para o NPC quando uma conversa começa (e volta no fim). */
    public static final ModConfigSpec.BooleanValue CONVERSATION_CAMERA;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("conversa");
        CONVERSATION_CAMERA = b.comment("A câmera vira suavemente para o NPC quando ele puxa conversa (false = não mexe na câmera).")
                .define("camera", true);
        b.pop();
        SPEC = b.build();
    }

    private LweClientConfig() {}
}
