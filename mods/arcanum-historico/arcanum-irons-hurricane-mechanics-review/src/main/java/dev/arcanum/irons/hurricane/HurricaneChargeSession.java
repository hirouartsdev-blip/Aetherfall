package dev.arcanum.irons.hurricane;

/** Pure server-clock state machine. No callback or timer can manufacture a release. */
public final class HurricaneChargeSession {
    public enum Phase { CHARGING, COMMITTING, FINISHED, CANCELLED }
    private final long started;
    private final int required, timeout, keepalive;
    private long lastHeld;
    private Phase phase = Phase.CHARGING;

    public HurricaneChargeSession(long started, int required, int timeout, int keepalive) {
        if (required < 1 || timeout < 1 || keepalive < 1) throw new IllegalArgumentException("Invalid charge timing");
        this.started = this.lastHeld = started;
        this.required = required;
        this.timeout = timeout;
        this.keepalive = keepalive;
    }
    public boolean validAt(long now) {
        return now >= started && now - started < timeout && now >= lastHeld && now - lastHeld < keepalive;
    }
    public boolean isCharging(long now) { return phase == Phase.CHARGING && validAt(now); }
    public boolean hold(long now) {
        if (!isCharging(now)) return false;
        lastHeld = now;
        return true;
    }
    public boolean ready(long now) { return isCharging(now) && now - started >= required; }
    public int elapsed(long now) { return (int) Math.clamp(now - started, 0, required); }
    public int required() { return required; }
    public Phase phase() { return phase; }
    public boolean release(long now) {
        if (!ready(now)) return false;
        phase = Phase.COMMITTING;
        return true;
    }
    public boolean committing(long now) { return phase == Phase.COMMITTING && validAt(now); }
    public void finish() { if (phase == Phase.COMMITTING) phase = Phase.FINISHED; }
    public void cancel() { if (phase != Phase.FINISHED) phase = Phase.CANCELLED; }
}
