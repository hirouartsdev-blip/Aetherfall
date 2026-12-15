package dev.minezinho.ward.client;

/** Pure proportional warning geometry; visibility begins at most fifteen blocks from the shell. */
public final class WardApproachMath {
    public static final double MAX_WARNING=15,REFERENCE_RADIUS=96;

    public static double warningDistance(double radius){
        return Math.min(MAX_WARNING,safeNonnegative(radius)*MAX_WARNING/REFERENCE_RADIUS);
    }

    public static int proximityAlpha(double gap,double warningDistance){
        if(!Double.isFinite(gap)||!Double.isFinite(warningDistance)||warningDistance<=0||gap>=warningDistance)return 0;
        double distance=Math.max(0,gap),proximity=1-distance/warningDistance;
        double arrival=Math.clamp((warningDistance-distance)/Math.min(5,warningDistance*.4),0,1);
        return (int)Math.round((95+100*proximity)*arrival);
    }

    public static double patchRadius(double radius,double gap){
        double warning=warningDistance(radius),maximum=Math.min(8,safeNonnegative(radius)*.2);
        if(!Double.isFinite(gap)||warning<=0)return 0;
        return maximum*(.7+.3*Math.clamp(1-Math.max(0,gap)/warning,0,1));
    }

    private static double safeNonnegative(double value){return Double.isFinite(value)?Math.max(0,value):0;}
    private WardApproachMath(){}
}
