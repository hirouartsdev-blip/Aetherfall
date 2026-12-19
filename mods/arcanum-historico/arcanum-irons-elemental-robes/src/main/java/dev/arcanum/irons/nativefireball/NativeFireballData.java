package dev.arcanum.irons.nativefireball;

import dev.arcanum.irons.tuning.FireballTuning;
import io.redspace.ironsspellbooks.entity.spells.fireball.MagicFireball;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;

/** Four native-entity fields; no color data, spell attributes, mana state or custom spawn stream. */
public final class NativeFireballData {
    public static final String NBT_KEY = "arcanum:fireball_tuning";
    public static final int NBT_SCHEMA = 1;
    public static final double BASE_RANGE = 345.0;
    public static final float BASE_SPEED = 1.15F;
    public static final EntityDataAccessor<Boolean> TUNED =
            SynchedEntityData.defineId(MagicFireball.class, EntityDataSerializers.BOOLEAN);
    public static final EntityDataAccessor<Float> SIZE =
            SynchedEntityData.defineId(MagicFireball.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Float> SPEED =
            SynchedEntityData.defineId(MagicFireball.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Float> RANGE =
            SynchedEntityData.defineId(MagicFireball.class, EntityDataSerializers.FLOAT);

    /** Called by the entity class initializer before its first data builder is allocated. */
    public static void bootstrap() { }

    public static void define(SynchedEntityData.Builder builder) {
        builder.define(TUNED, false);
        builder.define(SIZE, 1.0F);
        builder.define(SPEED, 1.0F);
        builder.define(RANGE, 1.0F);
    }

    /** Uses the backend's approved bounds/step, accepting only float representation noise. */
    public static FireballTuning validate(float size, float speed, float range) {
        return new FireballTuning(decimal(size), decimal(speed), decimal(range));
    }

    private static double decimal(float value) {
        if (!Float.isFinite(value)) throw new IllegalArgumentException("Fireball multiplier must be finite");
        double rounded = Math.rint(value / FireballTuning.STEP) * FireballTuning.STEP;
        if (Math.abs(value - rounded) > 2.0 * Math.ulp(value)) {
            throw new IllegalArgumentException("Fireball multiplier does not match the backend step");
        }
        return rounded;
    }

    public static double maximumRange(NativeFireballTuningCarrier carrier) {
        return BASE_RANGE * carrier.arcanum$getRangeMultiplier();
    }

    public static double remainingRange(NativeFireballTuningCarrier carrier) {
        return Math.max(0, maximumRange(carrier) - carrier.arcanum$getTravelledDistance());
    }

    public static int lifetimeTicks(NativeFireballTuningCarrier carrier) {
        // The native speed getter returns a float; use that same product for the watchdog.
        double speed = BASE_SPEED * carrier.arcanum$getSpeedMultiplier();
        return (int) Math.ceil(maximumRange(carrier) / speed) + 2;
    }

    private NativeFireballData() { }
}
