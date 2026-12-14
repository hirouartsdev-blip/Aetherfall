package dev.aetherfall.mana.core;

/** Pure accounting model: no ticks, chunks, player objects or game dependencies. */
public final class ManaAccount {
    public int schema=1;
    public double balance,maximum,pendingRecovery;
    public long referenceMillis,lastSleepDay=Long.MIN_VALUE;
    public boolean deathPending;
    public long revision;
    public ManaAccount(){}
    public ManaAccount(double mana,double maximum,long now){this.maximum=cap(maximum);this.balance=clamp(mana,this.maximum);referenceMillis=now;}
    public void advance(long now,double nextMaximum,double multiplier,double fullSeconds){
        nextMaximum=cap(nextMaximum);
        if(now>referenceMillis){
            double seconds=((double)now-referenceMillis)/1000d;
            if(!deathPending)balance+=Math.min(maximum,nextMaximum)*Math.max(0,multiplier)*seconds/fullSeconds;
            referenceMillis=now;
        }
        maximum=nextMaximum;balance=clamp(balance,maximum);
    }
    /** External writes are deltas relative to the exact float last published to Iron's. */
    public void observe(float previousPublished,float currentRaw){
        if(!Float.isFinite(currentRaw)){balance=0;return;}
        if(Float.compare(previousPublished,currentRaw)==0)return;
        balance=currentRaw<0?0:currentRaw>=maximum?maximum:clamp(balance+(double)currentRaw-previousPublished,maximum);
    }
    public double grant(double amount){double before=balance;balance=clamp(balance+Math.max(0,Double.isFinite(amount)?amount:0),maximum);return balance-before;}
    public boolean sleep(long wakeDay,double seconds,double fullSeconds){
        if(wakeDay<=lastSleepDay||deathPending)return false;
        lastSleepDay=wakeDay;grant(maximum*Math.max(0,seconds)/fullSeconds);return true;
    }
    public void authoritative(double mana,double cap,long now){maximum=cap(cap);balance=clamp(mana,maximum);pendingRecovery=0;referenceMillis=Math.max(referenceMillis,now);}
    public static double cap(double maximum){return Double.isFinite(maximum)?Math.max(0,maximum):0;}
    public static double clamp(double value,double maximum){return Double.isFinite(value)?Math.clamp(value,0d,maximum):0;}
    /** Native float spending must never expose more mana than the canonical double balance. */
    public static float publishableFloat(double balance){
        float value=(float)balance;
        return value>balance?Math.nextDown(value):value;
    }
}
