package dev.arcanum.irons.nativefireball;

import dev.arcanum.irons.tuning.TuningCastSnapshot;
import dev.arcanum.irons.tuning.TuningService;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.config.ServerConfigs;
import net.minecraft.server.level.ServerPlayer;

/** Guards the original Iron payment. Never calls setMana or duplicates the cast body. */
public final class NativeFireballPayment implements AutoCloseable {
    private static final ThreadLocal<NativeFireballPayment> CURRENT = new ThreadLocal<>();
    private final NativeFireballPayment previous;
    private final ServerPlayer player;
    private final TuningCastSnapshot snapshot;
    private final boolean pays;
    private boolean eventApproved, paymentAttempted, paid, effectStarted, effectEntered;
    private float beforeMana, requestedMana;

    private NativeFireballPayment(ServerPlayer player, TuningCastSnapshot snapshot) {
        this.player = player;
        this.snapshot = snapshot;
        this.pays = !(player.isCreative() && !ServerConfigs.CREATIVE_MANA_COST.get());
        this.previous = CURRENT.get();
        CURRENT.set(this);
    }

    public static NativeFireballPayment open(ServerPlayer player, TuningCastSnapshot snapshot) {
        return new NativeFireballPayment(player, snapshot);
    }

    public static NativeFireballPayment current(ServerPlayer player) {
        NativeFireballPayment current = CURRENT.get();
        return current != null && current.player == player ? current : null;
    }

    public void approveEvent(SpellOnCastEvent event) {
        MagicData magic = MagicData.getPlayerMagicData(player);
        if (eventApproved || event.getManaCost() != snapshot.manaCost()
                || event.getSpellLevel() != snapshot.level()
                || !TuningService.validateFinish(player, snapshot)
                || magic.getPlayerRecasts().hasRecastForSpell(snapshot.spellId().toString())) reject();
        beforeMana = magic.getMana();
        requestedMana = beforeMana - snapshot.manaCost();
        if (!Float.isFinite(beforeMana) || (pays && requestedMana < 0)) reject();
        eventApproved = true;
    }

    public void beforePayment(MagicData magic, float requested) {
        if (!eventApproved || !pays || paymentAttempted
                || magic != MagicData.getPlayerMagicData(player)
                || Float.compare(magic.getMana(), beforeMana) != 0
                || Float.compare(requested, requestedMana) != 0
                || !TuningService.validateFinish(player, snapshot)) reject();
        paymentAttempted = true;
    }

    public void afterPayment(MagicData magic) {
        if (!paymentAttempted || !Float.isFinite(magic.getMana())
                || Float.compare(magic.getMana(), requestedMana) != 0
                || !TuningService.validateAfterPayment(player, snapshot)) reject();
        paid = true;
    }

    public void beginEffect(int level, CastSource source) {
        if (!eventApproved || effectStarted || (pays && !paid)
                || source != CastSource.SPELLBOOK || level != snapshot.level()
                || !TuningService.validateAfterPayment(player, snapshot)) reject();
        effectStarted = true;
    }

    public boolean claimEffect(int level, CastSource source) {
        if (!effectStarted || effectEntered || source != CastSource.SPELLBOOK || level != snapshot.level()) return false;
        effectEntered = true;
        return true;
    }

    public static void reject() { throw new Rejected(); }

    @Override public void close() {
        if (CURRENT.get() != this) throw new IllegalStateException("Native payment scopes closed out of order");
        if (previous == null) CURRENT.remove(); else CURRENT.set(previous);
    }

    /** Local control flow: the outer wrapper cancels the remaining original cast on rejection. */
    public static final class Rejected extends RuntimeException {
        private Rejected() { super(null, null, false, false); }
    }
}
