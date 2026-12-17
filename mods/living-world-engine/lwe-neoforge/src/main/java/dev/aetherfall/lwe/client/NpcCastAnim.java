package dev.aetherfall.lwe.client;

import bmc_re.better_mob_combat.api.MobAnimationAccess;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer;
import dev.kosmx.playerAnim.api.layered.ModifierLayer;
import dev.kosmx.playerAnim.core.data.KeyframeAnimation;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationRegistry;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.util.AnimationHolder;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Animação de conjurar do Iron's Spells (a do jogador) no NPC: a magia diz qual animação de jogador toca no começo e no
 * fim ({@code getCastStartAnimation}/{@code getCastFinishAnimation}); tocamos a mesma numa camada da pilha de
 * animações que o Better Mob Combat dá ao NPC (a mesma pilha dos golpes do Better Combat). Só carregada com Iron's,
 * Better Mob Combat e Player Animator instalados.
 */
final class NpcCastAnim {
    private static final Map<CivilianBody, ModifierLayer<KeyframeAnimationPlayer>> LAYERS = new WeakHashMap<>();

    private NpcCastAnim() {}

    static void change(CivilianBody b, String was, String now) {
        if (!(b instanceof MobAnimationAccess access) || access.bmc$getAnimationStack() == null) return;
        ModifierLayer<KeyframeAnimationPlayer> layer = LAYERS.computeIfAbsent(b, k -> {
            ModifierLayer<KeyframeAnimationPlayer> l = new ModifierLayer<>();
            access.bmc$getAnimationStack().addAnimLayer(1100, l);
            return l;
        });
        if (!now.isEmpty()) {
            play(layer, spell(now), true);
        } else {
            // Terminou: a animação de fim, se a magia tiver uma; senão solta.
            if (!play(layer, spell(was), false)) layer.setAnimation(null);
        }
    }

    private static AbstractSpell spell(String id) {
        if (id == null || id.isEmpty()) return null;
        return SpellRegistry.getSpell(ResourceLocation.parse(id));
    }

    private static boolean play(ModifierLayer<KeyframeAnimationPlayer> layer, AbstractSpell spell, boolean start) {
        if (spell == null) return false;
        AnimationHolder h = start ? spell.getCastStartAnimation() : spell.getCastFinishAnimation();
        if (h == null) return false;
        var rl = h.getForPlayer();
        if (rl.isEmpty()) return false;
        var anim = PlayerAnimationRegistry.getAnimation(rl.get());
        if (!(anim instanceof KeyframeAnimation k)) return false;
        layer.setAnimation(new KeyframeAnimationPlayer(k));
        return true;
    }

    /** Escola da magia ("fire", "ice"...), para a cor e o símbolo do círculo. */
    static String schoolOf(String id) {
        AbstractSpell s = spell(id);
        return s == null || s.getSchoolType() == null ? "" : s.getSchoolType().getId().getPath();
    }
}
