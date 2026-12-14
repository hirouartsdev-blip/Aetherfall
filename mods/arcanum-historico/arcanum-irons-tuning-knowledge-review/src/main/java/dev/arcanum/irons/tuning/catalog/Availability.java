package dev.arcanum.irons.tuning.catalog;

/** Server-resolved availability; a temporarily unmet condition does not erase knowledge. */
public enum Availability {
    AVAILABLE, UNKNOWN, CONDITION_UNMET, DISABLED, INVALID_LEVEL, NO_BOOK, NOT_LEARNED
}
