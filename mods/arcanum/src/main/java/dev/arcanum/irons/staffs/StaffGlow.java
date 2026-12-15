package dev.arcanum.irons.staffs;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Casting window of a staff, in server game ticks. Synced with the stack so every player who sees the staff
 * renders the same glow and spin. {@code phase} keeps the crystal angle continuous between windows.
 */
public record StaffGlow(long start, long until, float phase) {
    /** Idle spin: one turn every 8 seconds. */
    public static final float IDLE_DEG_PER_TICK = 360f / 160f;
    /** Casting spin: one turn per second. */
    public static final float CAST_DEG_PER_TICK = 360f / 20f;
    static final float EXTRA_DEG_PER_TICK = CAST_DEG_PER_TICK - IDLE_DEG_PER_TICK;

    public static final StreamCodec<ByteBuf, StaffGlow> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, StaffGlow::start,
            ByteBufCodecs.VAR_LONG, StaffGlow::until,
            ByteBufCodecs.FLOAT, StaffGlow::phase,
            StaffGlow::new);

    public boolean activeAt(double time) {
        return time >= start && time <= until;
    }

    /** Crystal Y angle in degrees at {@code time} (ticks, may be fractional). */
    public static float crystalAngle(StaffGlow glow, double time) {
        double angle = time * IDLE_DEG_PER_TICK;
        if (glow != null) {
            double fast = Math.max(0, Math.min(time, glow.until) - glow.start);
            angle += glow.phase + fast * EXTRA_DEG_PER_TICK;
        }
        return (float) (angle % 360.0);
    }

    /** Glow strength 0..1: quick fade in, short fade out, gentle pulse while casting. */
    public static float glowStrength(StaffGlow glow, double time) {
        if (glow == null || time < glow.start || time > glow.until + 6) return 0f;
        float in = (float) Math.min(1.0, (time - glow.start) / 3.0);
        float out = time <= glow.until ? 1f : (float) (1.0 - (time - glow.until) / 6.0);
        float pulse = 0.8f + 0.2f * (float) Math.sin(time * 0.55);
        return Math.max(0f, in * out * pulse);
    }
}
