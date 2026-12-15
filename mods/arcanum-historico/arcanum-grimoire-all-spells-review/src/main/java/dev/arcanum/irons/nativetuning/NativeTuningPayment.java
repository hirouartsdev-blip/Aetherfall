package dev.arcanum.irons.nativetuning;

import dev.arcanum.irons.tuning.TuningCastSnapshot;
import dev.arcanum.irons.tuning.TuningService;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.config.ServerConfigs;
import net.minecraft.server.level.ServerPlayer;

/** Verifies the original native payment, including free recasts; never dispatches or debits itself. */
public final class NativeTuningPayment implements AutoCloseable {
    private static final ThreadLocal<NativeTuningPayment> CURRENT = new ThreadLocal<>();
    private final NativeTuningPayment previous;
    private final ServerPlayer player;
    private final TuningCastSnapshot snapshot;
    private final boolean pays;
    private boolean approved, attempted, paid, effect;
    private float before, requested;
    private NativeTuningPayment(ServerPlayer player, TuningCastSnapshot snapshot) {
        this.player = player; this.snapshot = snapshot;
        var magic = MagicData.getPlayerMagicData(player);
        pays = !magic.getPlayerRecasts().hasRecastForSpell(snapshot.spellId().toString())
                && !(player.isCreative() && !ServerConfigs.CREATIVE_MANA_COST.get());
        previous = CURRENT.get(); CURRENT.set(this);
    }
    public static NativeTuningPayment open(ServerPlayer player, TuningCastSnapshot snapshot) { return new NativeTuningPayment(player, snapshot); }
    public static NativeTuningPayment current(ServerPlayer player) {
        var payment = CURRENT.get(); return payment != null && payment.player == player ? payment : null;
    }
    public void approve(SpellOnCastEvent event) {
        if (approved || event.getManaCost() != snapshot.manaCost() || event.getSpellLevel() != snapshot.level()
                || !TuningService.validateNativeRuntime(player, snapshot)) reject();
        before = MagicData.getPlayerMagicData(player).getMana(); requested = before - snapshot.manaCost();
        if (!Float.isFinite(before) || (pays && requested < 0)) reject();
        approved = true;
    }
    public void beforeDebit(MagicData magic, float requestedMana) {
        if (!approved || !pays || attempted || magic != MagicData.getPlayerMagicData(player)
                || Float.compare(magic.getMana(), before) != 0 || Float.compare(requestedMana, requested) != 0
                || !TuningService.validateNativeRuntime(player, snapshot)) reject();
        attempted = true;
    }
    public void afterDebit(MagicData magic) {
        if (!attempted || !Float.isFinite(magic.getMana()) || Float.compare(magic.getMana(), requested) != 0
                || !TuningService.validateNativeRuntime(player, snapshot)) reject();
        paid = true;
    }
    public void beginEffect(int level, CastSource source) {
        if (!approved || effect || (pays && !paid) || level != snapshot.level() || source != CastSource.SPELLBOOK
                || !TuningService.validateNativeRuntime(player, snapshot)) reject();
        effect = true;
    }
    public boolean claimEffect(int level, CastSource source) {
        return effect && source == CastSource.SPELLBOOK && level == snapshot.level()
                && NativeTuningContext.current() == snapshot && NativeTuningContext.claimCallback(NativeTuningContext.Phase.EFFECT);
    }
    public static void reject() { throw new Rejected(); }
    @Override public void close() {
        if (CURRENT.get() != this) throw new IllegalStateException("Native payments closed out of order");
        if (previous == null) CURRENT.remove(); else CURRENT.set(previous);
    }
    public static final class Rejected extends RuntimeException { private Rejected() { super(null, null, false, false); } }
}
