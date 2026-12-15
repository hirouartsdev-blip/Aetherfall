package dev.aetherfall.rewards;
import java.util.List;
/** Automatic inventory delivery must wait until late event additions have been balanced. */
public final class DropAccounting {
    public static final ThreadLocal<List<Runnable>> PENDING=new ThreadLocal<>();
    private DropAccounting(){}
}
