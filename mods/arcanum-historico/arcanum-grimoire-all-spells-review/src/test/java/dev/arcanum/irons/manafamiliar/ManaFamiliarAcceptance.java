package dev.arcanum.irons.manafamiliar;

import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.ManaColorProfileStore;
import dev.arcanum.irons.manacolor.ManaFireballTrailColorContext;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.UUID;

/** Focused executable checks for legacy visibility, stable RGB ownership, and scoped trail tint. */
public final class ManaFamiliarAcceptance {
    public static void main(String[] args) {
        legacyVisibilityAndPreferencePersistence();
        colorRemainsBoundToItsOwner();
        trailTintScopeIsIsolatedAndRestored();
        System.out.println("Mana familiar focused acceptance passed");
    }

    private static void legacyVisibilityAndPreferencePersistence() {
        UUID visiblePlayer = UUID.fromString("a1f01975-01c1-4ae8-9ded-a75985279ac5");
        UUID noManaPlayer = UUID.fromString("e9e8f2fb-20ae-4d42-9db3-88cae3e838fa");
        UUID newPlayer = UUID.fromString("16a4ed2a-79d7-44c1-b2c3-a5525ca689fd");

        CompoundTag legacyEntry = new CompoundTag();
        legacyEntry.putUUID("player", visiblePlayer);
        legacyEntry.putInt("birthMana", 180);
        legacyEntry.putBoolean("visible", false);
        legacyEntry.putString("tier", "NORMAL");
        CompoundTag noManaEntry = new CompoundTag();
        noManaEntry.putUUID("player", noManaPlayer);
        noManaEntry.putInt("birthMana", 0);
        noManaEntry.putBoolean("visible", false);
        noManaEntry.putString("tier", "NO_MANA");
        ListTag oldPlayers = new ListTag();
        oldPlayers.add(legacyEntry);
        oldPlayers.add(noManaEntry);
        CompoundTag legacyPayload = new CompoundTag();
        legacyPayload.put("players", oldPlayers);
        CompoundTag legacyEnvelope = new CompoundTag();
        legacyEnvelope.put("data", legacyPayload);

        ManaFamiliarPreferenceStore store = ManaFamiliarPreferenceStore.load(new CompoundTag(), null);
        require(store.preferenceFor(visiblePlayer).isEmpty(), "must wait for legacy visibility recovery");
        store.recoverLegacyVisibility(legacyEnvelope);
        require(store.preferenceFor(visiblePlayer).orElseThrow().eligible(), "legacy eligible player stays eligible");
        require(!store.preferenceFor(visiblePlayer).orElseThrow().visible(), "legacy spiritVisible=false is preserved");
        require(!store.preferenceFor(noManaPlayer).orElseThrow().eligible(), "legacy NO_MANA remains ineligible");
        require(store.preferenceFor(newPlayer).orElseThrow().visible(), "new player receives the default familiar");
        require(store.setVisible(visiblePlayer, true), "eligible player can toggle visibility");

        ManaFamiliarPreferenceStore reloaded = ManaFamiliarPreferenceStore.load(store.save(new CompoundTag(), null), null);
        require(reloaded.preferenceFor(visiblePlayer).orElseThrow().visible(), "visibility toggle survives save/load");
    }

    private static void colorRemainsBoundToItsOwner() {
        UUID first = UUID.fromString("a1f01975-01c1-4ae8-9ded-a75985279ac5");
        UUID second = UUID.fromString("e9e8f2fb-20ae-4d42-9db3-88cae3e838fa");
        CompoundTag firstEntry = new CompoundTag();
        firstEntry.putUUID("player", first);
        firstEntry.putInt("color", 0x1592E7);
        CompoundTag secondEntry = new CompoundTag();
        secondEntry.putUUID("player", second);
        secondEntry.putInt("color", 0xD246A0);
        ListTag players = new ListTag();
        players.add(firstEntry);
        players.add(secondEntry);
        CompoundTag saved = new CompoundTag();
        saved.put("players", players);
        saved.putBoolean("legacyColorRecoveryDone", true);

        ManaColorProfileStore colors = ManaColorProfileStore.load(saved, null);
        ManaCastColor firstSnapshot = ManaCastColor.capture(first, colors).orElseThrow();
        ManaCastColor secondSnapshot = ManaCastColor.capture(second, colors).orElseThrow();
        require(firstSnapshot.casterId().equals(first) && firstSnapshot.rgb() == 0x1592E7,
                "first familiar uses the first owner's saved color");
        require(secondSnapshot.casterId().equals(second) && secondSnapshot.rgb() == 0xD246A0,
                "second familiar uses the second owner's saved color");
        require(colors.ensureColor(first).orElseThrow() == 0x1592E7, "ensure preserves the saved RGB");
    }

    private static void trailTintScopeIsIsolatedAndRestored() {
        require(ManaFireballTrailColorContext.currentRgbOrAbsent() == -1, "trail scope starts empty");
        try (var first = ManaFireballTrailColorContext.push(0x1592E7)) {
            require(ManaFireballTrailColorContext.currentRgbOrAbsent() == 0x1592E7, "outer caster RGB is active");
            try (var second = ManaFireballTrailColorContext.push(0xD246A0)) {
                require(ManaFireballTrailColorContext.currentRgbOrAbsent() == 0xD246A0, "nested cast is isolated");
            }
            require(ManaFireballTrailColorContext.currentRgbOrAbsent() == 0x1592E7, "outer RGB is restored");
        }
        require(ManaFireballTrailColorContext.currentRgbOrAbsent() == -1, "trail scope leaves no global tint behind");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private ManaFamiliarAcceptance() {}
}
