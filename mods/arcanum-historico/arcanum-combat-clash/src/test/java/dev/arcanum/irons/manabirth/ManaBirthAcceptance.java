package dev.arcanum.irons.manabirth;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import java.util.EnumMap;
import java.util.Random;
import java.util.UUID;
import java.util.random.RandomGenerator;

/** Distribution boundaries, migration and save stability, independent of a running world. */
public final class ManaBirthAcceptance {
    public static void main(String[] args) {
        exactBirthBoundaries();
        defaultDistributionAndContinuousReserves();
        existingPlayersNeverReroll();
        legacyEnvelopeAndPersistence();
        relativeWeightsAndDisabledBands();
        System.out.println("Mana birth acceptance passed: boundaries, 200000 rolls, migration, persistence and normalized weights");
    }

    private static void exactBirthBoundaries() {
        var defaults = ManaBirthDistribution.DEFAULT;
        checkRoll(defaults, 0, ManaBirthTier.NO_MANA, 0);
        checkRoll(defaults, 0.004999999, ManaBirthTier.NO_MANA, 0);
        checkRoll(defaults, 0.005, ManaBirthTier.WEAK, 20);
        checkRoll(defaults, 0.154999999, ManaBirthTier.WEAK, 20);
        checkRoll(defaults, 0.155, ManaBirthTier.COMMON, 80);
        checkRoll(defaults, 0.934999999, ManaBirthTier.COMMON, 80);
        checkRoll(defaults, 0.935, ManaBirthTier.HIGH, 201);
        checkRoll(defaults, 0.984999999, ManaBirthTier.HIGH, 201);
        checkRoll(defaults, 0.985, ManaBirthTier.EXCEPTIONAL, 501);
        checkRoll(defaults, Math.nextDown(1.0), ManaBirthTier.EXCEPTIONAL, 501);
    }

    private static void checkRoll(ManaBirthDistribution distribution, double percentile, ManaBirthTier tier, int mana) {
        RandomGenerator scripted = new RandomGenerator() {
            @Override public long nextLong() { return 0; }
            @Override public double nextDouble() { return percentile; }
            @Override public int nextInt(int origin, int bound) { return origin; }
        };
        var profile = distribution.roll(scripted);
        require(profile.tier() == tier && profile.birthMana() == mana, "distribution boundary " + percentile);
    }

    private static void defaultDistributionAndContinuousReserves() {
        var random = new Random(0xA11A7);
        var counts = new EnumMap<ManaBirthTier, Integer>(ManaBirthTier.class);
        int weakMinimum = Integer.MAX_VALUE, weakMaximum = 0, commonMinimum = Integer.MAX_VALUE, commonMaximum = 0;
        int highMinimum = Integer.MAX_VALUE, highMaximum = 0, exceptionalMinimum = Integer.MAX_VALUE, exceptionalMaximum = 0;
        for (int i = 0; i < 200000; i++) {
            var profile = ManaBirthDistribution.DEFAULT.roll(random);
            counts.merge(profile.tier(), 1, Integer::sum);
            int mana = profile.birthMana();
            require(profile.hasMana() == (mana > 0), "birth eligibility agrees with reserve");
            switch (profile.tier()) {
                case NO_MANA -> require(mana == 0, "no mana stays zero");
                case WEAK -> { require(mana >= 20 && mana <= 79, "weak range"); weakMinimum = Math.min(weakMinimum, mana); weakMaximum = Math.max(weakMaximum, mana); }
                case COMMON -> { require(mana >= 80 && mana <= 200, "common range"); commonMinimum = Math.min(commonMinimum, mana); commonMaximum = Math.max(commonMaximum, mana); }
                case HIGH -> { require(mana >= 201 && mana <= 500, "high range"); highMinimum = Math.min(highMinimum, mana); highMaximum = Math.max(highMaximum, mana); }
                case EXCEPTIONAL -> { require(mana >= 501 && mana <= 1000, "exceptional range"); exceptionalMinimum = Math.min(exceptionalMinimum, mana); exceptionalMaximum = Math.max(exceptionalMaximum, mana); }
                default -> throw new AssertionError("new rolls cannot be legacy");
            }
        }
        require(Math.abs(counts.get(ManaBirthTier.NO_MANA) - 1000) < 150, "no mana is about one in 200");
        require(Math.abs(counts.get(ManaBirthTier.WEAK) - 30000) < 800, "weak is about 15 percent");
        require(Math.abs(counts.get(ManaBirthTier.COMMON) - 156000) < 800, "common is the large majority");
        require(Math.abs(counts.get(ManaBirthTier.HIGH) - 10000) < 450, "high is about 5 percent");
        require(Math.abs(counts.get(ManaBirthTier.EXCEPTIONAL) - 3000) < 300, "exceptional is about 1.5 percent");
        require(weakMinimum == 20 && weakMaximum == 79 && commonMinimum == 80 && commonMaximum == 200
                && highMinimum == 201 && highMaximum == 500 && exceptionalMinimum == 501 && exceptionalMaximum == 1000,
                "every inclusive range can reach both endpoints");
    }

