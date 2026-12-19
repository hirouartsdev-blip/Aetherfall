package dev.aetherfall.lwe.talk;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Fala de NPC como balão sobre a cabeça, não no chat (alinhamento A11): um texto flutuante que segue o NPC por alguns
 * segundos e some. Balão que sobrar de um desligamento no meio é apagado quando o chunk carrega de novo.
 */
public final class Bubble {
    static final String TAG = "lwe_bubble";
    private static final Map<Display.TextDisplay, Long> LIVE = new HashMap<>();
    private static final Map<UUID, Display.TextDisplay> BY_SPEAKER = new HashMap<>();

    private Bubble() {}

    /** Mostra {@code text} sobre {@code speaker} por {@code seconds} (troca o balão anterior dele). */
    public static void say(Entity speaker, String text, int seconds) {
        if (!(speaker.level() instanceof ServerLevel level) || !speaker.isAlive()) return;
        Display.TextDisplay old = BY_SPEAKER.remove(speaker.getUUID());
        if (old != null) { LIVE.remove(old); old.discard(); }
        Display.TextDisplay d = EntityType.TEXT_DISPLAY.create(level);
        if (d == null) return;
        CompoundTag tag = new CompoundTag();
        tag.putString("text", Component.Serializer.toJson(Component.literal(text), level.registryAccess()));
        tag.putString("billboard", "center");
        tag.putString("alignment", "center"); // sem ele o jogo reclama ("Not a string")
        tag.putInt("line_width", 160);
        tag.putInt("background", 0x60000000);
        d.load(tag);
        d.addTag(TAG);
        d.setPos(speaker.getX(), speaker.getY() + speaker.getBbHeight() + 0.4, speaker.getZ());
        if (!level.addFreshEntity(d)) return;
        d.startRiding(speaker, true);
        LIVE.put(d, level.getGameTime() + 20L * seconds);
        BY_SPEAKER.put(speaker.getUUID(), d);
    }

    private record Later(Entity speaker, String text, int seconds, long at) {}
    private static final java.util.List<Later> PENDING = new java.util.ArrayList<>();

    /** Fala daqui a {@code delayTicks} (a resposta numa conversa). */
    public static void later(Entity speaker, String text, int seconds, int delayTicks) {
        if (speaker.level() instanceof ServerLevel level) PENDING.add(new Later(speaker, text, seconds, level.getGameTime() + delayTicks));
    }

    public static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (!PENDING.isEmpty()) {
            for (Later l : new java.util.ArrayList<>(PENDING)) {
                if (now < l.at()) continue;
                PENDING.remove(l);
                if (l.speaker().isAlive()) say(l.speaker(), l.text(), l.seconds());
            }
        }
        for (Iterator<Map.Entry<Display.TextDisplay, Long>> it = LIVE.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Display.TextDisplay d = e.getKey();
            if (now >= e.getValue() || d.isRemoved() || d.getVehicle() == null || !d.getVehicle().isAlive()) {
                d.discard();
                it.remove();
            }
        }
        BY_SPEAKER.values().removeIf(Entity::isRemoved);
    }

    /** Balão salvo sem querer (servidor desligou com ele no ar): some ao carregar. */
    public static boolean stale(Entity e) {
        return e instanceof Display.TextDisplay d && d.getTags().contains(TAG) && !LIVE.containsKey(d);
    }

    public static void clear() {
        PENDING.clear();
        LIVE.keySet().forEach(Entity::discard);
        LIVE.clear();
        BY_SPEAKER.clear();
    }
}
