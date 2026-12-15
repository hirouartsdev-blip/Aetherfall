package dev.arcanum.irons.nativefireball;

/** Per-projectile snapshot. Untuned native projectiles retain their original behavior. */
public interface NativeFireballTuningCarrier {
    boolean arcanum$isTunedFireball();
    float arcanum$getSizeMultiplier();
    float arcanum$getSpeedMultiplier();
    float arcanum$getRangeMultiplier();
    void arcanum$configureTuning(float size, float speed, float range);
    double arcanum$getTravelledDistance();
    void arcanum$addTravelledDistance(double distance);
}