    private static void existingPlayersNeverReroll() {
        var store = ManaBirthProfiles.load(new CompoundTag(), null);
        UUID existing = UUID.randomUUID(), newcomer = UUID.randomUUID();
        require(store.ensure(existing, true, 163.5, ManaBirthDistribution.DEFAULT, new Random(1)).isEmpty(),
                "birth assignment waits for legacy recovery");
        store.recoverLegacy(new CompoundTag());
        var oldProfile = store.ensure(existing, true, 163.5, ManaBirthDistribution.DEFAULT, new Random(1)).orElseThrow();
        require(oldProfile.legacy() && oldProfile.baseMana() == 163.5 && oldProfile.birthMana() == 164,
                "old native base remains exact rather than receiving a random reserve");
        var first = store.ensure(newcomer, false, 100, ManaBirthDistribution.DEFAULT, new Random(2)).orElseThrow();
        var afterConfigChanged = store.ensure(newcomer, false, 100, onlyNoMana(), new Random(3)).orElseThrow();
        require(first.equals(afterConfigChanged), "reconnecting or changing config never rerolls a player");
    }

    private static void legacyEnvelopeAndPersistence() {
        UUID manaOwner = UUID.randomUUID(), noManaOwner = UUID.randomUUID(), highOwner = UUID.randomUUID();
        ListTag oldEntries = new ListTag();
        oldEntries.add(legacyEntry(manaOwner, 184, "NORMAL"));
        oldEntries.add(legacyEntry(noManaOwner, 100, "NO_MANA"));
        oldEntries.add(legacyEntry(highOwner, 250000, "GOD"));
        CompoundTag legacyData = new CompoundTag(); legacyData.put("players", oldEntries);
        CompoundTag legacyEnvelope = new CompoundTag(); legacyEnvelope.put("data", legacyData);
        var store = ManaBirthProfiles.load(new CompoundTag(), null);
        store.recoverLegacy(legacyEnvelope);
        require(store.profileFor(manaOwner).orElseThrow().birthMana() == 184, "legacy birth reserve survives");
        require(!store.profileFor(noManaOwner).orElseThrow().hasMana(), "legacy NO_MANA overrides a stale nonzero field");
        require(store.profileFor(highOwner).orElseThrow().birthMana() == 250000, "large old reserves are not capped to the new generation bands");
        var loaded = ManaBirthProfiles.load(store.save(new CompoundTag(), null), null);
        for (UUID id : new UUID[]{manaOwner, noManaOwner, highOwner})
            require(loaded.profileFor(id).equals(store.profileFor(id)), "birth profile survives save/load");
        loaded.recoverLegacy(new CompoundTag());
        require(loaded.ensure(manaOwner, false, 100, onlyNoMana(), new Random(4)).orElseThrow().birthMana() == 184,
                "new configuration cannot overwrite imported identities");
    }

    private static CompoundTag legacyEntry(UUID id, int mana, String tier) {
        var entry = new CompoundTag(); entry.putUUID("player", id); entry.putInt("birthMana", mana); entry.putString("tier", tier); return entry;
    }

    private static void relativeWeightsAndDisabledBands() {
        checkRoll(onlyNoMana(), 0.5, ManaBirthTier.NO_MANA, 0);
        var defaults = ManaBirthDistribution.DEFAULT;
        var doubleWeights = new ManaBirthDistribution(1, 30, 156, 10, 3, defaults.weak(), defaults.common(), defaults.high(), defaults.exceptional());
        checkRoll(doubleWeights, 0.155, ManaBirthTier.COMMON, 80);
        try {
            new ManaBirthDistribution(0, 0, 0, 0, 0, defaults.weak(), defaults.common(), defaults.high(), defaults.exceptional());
            throw new AssertionError("all-zero pure distribution must be rejected");
        } catch (IllegalArgumentException expected) { }
    }

    private static ManaBirthDistribution onlyNoMana() {
        var d = ManaBirthDistribution.DEFAULT;
        return new ManaBirthDistribution(1, 0, 0, 0, 0, d.weak(), d.common(), d.high(), d.exceptional());
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private ManaBirthAcceptance() {}
}
