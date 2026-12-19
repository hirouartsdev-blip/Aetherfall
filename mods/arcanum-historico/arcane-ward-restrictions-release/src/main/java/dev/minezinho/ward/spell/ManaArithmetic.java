package dev.minezinho.ward.spell;

/** Pure, conservative arithmetic for Iron's float balance and the ward's double reserve. */
public final class ManaArithmetic {
    public record Debit(float after, double paid) {}
    public record Transfer(float donorAfter, float recipientAfter, double paid, double received) {
        public boolean valid() { return paid > 0 && received > 0; }
    }

    /** Rounds the remainder upward so the donor never spends more than the bounded offer. */
    public static Debit debit(float donor, double offered, double space) {
        if (!Float.isFinite(donor) || donor <= 0 || !Double.isFinite(offered)
                || !Double.isFinite(space) || offered <= 0 || space <= 0) return new Debit(donor, 0);
        double request = Math.min(donor, Math.min(offered, space));
        float after = ceilingFloat((double) donor - request);
        double paid = (double) donor - after;
        return paid > 0 && paid <= request ? new Debit(after, paid) : new Debit(donor, 0);
    }

    /**
     * The recipient is rounded down: its measured gain can never exceed the donor's measured debit.
     * Different float exponents can leave less than one recipient ULP of rounding loss; no mana is created.
     */
    public static Transfer transfer(float donor, float recipient, double maximum, double offered) {
        if (!Float.isFinite(recipient) || recipient < 0 || !Double.isFinite(maximum)
                || maximum <= recipient) return none(donor, recipient);
        Debit debit = debit(donor, offered, maximum - recipient);
        if (debit.paid <= 0) return none(donor, recipient);
        float after = floorFloat((double) recipient + debit.paid);
        double gained = (double) after - recipient;
        if (gained <= 0 || gained > debit.paid || after > maximum) return none(donor, recipient);
        return new Transfer(debit.after, after, debit.paid, gained);
    }

    private static Transfer none(float donor, float recipient) { return new Transfer(donor, recipient, 0, 0); }
    public static float floorFloat(double value) {
        float result = (float) value;
        return result > value ? Math.nextDown(result) : result;
    }
    private static float ceilingFloat(double value) {
        float result = (float) value;
        return result < value ? Math.nextUp(result) : result;
    }
    private ManaArithmetic() {}
}
