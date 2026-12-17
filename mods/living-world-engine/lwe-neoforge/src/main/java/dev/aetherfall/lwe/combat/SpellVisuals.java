package dev.aetherfall.lwe.combat;

import dev.aetherfall.lwe.entity.CivilianBody;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.PacketDistributor;

import java.lang.reflect.Constructor;

/**
 * Círculo mágico do Aether Golems (mod do dono) também no NPC (pedido do dono: "os círculos mágicos que tem também").
 * O mod do dono desenha o círculo na ponta do cajado quando recebe o aviso {@code MagicCircles.Flash(entidade, escola,
 * magia)}, que ele próprio só manda quando quem lança é jogador. Aqui o servidor manda o mesmo aviso quando o NPC lança.
 * Por reflexão: o jar do dono não está em repositório nenhum; sem o mod, não faz nada.
 */
public final class SpellVisuals {
    private static Constructor<?> flash;
    private static boolean tried;

    private SpellVisuals() {}

    static Constructor<?> flash() {
        if (tried) return flash;
        tried = true;
        if (!net.neoforged.fml.ModList.get().isLoaded("aethergolems")) return null;
        try {
            Class<?> c = Class.forName("dev.aetherfall.golems.net.MagicCircles$Flash");
            flash = c.getConstructor(int.class, String.class, String.class);
        } catch (ReflectiveOperationException | LinkageError e) {
            flash = null;
        }
        return flash;
    }

    /** O NPC começou a lançar {@code spell} (escola {@code school}, ex.: "fire"): quem está vendo desenha o círculo. */
    public static void cast(CivilianBody b, String spell, String school) {
        Constructor<?> c = flash();
        if (c == null) return;
        try {
            String s = school.contains(":") ? school.substring(school.indexOf(':') + 1) : school;
            PacketDistributor.sendToPlayersTrackingEntity(b, (CustomPacketPayload) c.newInstance(b.getId(), s, spell));
        } catch (ReflectiveOperationException | RuntimeException e) {
            flash = null;
        }
    }
}
