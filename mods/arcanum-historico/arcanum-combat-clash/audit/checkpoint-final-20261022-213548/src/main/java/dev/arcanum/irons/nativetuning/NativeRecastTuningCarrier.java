package dev.arcanum.irons.nativetuning;

import dev.arcanum.irons.tuning.TuningCastSnapshot;

/** The native recast owns one immutable first-cast snapshot, independent of book edits/login. */
public interface NativeRecastTuningCarrier {
    TuningCastSnapshot arcanum$getRecastTuningSnapshot();

    /** Capture once. Existing or future saved data are never overwritten by a later placement. */
    boolean arcanum$tryCaptureRecastTuningSnapshot(TuningCastSnapshot snapshot);
}
