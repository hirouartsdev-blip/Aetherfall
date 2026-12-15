package dev.aetherfall.golems.physics;

import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

public final class GolemMath {
    private GolemMath() {}

    /** Converte uma rotação em vetor eixo*ângulo (rad), sempre pelo caminho mais curto. */
    public static Vector3d toRotationVector(Quaterniondc q) {
        Quaterniond n = new Quaterniond(q).normalize();
        if (n.w < 0) n.set(-n.x, -n.y, -n.z, -n.w);
        double sinHalf = Math.sqrt(n.x * n.x + n.y * n.y + n.z * n.z);
        if (sinHalf < 1e-9) return new Vector3d();
        double angle = 2.0 * Math.atan2(sinHalf, n.w);
        return new Vector3d(n.x, n.y, n.z).mul(angle / sinHalf);
    }

    public static Vector3d clampLength(Vector3d v, double max) {
        double len = v.length();
        if (len > max && len > 1e-9) v.mul(max / len);
        return v;
    }

    /** Rotação de "olhar" do Minecraft (yaw em graus) para um quaternion onde +Z local aponta para a frente. */
    public static Quaterniond yaw(float yawDegrees) {
        return new Quaterniond().rotateY(-Math.toRadians(yawDegrees));
    }
}
