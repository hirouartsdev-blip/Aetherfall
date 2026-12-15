package dev.aetherfall.mana.cost;
/** Local control flow caught at the native cast boundary; never crosses a game tick. */
public final class ManaPaymentRejected extends RuntimeException {
    public ManaPaymentRejected(){super(null,null,false,false);}
}
