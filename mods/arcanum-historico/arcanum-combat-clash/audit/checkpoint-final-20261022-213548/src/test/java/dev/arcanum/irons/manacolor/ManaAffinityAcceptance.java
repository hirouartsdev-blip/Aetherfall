package dev.arcanum.irons.manacolor;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import java.util.HashSet;
import java.util.UUID;

/** Persistence, migration and owner isolation of the robe-derived mana identities. */
public final class ManaAffinityAcceptance {
    private static int checks;
    public static void main(String[] args) {
        require(ManaAffinity.ALL.size() == 14, "fourteen elemental identities");
        var unique = new HashSet<Integer>();
        for (var a : ManaAffinity.ALL) {
            require(unique.add(a.rgb()), "distinct RGB for " + a.id());
            require(ManaAffinity.named(a.id()).orElseThrow() == a, "English alias for " + a.id());
        }
        require(ManaAffinity.FIRE.rgb() == 0x81384B, "fire takes the old necromancy crimson");
        require(ManaAffinity.NECROMANCY.rgb() == 0x141416, "necromancy is black charcoal");
        require(ManaAffinity.named("necromancia").orElseThrow() == ManaAffinity.NECROMANCY, "Portuguese necromancy");
        require(ManaAffinity.named("água").orElseThrow() == ManaAffinity.WATER, "accented water");
        require(ManaAffinity.named("invalida").isEmpty(), "unknown names rejected");

        var pending = ManaColorProfileStore.load(new CompoundTag(), null);
        require(pending.ensureColor(UUID.randomUUID()).isEmpty(), "unfinished recovery never assigns a new color");
        CompoundTag empty = new CompoundTag();
        empty.putBoolean("legacyColorImported", true);
        empty.putBoolean("legacyColorRecoveryDone", true);
        var profiles = ManaColorProfileStore.load(empty, null);
        var observed = new HashSet<ManaAffinity>();
        for (int i = 0; i < 2048; i++) {
            UUID id = UUID.randomUUID();
            int rgb = profiles.ensureColor(id).orElseThrow();
            var affinity = profiles.affinityFor(id).orElseThrow();
            observed.add(affinity);
            require(rgb == affinity.rgb(), "new RGB matches affinity");
            require(profiles.ensureColor(id).orElseThrow() == rgb, "a player never rerolls on lookup");
        }
        require(observed.size() == 14, "all fourteen affinities can be assigned");

        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        for (var a : ManaAffinity.ALL) {
            profiles.setAffinity(first, a);
            var frozen = ManaCastColor.capture(first, profiles).orElseThrow();
            profiles.setAffinity(second, ManaAffinity.NATURE);
            require(frozen.rgb() == a.rgb() && frozen.casterId().equals(first), "snapshot belongs to its caster");
            profiles.setAffinity(first, ManaAffinity.WATER);
            require(frozen.rgb() == a.rgb(), "changing identity does not recolor an old spell");
            require(profiles.affinityFor(second).orElseThrow() == ManaAffinity.NATURE, "another player is isolated");
        }
        profiles.setColor(first, 0x1592E7);
        var reloaded = ManaColorProfileStore.load(profiles.save(new CompoundTag(), null), null);
        require(reloaded.colorFor(first).orElseThrow() == 0x1592E7, "deliberate custom HEX survives persistence");
        require(reloaded.affinityFor(first).orElseThrow() == profiles.affinityFor(first).orElseThrow(), "custom affinity label persists");
        profiles.setAffinity(first, ManaAffinity.NECROMANCY);
        reloaded = ManaColorProfileStore.load(profiles.save(new CompoundTag(), null), null);
        require(reloaded.colorFor(first).orElseThrow() == ManaAffinity.NECROMANCY.rgb(), "black survives persistence");
        require(reloaded.affinityFor(first).orElseThrow() == ManaAffinity.NECROMANCY, "necromancy survives persistence");
        reloaded.clearColor(first);
        require(reloaded.colorFor(first).isEmpty() && reloaded.affinityFor(first).isEmpty(), "clear removes both parts of the identity");

        int[] legacy = {0xFF85CC, 0x75B9FF, 0xB48AFF, 0x80E8A0, 0xFFD77B, 0xFF7777,
                0x79E8EF, 0xF1F3FF, 0x69DBC7, 0xFFB174, 0xE785FF, 0x2288FF, 0x20D070,
                0xFF3030, 0xA848EF, 0xFFD04A, 0xEAEAFF, 0xD246A0, 0};
        ListTag players = new ListTag();
        for (int i = 0; i < legacy.length; i++) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("player", new UUID(1, i));
            entry.putInt("color", legacy[i]);
            players.add(entry);
        }
        CompoundTag old = empty.copy();
        old.put("players", players);
        var migrated = ManaColorProfileStore.load(old, null);
        CompoundTag saved = migrated.save(new CompoundTag(), null);
        var twice = ManaColorProfileStore.load(saved, null);
        for (int i = 0; i < legacy.length; i++) {
            UUID id = new UUID(1, i);
            int expected = ManaAffinity.legacy(legacy[i]).map(ManaAffinity::rgb).orElse(legacy[i]);
            require(migrated.colorFor(id).orElseThrow() == expected, "migration keeps the old color family");
            require(twice.colorFor(id).orElseThrow() == expected, "migration is idempotent");
            require(twice.affinityFor(id).equals(migrated.affinityFor(id)), "no second affinity inference");
        }
        require(saved.getInt("paletteVersion") == ManaAffinity.PALETTE_VERSION, "palette version is recorded");
        for (Tag entry : saved.getList("players", Tag.TAG_COMPOUND))
            require(((CompoundTag) entry).contains("originalColor", Tag.TAG_INT), "pre-migration color is kept for recovery");
        System.out.println("Mana affinity acceptance passed: " + checks + " checks; affinities=14 migration=true frozenCasts=true");
    }
    private static void require(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }
    private ManaAffinityAcceptance() { }
}
