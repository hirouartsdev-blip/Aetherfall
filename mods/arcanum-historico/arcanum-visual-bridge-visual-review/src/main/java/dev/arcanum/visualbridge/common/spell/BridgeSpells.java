package dev.arcanum.visualbridge.common.spell;

import com.hollingsworth.arsnouveau.api.registry.GlyphRegistry;

/** Called during mod construction, before Ars' item registry event creates glyph items. */
public final class BridgeSpells {
    private static boolean registered;

    public static synchronized void registerGlyphs() {
        if (registered) return;
        GlyphRegistry.registerSpell(EffectHurricane.INSTANCE);
        GlyphRegistry.registerSpell(EffectWindWard.INSTANCE);
        GlyphRegistry.registerSpell(EffectTemporalStasis.INSTANCE);
        registered = true;
    }

    private BridgeSpells() {}
}
