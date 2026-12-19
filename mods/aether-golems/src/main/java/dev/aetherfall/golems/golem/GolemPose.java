package dev.aetherfall.golems.golem;

import dev.aetherfall.golems.golem.GolemBlueprint.Part;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.EnumMap;

/**
 * Esqueleto do golem: ângulos das juntas (em radianos) e o deslocamento do corpo. A partir disso calcula,
 * para cada parte, a transformação do espaço do golem para a pose atual (rotação + translação).
 * <p>
 * Convenções (espaço do golem: +Y cima, +Z frente, +X esquerda dele):
 * <ul>
 *   <li>shoulder/hip positivos levam braço/perna para a FRENTE;</li>
 *   <li>elbow positivo dobra o antebraço para a frente; knee positivo dobra a canela para trás;</li>
 *   <li>lean positivo inclina o tronco para a frente; headPitch positivo abaixa a cabeça.</li>
 * </ul>
 */
public final class GolemPose {

    public double lean, twist, headYaw, headPitch;
    public double shoulderL, shoulderR, spreadL = Math.toRadians(9), spreadR = Math.toRadians(9);
    public double elbowL, elbowR, hipL, hipR, kneeL, kneeR;
    /** Abertura das pernas para o lado (positivo = para fora), para agachar de pernas abertas. */
    public double hipSpreadL, hipSpreadR;
    public final Vector3d offset = new Vector3d();

    // juntas (pivôs) no espaço do golem
    private static final Vector3d WAIST = new Vector3d(0, -2.5, 0);
    private static final Vector3d NECK = new Vector3d(0, 3.5, 0);
    private static final Vector3d SHOULDER_L = new Vector3d(5.5, 4, 0), SHOULDER_R = new Vector3d(-5.5, 4, 0);
    private static final Vector3d ELBOW_L = new Vector3d(5.5, -1.5, -0.5), ELBOW_R = new Vector3d(-5.5, -1.5, -0.5);
    private static final Vector3d HIP_L = new Vector3d(2, -3.5, 0), HIP_R = new Vector3d(-2, -3.5, 0);
    private static final Vector3d KNEE_L = new Vector3d(2, -6.5, 0), KNEE_R = new Vector3d(-2, -6.5, 0);

    /** Transformação rígida: p ↦ q·p + t. */
    public record Xf(Quaterniond q, Vector3d t) {
        static Xf identity() { return new Xf(new Quaterniond(), new Vector3d()); }

        static Xf translate(Vector3d t) { return new Xf(new Quaterniond(), new Vector3d(t)); }

        static Xf about(Quaterniond q, Vector3d pivot) {
            return new Xf(q, new Vector3d(pivot).sub(q.transform(new Vector3d(pivot))));
        }

        /** this ∘ other: aplica other primeiro. */
        Xf then(Xf other) {
            Quaterniond nq = new Quaterniond(q).mul(other.q);
            Vector3d nt = q.transform(new Vector3d(other.t)).add(t);
            return new Xf(nq, nt);
        }

        public Vector3d apply(Vector3d p) {
            return q.transform(new Vector3d(p)).add(t);
        }
    }

    public GolemPose copy() {
        GolemPose p = new GolemPose();
        p.set(this);
        return p;
    }

    public void set(GolemPose o) {
        lean = o.lean; twist = o.twist; headYaw = o.headYaw; headPitch = o.headPitch;
        shoulderL = o.shoulderL; shoulderR = o.shoulderR; spreadL = o.spreadL; spreadR = o.spreadR;
        elbowL = o.elbowL; elbowR = o.elbowR; hipL = o.hipL; hipR = o.hipR; kneeL = o.kneeL; kneeR = o.kneeR;
        hipSpreadL = o.hipSpreadL; hipSpreadR = o.hipSpreadR;
        offset.set(o.offset);
    }

    /** Aproxima esta pose de {@code target} (fração por tick), para os movimentos não serem bruscos. */
    public void approach(GolemPose t, double f) {
        lean += (t.lean - lean) * f; twist += (t.twist - twist) * f;
        headYaw += (t.headYaw - headYaw) * f; headPitch += (t.headPitch - headPitch) * f;
        shoulderL += (t.shoulderL - shoulderL) * f; shoulderR += (t.shoulderR - shoulderR) * f;
        spreadL += (t.spreadL - spreadL) * f; spreadR += (t.spreadR - spreadR) * f;
        elbowL += (t.elbowL - elbowL) * f; elbowR += (t.elbowR - elbowR) * f;
        hipL += (t.hipL - hipL) * f; hipR += (t.hipR - hipR) * f;
        kneeL += (t.kneeL - kneeL) * f; kneeR += (t.kneeR - kneeR) * f;
        hipSpreadL += (t.hipSpreadL - hipSpreadL) * f; hipSpreadR += (t.hipSpreadR - hipSpreadR) * f;
        offset.lerp(t.offset, f);
    }

