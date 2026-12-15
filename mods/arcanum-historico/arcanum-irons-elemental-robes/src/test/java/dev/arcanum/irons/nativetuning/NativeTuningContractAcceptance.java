package dev.arcanum.irons.nativetuning;

import dev.arcanum.irons.tuning.*;
import net.minecraft.resources.ResourceLocation;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class NativeTuningContractAcceptance {
    private static int assertions;
    public static void main(String[] args) throws Exception {
        require(NativeControlCatalog.ids().size() == 124, "124 new IDs plus existing native Fireball/Portal");
        require(!TuningCatalog.isSupported(TuningCatalog.FIREBALL_ID), "retired fireball is not editable");
        for (String spell : NativeControlCatalog.ids()) {
            var id = ResourceLocation.parse(spell);
            require(TuningCatalog.isSupported(id), spell + " supported");
            var defaults = TuningCatalog.defaults(id);
            require(TuningCatalog.validate(id, defaults).equals(defaults), spell + " exact neutral defaults");
            require(TuningCatalog.quote(id, 43, defaults) == 43, spell + " neutral cost");
            require(TuningCatalog.quote(id, 0, defaults) == 0, spell + " native zero cost");
            for (var control : NativeControlCatalog.controls(spell)) {
                require(!control.label().isBlank() && !control.help().isBlank(), spell + " descriptive UI");
                var changed = new HashMap<>(defaults.values());
                changed.put(control.key(), control.max());
                var parameters = new SpellParameters(changed);
                TuningCatalog.validate(id, parameters);
                require(TuningCatalog.quote(id, 43, parameters) > 0, spell + " finite price");
                changed.put(control.key(), control.max() + control.step());
                reject(() -> TuningCatalog.validate(id, new SpellParameters(changed)));
                changed.put(control.key(), control.min() + control.step() * .5);
                reject(() -> TuningCatalog.validate(id, new SpellParameters(changed)));
            }
            reject(() -> TuningCatalog.validate(id, SpellParameters.EMPTY));
        }
        var spell = ResourceLocation.parse("irons_spellbooks:firebolt");
        var owner = UUID.randomUUID(); var other = UUID.randomUUID();
        var snapshot = new TuningCastSnapshot(UUID.randomUUID(), owner, UUID.randomUUID(), 5, spell, 1,
                new SpellParameters(Map.of("damage", 2.0)), 86);
        require(NativeTuningContext.multiplierFor(spell.toString(), "damage", owner) == 1, "no ambient player lookup");
        try (var outer = NativeTuningContext.open(snapshot)) {
            require(NativeTuningContext.multiplierFor(spell.toString(), "damage", owner) == 2, "owner's frozen damage");
            require(NativeTuningContext.multiplierFor(spell.toString(), "damage", other) == 1, "another caster isolated");
            require(NativeTuningContext.multiplierFor("irons_spellbooks:fireball", "damage", owner) == 1, "another spell isolated");
            Thread worker = new Thread(() -> require(NativeTuningContext.current() == null, "other thread isolated"));
            worker.start(); worker.join();
            var neutral = new TuningCastSnapshot(UUID.randomUUID(), other, UUID.randomUUID(), 0, spell, 1,
                    TuningCatalog.defaults(spell), 43);
            try (var inner = NativeTuningContext.open(neutral)) {
                require(NativeTuningContext.multiplierFor(spell.toString(), "damage", owner) == 1, "nested callback cannot inherit another caster");
            }
            require(NativeTuningContext.current() == snapshot, "outer restored after nested callback");
        }
        require(NativeTuningContext.current() == null, "scope released");
        System.out.println("ARCANUM_NATIVE_TUNING_CONTRACT PASS assertions=" + assertions);
    }
    private static void reject(Runnable action) {
        try { action.run(); } catch (IllegalArgumentException expected) { assertions++; return; }
        throw new IllegalStateException("Expected invalid editor values to be rejected");
    }
    private static void require(boolean value, String message) { assertions++; if (!value) throw new IllegalStateException(message); }
}
