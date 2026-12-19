package dev.arcanum.irons.manacolor.spell;

import dev.arcanum.irons.manacolor.ManaCastColor;
import java.util.UUID;

/** Framework-free context checks, including nested same-color scopes and cross-thread isolation. */
public final class SpellManaColorContextAcceptance {
    public static void main(String[] args) throws Exception {
        ManaCastColor first = new ManaCastColor(UUID.randomUUID(), 0x75B9FF);
        ManaCastColor second = new ManaCastColor(UUID.randomUUID(), 0x80E8A0);
        try { SpellManaColorContext.push(null); throw new IllegalStateException("null color accepted"); }
        catch (NullPointerException expected) { }
        require(SpellManaColorContext.current().isEmpty(), "no fallback color");
        var outer = SpellManaColorContext.push(first);
        require(SpellManaColorContext.current().orElseThrow().equals(first), "outer caster");
        var nestedSame = SpellManaColorContext.push(first);
        rejectClose(outer);
        nestedSame.close();
        require(SpellManaColorContext.current().orElseThrow().equals(first), "nested identical colors retain stack identity");
        try (var nested = SpellManaColorContext.push(second)) {
            require(SpellManaColorContext.current().orElseThrow().equals(second), "nested different caster");
        }
        require(SpellManaColorContext.current().orElseThrow().equals(first), "outer color restored");
        boolean[] isolated = {false};
        Thread thread = new Thread(() -> {
            isolated[0] = SpellManaColorContext.current().isEmpty();
            rejectClose(outer);
        });
        thread.start(); thread.join();
        require(isolated[0], "contexts are thread isolated");
        outer.close(); outer.close();
        require(SpellManaColorContext.current().isEmpty(), "close is idempotent and clears state");
        try {
            try (var ignored = SpellManaColorContext.push(second)) { throw new IllegalArgumentException("fixture"); }
        } catch (IllegalArgumentException expected) { }
        require(SpellManaColorContext.current().isEmpty(), "exception cannot leak context");
        System.out.println("ARCANUM_SPELL_COLOR_CONTEXT_ACCEPTANCE PASS assertions=11");
    }
    private static void rejectClose(SpellManaColorContext.Scope scope) {
        try { scope.close(); } catch (IllegalStateException expected) { return; }
        throw new IllegalStateException("invalid close order was accepted");
    }
    private static void require(boolean condition, String message) { if (!condition) throw new IllegalStateException(message); }
}