    /** Transformação de cada parte (espaço do golem → espaço do golem na pose). */
    /** A junta que prende a parte ao corpo (no golem grande, espaço do golem): pescoço, ombro, cotovelo, quadril, joelho. */
    public static @org.jetbrains.annotations.Nullable Vector3d pivot(GolemBlueprint.Part p) {
        Vector3d v = switch (p) {
            case HEAD -> NECK;
            case UPPER_ARM_LEFT -> SHOULDER_L;
            case UPPER_ARM_RIGHT -> SHOULDER_R;
            case FOREARM_LEFT -> ELBOW_L;
            case FOREARM_RIGHT -> ELBOW_R;
            case THIGH_LEFT -> HIP_L;
            case THIGH_RIGHT -> HIP_R;
            case SHIN_LEFT -> KNEE_L;
            case SHIN_RIGHT -> KNEE_R;
            default -> null;
        };
        return v == null ? null : new Vector3d(v);
    }

    public EnumMap<Part, Xf> solve() { return solve(1.0); }

    /** Como {@link #solve()}, num golem de tamanho {@code s}: os ângulos são os mesmos; pivôs e deslocamento escalam. */
    public EnumMap<Part, Xf> solve(double s) {
        EnumMap<Part, Xf> out = new EnumMap<>(Part.class);
        Vector3d WAIST = new Vector3d(GolemPose.WAIST).mul(s), NECK = new Vector3d(GolemPose.NECK).mul(s);
        Vector3d SHOULDER_L = new Vector3d(GolemPose.SHOULDER_L).mul(s), SHOULDER_R = new Vector3d(GolemPose.SHOULDER_R).mul(s);
        Vector3d ELBOW_L = new Vector3d(GolemPose.ELBOW_L).mul(s), ELBOW_R = new Vector3d(GolemPose.ELBOW_R).mul(s);
        Vector3d HIP_L = new Vector3d(GolemPose.HIP_L).mul(s), HIP_R = new Vector3d(GolemPose.HIP_R).mul(s);
        Vector3d KNEE_L = new Vector3d(GolemPose.KNEE_L).mul(s), KNEE_R = new Vector3d(GolemPose.KNEE_R).mul(s);
        Xf base = Xf.translate(new Vector3d(offset).mul(s));
        Xf torso = base.then(Xf.about(new Quaterniond().rotateY(twist).rotateX(lean), WAIST));
        out.put(Part.TORSO, torso);
        out.put(Part.HEAD, torso.then(Xf.about(new Quaterniond().rotateY(headYaw).rotateX(headPitch), NECK)));

        // articulações de verdade: cotovelo só dobra para a frente, joelho só para trás (nunca "quebrado" ao contrário)
        double elbowL = Math.max(0.0, Math.min(2.5, this.elbowL)), elbowR = Math.max(0.0, Math.min(2.5, this.elbowR));
        double kneeL = Math.max(0.0, Math.min(2.6, this.kneeL)), kneeR = Math.max(0.0, Math.min(2.6, this.kneeR));
        double shoulderL = Math.max(-1.6, Math.min(3.3, this.shoulderL)), shoulderR = Math.max(-1.6, Math.min(3.3, this.shoulderR));
        Xf upperL = torso.then(Xf.about(new Quaterniond().rotateZ(spreadL).rotateX(-shoulderL), SHOULDER_L));
        Xf upperR = torso.then(Xf.about(new Quaterniond().rotateZ(-spreadR).rotateX(-shoulderR), SHOULDER_R));
        out.put(Part.UPPER_ARM_LEFT, upperL);
        out.put(Part.UPPER_ARM_RIGHT, upperR);
        out.put(Part.FOREARM_LEFT, upperL.then(Xf.about(new Quaterniond().rotateX(-elbowL), ELBOW_L)));
        out.put(Part.FOREARM_RIGHT, upperR.then(Xf.about(new Quaterniond().rotateX(-elbowR), ELBOW_R)));

        Xf thighL = base.then(Xf.about(new Quaterniond().rotateZ(hipSpreadL).rotateX(-hipL), HIP_L));
        Xf thighR = base.then(Xf.about(new Quaterniond().rotateZ(-hipSpreadR).rotateX(-hipR), HIP_R));
        out.put(Part.THIGH_LEFT, thighL);
        out.put(Part.THIGH_RIGHT, thighR);
        out.put(Part.SHIN_LEFT, thighL.then(Xf.about(new Quaterniond().rotateX(kneeL), KNEE_L)));
        out.put(Part.SHIN_RIGHT, thighR.then(Xf.about(new Quaterniond().rotateX(kneeR), KNEE_R)));
        return out;
    }

    public static Xf identity() { return Xf.identity(); }
}
