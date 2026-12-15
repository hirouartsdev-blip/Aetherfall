package dev.aetherfall.lwe.compat;

import dev.aetherfall.lwe.LivingWorld;
import net.minecraft.world.entity.Entity;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * Ice and Fire (Community Edition, LGPL-3.0): só usamos a API pública dele, em tempo de jogo, por reflexão. Nada do
 * mod é copiado nem vai no nosso jar, e sem ele instalado esta classe não faz nada.
 *
 * <p>Conferido com {@code javap} no jar do pack (IceAndFireCE-neoforge-2.0-beta.16-hiro-flight.3) em 2026-12-14:
 * <pre>
 * com.iafenvoy.iceandfire.event.IafEvents
 *   static Event&lt;DragonFireDamageWorld&gt; ON_DRAGON_DAMAGE_BLOCK   boolean onDamageBlock(DragonBaseEntity, double, double, double)
 *   static Event&lt;DragonFire&gt;            ON_DRAGON_FIRE_BLOCK     boolean onFireBlock(DragonBaseEntity, double, double, double)
 *   static Event&lt;GriefBreakBlock&gt;       ON_GRIEF_BREAK_BLOCK     boolean onBreakBlock(LivingEntity, double, double, double)
 * com.iafenvoy.uranus.event.Event: void register(T)
 * </pre>
 * Devolver {@code true} cancela o estrago (IafDragonDestructionManager.destroyAreaBreath sai cedo); nós só
 * anotamos onde foi e devolvemos {@code false}: o dragão queima de verdade, e a vila reconstrói depois.
 */
public final class IceAndFireCompat {
    private IceAndFireCompat() {}

    public static final String MOD_ID = "iceandfire";

    /** Recebe a posição de cada estrago de fera (no servidor). */
    public interface DamageListener {
        void damaged(Entity beast, double x, double y, double z);
    }

    public static boolean loaded() {
        return ModList.get() != null && ModList.get().isLoaded(MOD_ID);
    }

    /** Liga os três eventos de estrago. Devolve quantos foram ligados (0 sem o mod ou se a API mudou). */
    public static int listen(DamageListener listener) {
        if (!loaded()) return 0;
        int n = 0;
        n += hook("ON_DRAGON_DAMAGE_BLOCK", "com.iafenvoy.iceandfire.event.IafEvents$DragonFireDamageWorld", listener);
        n += hook("ON_DRAGON_FIRE_BLOCK", "com.iafenvoy.iceandfire.event.IafEvents$DragonFire", listener);
        n += hook("ON_GRIEF_BREAK_BLOCK", "com.iafenvoy.iceandfire.event.IafEvents$GriefBreakBlock", listener);
        LivingWorld.LOG.info("Living World: Ice and Fire encontrado — {} de 3 eventos de estrago ligados", n);
        return n;
    }

    private static int hook(String field, String iface, DamageListener listener) {
        try {
            Class<?> events = Class.forName("com.iafenvoy.iceandfire.event.IafEvents");
            Object event = events.getField(field).get(null);
            Class<?> type = Class.forName(iface);
            Object proxy = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (self, m, args) -> {
                if (m.getDeclaringClass() == Object.class) {
                    return switch (m.getName()) {
                        case "hashCode" -> System.identityHashCode(self);
                        case "equals" -> self == args[0];
                        default -> "LivingWorld:" + field;
                    };
                }
                if (args != null && args.length == 4 && args[0] instanceof Entity e) {
                    try {
                        listener.damaged(e, (double) args[1], (double) args[2], (double) args[3]);
                    } catch (RuntimeException ex) {
                        LivingWorld.LOG.warn("Living World: erro ao anotar estrago de fera", ex);
                    }
                }
                return Boolean.FALSE; // nunca cancela o estrago
            });
            Method register = event.getClass().getMethod("register", Object.class);
            register.invoke(event, proxy);
            return 1;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
            LivingWorld.LOG.warn("Living World: evento {} do Ice and Fire não encontrado ({}); a vila não verá esse estrago", field, ex.toString());
            return 0;
        }
    }
}
