package dev.arcanum.irons.manabirth;

import java.util.random.RandomGenerator;

/** Server-configurable weights are normalized together, rather than requiring a sum of 100. */
public record ManaBirthDistribution(double noManaWeight, double weakWeight, double commonWeight,
                                    double highWeight, double exceptionalWeight, Range weak,
                                    Range common, Range high, Range exceptional) {
    public static final ManaBirthDistribution DEFAULT = new ManaBirthDistribution(
            0.5, 15, 78, 5, 1.5, new Range(20, 79), new Range(80, 200),
            new Range(201, 500), new Range(501, 1000));

    public ManaBirthDistribution {
        double sum = 0;
        for (double weight : new double[]{noManaWeight, weakWeight, commonWeight, highWeight, exceptionalWeight}) {
            if (!Double.isFinite(weight) || weight < 0) throw new IllegalArgumentException("Invalid birth weight");
            sum += weight;
        }
        if (!Double.isFinite(sum) || sum <= 0 || weak == null || common == null || high == null || exceptional == null)
            throw new IllegalArgumentException("Empty birth distribution");
    }

    public ManaBirthProfile roll(RandomGenerator random) {
        double cursor = random.nextDouble() * totalWeight();
        if (cursor < noManaWeight) return new ManaBirthProfile(0, ManaBirthTier.NO_MANA, false);
        cursor -= noManaWeight;
        if (cursor < weakWeight) return fromRange(random, weak, ManaBirthTier.WEAK);
        cursor -= weakWeight;
        if (cursor < commonWeight) return fromRange(random, common, ManaBirthTier.COMMON);
        cursor -= commonWeight;
        if (cursor < highWeight) return fromRange(random, high, ManaBirthTier.HIGH);
        return fromRange(random, exceptional, ManaBirthTier.EXCEPTIONAL);
    }

    private static ManaBirthProfile fromRange(RandomGenerator random, Range range, ManaBirthTier tier) {
        return new ManaBirthProfile(random.nextInt(range.minimum, range.maximum + 1), tier, false);
    }

    public double totalWeight() {
        return noManaWeight + weakWeight + commonWeight + highWeight + exceptionalWeight;
    }

    public record Range(int minimum, int maximum) {
        public Range {
            if (minimum < 1 || maximum < minimum || maximum > 1_000_000)
                throw new IllegalArgumentException("Invalid mana birth range");
        }
    }
}
