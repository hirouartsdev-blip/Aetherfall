package dev.arcanum.irons.nativeportal;

import java.util.Map;

/** Framework-free executable checks of request validation and float transport precision. */
public final class PortalTuningAcceptance {
    public static void main(String[] args) {
        int assertions = 0;
        for (int tenth = 10; tenth <= 30; tenth++) {
            double size = tenth / 10.0;
            require(PortalTuning.fromMap(Map.of("size", size)).size() == size, "valid request " + size);
            require(PortalTuning.fromFloat((float) size).size() == size, "float sync " + size);
            assertions += 2;
        }
        for (double invalid : new double[]{0, .9, 3.1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 1.05, 1.999}) {
            reject(() -> new PortalTuning(invalid));
            assertions++;
        }
        reject(() -> PortalTuning.fromMap(null));
        reject(() -> PortalTuning.fromMap(Map.of()));
        reject(() -> PortalTuning.fromMap(Map.of("size", 1.0, "speed", 1.0)));
        require(PortalTuning.DEFAULT.size() == 1 && PortalTuning.DEFAULT.toMap().equals(Map.of("size", 1.0)), "default preserves native size");
        assertions += 4;
        System.out.println("ARCANUM_PORTAL_TUNING_ACCEPTANCE PASS assertions=" + assertions);
    }
    private static void reject(Runnable action) {
        try { action.run(); } catch (IllegalArgumentException expected) { return; }
        throw new IllegalStateException("Expected invalid portal tuning to be rejected");
    }
    private static void require(boolean condition, String message) { if (!condition) throw new IllegalStateException(message); }
}
