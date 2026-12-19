package dev.aetherfall.lwe.client;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.entity.CivilianBody;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/**
 * NPC conjurando com a cara do jogador conjurando (pedido do dono: "as mesmas animações que os players usam, inclusive as
 * animações que eu criei pro meu mod e os círculos mágicos"):
 * <ul>
 *   <li>a animação de conjurar do Iron's Spells (a mesma do jogador) no corpo de jogador do NPC, pela pilha de animações
 *       do Better Mob Combat ({@link NpcCastAnim});</li>
 *   <li>o círculo mágico do Aether Golems fica aberto enquanto o NPC conjura (o servidor avisa o começo, ver
 *       {@code SpellVisuals}; aqui o cliente mantém aberto nas magias de segurar). Com o círculo aberto, a pose do
 *       cajado do mod do dono ({@code StaffPose}) também liga no NPC.</li>
 * </ul>
 * Cada parte só liga com os mods dela instalados.
 */
@EventBusSubscriber(modid = LivingWorld.MOD_ID, value = Dist.CLIENT)
public final class NpcSpellClient {
    private static final Map<Integer, String> LAST = new HashMap<>();
    private static Boolean anim, circles;
    private static Method active, pendingAdd;
    private static java.util.List<Object> pending;
    private static java.lang.reflect.Constructor<?> flash;

    private NpcSpellClient() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        if (anim == null) {
            anim = ModList.get().isLoaded("irons_spellbooks") && LweClient.COMBAT_ANIM;
            circles = ModList.get().isLoaded("aethergolems") && ModList.get().isLoaded("irons_spellbooks") && initCircles();
        }
        Map<Integer, String> seen = new HashMap<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof CivilianBody b)) continue;
            String spell = b.castingSpell();
            String was = LAST.getOrDefault(b.getId(), "");
            if (!spell.isEmpty()) seen.put(b.getId(), spell);
            if (!spell.equals(was)) {
                try {
                    if (anim) NpcCastAnim.change(b, was, spell);
                } catch (Throwable t) {
                    anim = false;
                    LivingWorld.LOG.warn("Living World: animação de conjurar no NPC desligada ({})", t.toString());
                }
            }
            if (!spell.isEmpty() && circles) keepCircle(b, spell);
        }
        LAST.clear();
        LAST.putAll(seen);
    }

    private static boolean initCircles() {
        try {
            Class<?> client = Class.forName("dev.aetherfall.golems.client.MagicCircleClient");
            Class<?> circles = Class.forName("dev.aetherfall.golems.net.MagicCircles");
            active = client.getMethod("active", int.class);
            @SuppressWarnings("unchecked") java.util.List<Object> p = (java.util.List<Object>) circles.getField("PENDING").get(null);
            pending = p;
            flash = Class.forName("dev.aetherfall.golems.net.MagicCircles$Flash").getConstructor(int.class, String.class, String.class);
            return true;
        } catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
            return false;
        }
    }

    /** Magia de segurar: se o círculo fechou e o NPC ainda conjura, abre de novo. */
    private static void keepCircle(CivilianBody b, String spell) {
        try {
            if ((Boolean) active.invoke(null, b.getId())) return;
            Object f = flash.newInstance(b.getId(), NpcCastAnim.schoolOf(spell), spell);
            synchronized (pending) {
                if (pending.size() < 64) pending.add(f);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            circles = false;
        }
    }
}
