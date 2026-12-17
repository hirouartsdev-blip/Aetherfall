package dev.aetherfall.lwe.combat;

import dev.aetherfall.lwe.entity.CivilianBody;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Estilo da arma como o jogador tem (pedido do dono: "o player tem as adaptações do Better Combat por estilo de arma, e
 * essas mesmas adaptações têm que valer para todas as criaturas"). O Better Combat diz, para cada arma de qualquer mod do
 * pack (Simply Swords, Arsenal, Runic Arsenal, Better Weaponry, Expanded Combat, Knight Quest, Medieval Armory, Ice and
 * Fire, Iron's...), o alcance, se é de duas mãos, a categoria e a pose de segurar. O NPC usa o mesmo:
 * <ul>
 *   <li>alcance do golpe (a lança alcança mais que a adaga);</li>
 *   <li>arma de duas mãos não vai com escudo;</li>
 *   <li>ritmo dos golpes pela velocidade de ataque da arma (como o recarregar do golpe do jogador);</li>
 *   <li>a pose de segurar e as animações de golpe (no cliente: {@code NpcCastAnim} e o Better Mob Combat).</li>
 * </ul>
 * Por reflexão (o Better Combat é "todos os direitos reservados": só lemos o registro em tempo de jogo). Sem ele: o
 * alcance do Minecraft e o tamanho da arma pelo nome.
 */
public final class WeaponStyle {
    /** Atributos da arma no Better Combat: alcance (+ bônus), duas mãos, pose. */
    public record Attrs(double range, boolean twoHanded, String pose, String category) {}

    private static final Attrs NONE = new Attrs(0, false, "", "");
    private static final Map<Item, Attrs> CACHE = new ConcurrentHashMap<>();
    private static Method get;
    private static Boolean ok;

    private WeaponStyle() {}

    static boolean bc() {
        if (ok == null) {
            ok = false;
            if (net.neoforged.fml.ModList.get().isLoaded("bettercombat")) {
                try {
                    get = Class.forName("net.bettercombat.logic.WeaponRegistry").getMethod("getAttributes", ItemStack.class);
                    ok = true;
                } catch (ReflectiveOperationException | LinkageError e) {
                    ok = false;
                }
            }
        }
        return ok;
    }

    /** Atributos do Better Combat para a arma; nulo sem o mod ou se a arma não está no registro dele. */
    @Nullable
    public static Attrs of(ItemStack s) {
        if (s.isEmpty() || !bc()) return null;
        Attrs a = CACHE.computeIfAbsent(s.getItem(), it -> read(s));
        return a == NONE ? null : a;
    }

    private static Attrs read(ItemStack s) {
        try {
            Object w = get.invoke(null, s);
            if (w == null) return NONE;
            Class<?> c = w.getClass();
            double range = ((Number) c.getMethod("attackRange").invoke(w)).doubleValue()
                    + ((Number) c.getMethod("rangeBonus").invoke(w)).doubleValue();
            boolean two = (Boolean) c.getMethod("isTwoHanded").invoke(w);
            Object pose = c.getMethod("pose").invoke(w), cat = c.getMethod("category").invoke(w);
            return new Attrs(range, two, pose == null ? "" : pose.toString(), cat == null ? "" : cat.toString());
        } catch (ReflectiveOperationException | RuntimeException e) {
            return NONE;
        }
    }

    /** Recarregar o registro (o Better Combat recarrega os atributos com o /reload). */
    public static void clear() {
        CACHE.clear();
    }

    /** Arma de duas mãos (sem escudo): pelo Better Combat; sem ele, pelo tamanho que já usávamos. */
    public static boolean twoHanded(@Nullable Item it) {
        if (it == null) return false;
        Attrs a = of(new ItemStack(it));
        if (a != null) return a.twoHanded();
        return dev.aetherfall.lwe.entity.WeaponPool.large(it) || dev.aetherfall.lwe.compat.SimplySwordsCompat.twoHanded(it);
    }

    /** Alcance do golpe (blocos, da borda de um até a borda do outro), como o do jogador com essa arma. */
    public static double reach(LivingEntity e) {
        Attrs a = of(e.getMainHandItem());
        return a != null && a.range() > 0 ? a.range() : 0;
    }

    /** Está ao alcance do golpe da arma (com o Better Combat); nulo: use a regra do Minecraft. */
    @Nullable
    public static Boolean within(CivilianBody b, LivingEntity target) {
        double r = reach(b);
        if (r <= 0) return null;
        // Distância entre as bordas no plano, e altura parecida.
        double dx = Math.max(0, Math.abs(target.getX() - b.getX()) - (b.getBbWidth() + target.getBbWidth()) / 2);
        double dz = Math.max(0, Math.abs(target.getZ() - b.getZ()) - (b.getBbWidth() + target.getBbWidth()) / 2);
        double dy = Math.max(0, Math.max(target.getY() - (b.getY() + b.getBbHeight()), b.getY() - (target.getY() + target.getBbHeight())));
        return Math.sqrt(dx * dx + dz * dz) <= r * 0.8 && dy <= 1.5;
    }

    /** Ticks entre golpes pela velocidade de ataque da arma (o jogador espera a mesma barra encher). */
    public static int interval(LivingEntity e) {
        ItemStack s = e.getMainHandItem();
        double speed = 4.0;
        ItemAttributeModifiers mods = s.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        for (var m : mods.modifiers())
            if (m.attribute().is(Attributes.ATTACK_SPEED) && (m.slot() == EquipmentSlotGroup.MAINHAND || m.slot() == EquipmentSlotGroup.HAND)
                    && m.modifier().operation() == AttributeModifier.Operation.ADD_VALUE) speed += m.modifier().amount();
        if (s.isEmpty()) return 20;
        return (int) Math.max(8, Math.min(40, Math.round(20 / Math.max(0.5, speed))));
    }
}
