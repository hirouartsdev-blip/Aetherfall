package dev.arcanum.irons.combatclash.slam;

/** Executable acceptance checks covering real landing, ceiling abort, timeout and bounded cosmetics. */
public final class GroundSlamModelAcceptance {
    public static void main(String[] args) {
        GroundSlamModel.State s = GroundSlamModel.State.begin();
        for (int i = 0; i < 7; i++) {
            var step = GroundSlamModel.tick(s, true, 0); s = step.state();
            require(!step.impact(), "standing still must never trigger slam damage");
        }
        require(s.phase() == 0, "obstructed launch must expire");
        s = GroundSlamModel.State.begin();
        int plunge = 0;
        for (int i = 0; i < 8; i++) {
            var step = GroundSlamModel.tick(s, false, .4); s = step.state();
            if (step.plungeStarted()) plunge++;
            require(!step.impact(), "airborne state cannot invent an impact");
        }
        require(plunge == 0 && s.phase() == 1, "flight never becomes a plunge automatically");
        var ordinaryLanding = GroundSlamModel.tick(s, true, 0);
        require(!ordinaryLanding.impact() && ordinaryLanding.state().phase() == 0, "landing without attack causes no impact or recovery lock");
        require(!GroundSlamModel.canPlunge(s, 12, 20, 50), "looking forward cannot arm plunge");
        require(!GroundSlamModel.canPlunge(s, 12, Double.NaN, 50), "invalid pitch cannot arm plunge");
        require(GroundSlamModel.canPlunge(s, 12, 80, 50), "timely downward attack is eligible");
        require(!GroundSlamModel.canPlunge(new GroundSlamModel.State(1, 13, 13, true), 12, 80, 50), "late attack is rejected");
        require(!GroundSlamModel.canPlunge(GroundSlamModel.State.begin(), 12, 80, 50), "grounded launch cannot plunge yet");
        var explicit = GroundSlamModel.plunge(s);
        var landed = GroundSlamModel.tick(explicit, true, 0);
        require(landed.impact() && landed.state().phase() == 3, "real landing triggers exactly one impact");
        s = landed.state();
        for (int i = 0; i < GroundSlamModel.RECOVERY_TICKS; i++) {
            var step = GroundSlamModel.tick(s, true, 0); s = step.state();
            require(!step.impact(), "recovery never repeats damage");
        }
        require(s.phase() == 0, "recovery releases input");
        s = GroundSlamModel.State.begin();
        for (int i = 0; i <= GroundSlamModel.MAX_AIR_TICKS; i++) s = GroundSlamModel.tick(s, false, -.2).state();
        require(s.phase() == 0, "flight over a pit cannot stay active forever");
        var noCharge = GroundSlamModel.launch(5, 6, 20, 0, 0, 1, 0);
        require(noCharge.x() == 0 && noCharge.y() == 0 && noCharge.z() == 0, "short tap cannot produce charged velocity");
        var forward = GroundSlamModel.launch(20, 6, 20, 0, 0, 1, 0);
        var backward = GroundSlamModel.launch(20, 6, 20, 0, 0, -1, 0);
        require(forward.z() > 0 && backward.z() < 0 && forward.y() == backward.y(), "back input reverses camera-relative direction");
        var sideways = GroundSlamModel.launch(20, 6, 20, 90, 0, 1, 0);
        require(sideways.x() < -.9 && Math.abs(sideways.z()) < .001, "camera yaw rotates dash");
        var fallback = GroundSlamModel.launch(20, 6, 20, 0, 0, 0, 0);
        require(fallback.equals(forward), "no movement uses looking direction");
        var vertical = GroundSlamModel.launch(20, 6, 20, 0, -80, 0, 0);
        require(vertical.y() > forward.y() && vertical.z() < forward.z(), "looking up favors height over distance");
        var straightUp = GroundSlamModel.launch(20, 6, 20, 123, -90, 0, 0);
        require(straightUp.x() == 0 && straightUp.z() == 0 && straightUp.y() > 0, "looking straight up launches exactly vertically");
        var diagonal = GroundSlamModel.launch(20, 6, 20, 0, 0, 1, 1);
        require(Math.abs(Math.hypot(diagonal.x(), diagonal.z()) - Math.hypot(forward.x(), forward.z())) < .0001, "diagonal input cannot multiply dash power");
        require(GroundSlamModel.launch(200, 6, 20, 0, 0, 1, 0).equals(forward), "charge power is bounded");
        require(GroundSlamModel.launch(20, 6, 20, 0, 0, 2, 0).y() == 0, "reject forged movement axis");
        require(GroundSlamModel.tick(GroundSlamModel.State.charge(), true, 0).state().phase() == 4, "charging never auto launches");
        require(GroundSlamModel.falloff(4, 3.25) == 0, "no hits outside radius");
        require(GroundSlamModel.falloff(Double.NaN, 3.25) == 0, "reject nonfinite positions");
        require(GroundSlamModel.falloff(0, 3.25) == 1, "center damage unchanged");
        require(GroundSlamModel.falloff(3, 3.25) < GroundSlamModel.falloff(1, 3.25), "edge hits are weaker");
        require(GroundSlamModel.debrisHeight(0, .3) == 0 && GroundSlamModel.debrisHeight(24, .3) == 0, "fragments return to ground");
        require(GroundSlamModel.debrisHeight(6, .3) > 0, "fragments visibly rise");
        require(GroundSlamImpactKind.choose(false, false, false, false, false) == GroundSlamImpactKind.DESCENDING_CUT,
                "short blades use a cut rather than a ground explosion");
        require(GroundSlamImpactKind.choose(false, false, false, false, true) == GroundSlamImpactKind.GROUND_SLAM,
                "heavy weapon metadata selects impact");
        require(GroundSlamImpactKind.choose(false, false, false, true, true) == GroundSlamImpactKind.GROUND_PUNCH,
                "resolved fists retain their punch even with two-handed metadata");
        require(GroundSlamImpactKind.choose(true, true, true, true, true) == GroundSlamImpactKind.DESCENDING_CUT,
                "explicit cut tag has documented deterministic precedence");
        require(GroundSlamImpactKind.choose(false, true, true, true, false) == GroundSlamImpactKind.GROUND_SLAM,
                "explicit impact tag is honored within eligible weapons");
        require(!GroundSlamImpactKind.DESCENDING_CUT.createsDebris(), "cut packets cannot authorize block debris");
        require(GroundSlamImpactKind.GROUND_PUNCH.createsDebris() && GroundSlamImpactKind.GROUND_SLAM.createsDebris(),
                "only actual ground-impact styles may lift cosmetic fragments");
        require(GroundSlamImpactKind.fromId(-1) == null && GroundSlamImpactKind.fromId(3) == null,
                "unknown network kind cannot silently become an impact");
        for (var kind : GroundSlamImpactKind.values()) {
            require(GroundSlamImpactKind.fromId(kind.id()) == kind, "protocol IDs round trip");
            s = new GroundSlamModel.State(GroundSlamModel.RECOVERY, 10, 0, true);
            for (int i = 1; i <= kind.recoveryTicks(); i++) {
                var step = GroundSlamModel.tick(s, true, 0, kind.recoveryTicks()); s = step.state();
                require(!step.impact(), "all recovery styles suppress repeated damage");
                require(s.phase() == (i < kind.recoveryTicks() ? GroundSlamModel.RECOVERY : GroundSlamModel.IDLE),
                        "style-specific recovery releases exactly at its duration");
            }
        }
        require(GroundSlamModel.withinCutArc(0, 2, 0, 100), "forward target is inside descending cut");
        require(!GroundSlamModel.withinCutArc(0, -2, 0, 100), "cut cannot damage enemies behind the player");
        require(!GroundSlamModel.withinCutArc(2, 0, 0, 100), "cut cannot become a radial explosion");
        require(GroundSlamModel.withinCutArc(-2, 0, 90, 100), "cut arc rotates with captured native yaw");
        require(!GroundSlamModel.withinCutArc(Double.NaN, 1, 0, 100)
                && !GroundSlamModel.withinCutArc(0, 1, Double.NaN, 100), "nonfinite cone geometry is rejected");
        System.out.println("GroundSlamModelAcceptance PASS");
    }
    private static void require(boolean condition, String detail) { if (!condition) throw new AssertionError(detail); }
}
