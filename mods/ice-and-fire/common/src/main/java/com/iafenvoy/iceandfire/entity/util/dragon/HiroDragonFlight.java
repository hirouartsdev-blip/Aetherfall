package com.iafenvoy.iceandfire.entity.util.dragon;

import com.iafenvoy.iceandfire.config.IafCommonConfig;
import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Hiro immersive dragon flight (see HIRO_DRAGON_REMASTER.md), aeroplane-style.
 * <p>
 * The rider's client owns a full 3D orientation (quaternion): A/D roll the dragon around its own nose and the roll
 * stays where it is left; mouse up/down pitches it around its own wings (so pulling while banked turns, pulling while
 * inverted dives, and loops are possible); mouse left/right is a light rudder. Lift acts along the dragon's up axis,
 * so a bank bends the flight path; the nose weathervanes into the airflow. Dives trade height for speed, climbs spend it,
 * wing beats (W) add thrust and cost stamina, a stall drops the nose and makes the dragon flap by itself.
 * <p>
 * Frames: canonical forward +Z, up +Y, right -X (Minecraft yaw 0 faces +Z). Euler angles follow Minecraft:
 * yaw as entity yaw, pitch positive = nose down, roll positive = right wing down. Renderer order yaw -> pitch -> roll.
 * <p>
 * Everywhere else {@link #tickVisual} smooths the tracked values (ridden dragons) or derives them from motion (AI).
 */
public final class HiroDragonFlight {
    // Handling (degrees / tick)
    public static final float MAX_ROLL_RATE = 9.0F;
    public static final float MAX_PITCH_RATE = 5.5F;
    public static final float MOUSE_TO_DEGREES = 0.15F;   // same factor as Entity#changeLookDirection
    public static final float RUDDER = 0.35F;
    // Speeds in normalized units; real speed = value * speedScale
    public static final double CRUISE = 0.95D;
    public static final double STALL = 0.34D;
    public static final double MAX_NORMALIZED = 2.7D;
    public static final double GRAVITY = 0.08D;
    // Lift equals gravity at 0.62 normalized (a slow glide); test 3 showed 0.92 g at cruise could not hold altitude.
    public static final double LIFT_K = GRAVITY / (0.62D * 0.62D);
    public static final double MAX_LIFT = GRAVITY * 2.6D;
    // Wing beats
    public static final double FLAP_THRUST = 0.075D;
    public static final double BURST_UP = 0.32D;
    public static final double BURST_FORWARD = 0.16D;
    public static final int BURST_COOLDOWN = 14;

    // Synced / visual state (degrees for roll and pitch, 0..1 for the rest)
    public float roll, prevRoll;
    public float flap, prevFlap;
    public float tuck, prevTuck;
    public float pitch, prevPitch;
    // Rider-side state
    public final Quaternionf orient = new Quaternionf();
    public final Quaternionf prevOrient = new Quaternionf();
    public boolean orientValid;
    public double mouseDX, mouseDY;          // accumulated raw mouse deltas (see EntityLookMixin)
    public float rollVelocity;
    public float stamina = 1.0F;
    public int burstCooldown;
    public int burstTicks;
    public boolean stalled;
    public boolean flagsDirty;
    // Where the drawn rider's eyes are, relative to the dragon's render origin (DragonRiderFeatureRenderer, client only)
    public Vec3d riderEyeOffset;
    public Vec3d riderUpAxis;
    public int riderEyeFrame = -100;
    // Render-frame orientation for the local rider (set by HiroFlightCamera before the camera updates)
    public float renderYaw, renderPitch, renderRoll;
    public boolean renderValid;
    private boolean prevJump;
    private float lastYaw;
    private boolean hasLastYaw;

    public static boolean isEnabled() {
        return IafCommonConfig.INSTANCE.dragon.immersiveFlight.getValue();
    }

    public static float wrapDegrees(float angle) {
        return MathHelper.wrapDegrees(angle);
    }

    public static double speedScale(DragonBaseEntity dragon) {
        double age = MathHelper.clamp((dragon.getAgeInDays() - 25) / 100.0D, 0.0D, 1.0D);
        return (0.95D + 0.85D * age) * IafCommonConfig.INSTANCE.dragon.dragonFlightSpeedMod.getValue();
    }

    public static float staminaTicks(DragonBaseEntity dragon) {
        double age = MathHelper.clamp((dragon.getAgeInDays() - 25) / 100.0D, 0.0D, 1.0D);
        return (float) (20 * (14 + 26 * age) * IafCommonConfig.INSTANCE.dragon.immersiveFlightStamina.getValue());
    }

    /** Agility: young dragons turn faster, elders are heavier. */
    public static float agility(DragonBaseEntity dragon) {
        double age = MathHelper.clamp((dragon.getAgeInDays() - 25) / 100.0D, 0.0D, 1.0D);
        return (float) (1.15D - 0.45D * age);
    }

    private void storePrev() {
        this.prevRoll = this.roll;
        this.prevFlap = this.flap;
        this.prevTuck = this.tuck;
        this.prevPitch = this.pitch;
        this.prevOrient.set(this.orient);
    }

    public float getRoll(float partial) {
        return this.prevRoll + wrapDegrees(this.roll - this.prevRoll) * partial;
    }

    public float getFlap(float partial) {
        return MathHelper.lerp(partial, this.prevFlap, this.flap);
    }

    public float getTuck(float partial) {
        return MathHelper.lerp(partial, this.prevTuck, this.tuck);
    }

    public float getPitch(float partial) {
        return MathHelper.lerp(partial, this.prevPitch, this.pitch);
    }

    // ---- orientation helpers ----------------------------------------------------------------------------------

    public static Quaternionf fromEuler(float yawDeg, float pitchDeg, float rollDeg) {
        return new Quaternionf()
                .rotateY((float) Math.toRadians(-yawDeg))
                .rotateX((float) Math.toRadians(pitchDeg))
                .rotateZ((float) Math.toRadians(rollDeg));
    }

    public static Vec3d forward(Quaternionf q) {
        Vector3f v = q.transform(new Vector3f(0, 0, 1));
        return new Vec3d(v.x, v.y, v.z);
    }

    public static Vec3d up(Quaternionf q) {
        Vector3f v = q.transform(new Vector3f(0, 1, 0));
        return new Vec3d(v.x, v.y, v.z);
    }

    /** Returns {yaw, pitch, roll} in degrees (Minecraft conventions). keepYaw is used when the nose is vertical. */
    public static float[] toEuler(Quaternionf q, float keepYaw) {
        Vec3d f = forward(q), u = up(q);
        float pitch = (float) Math.toDegrees(Math.asin(MathHelper.clamp(-f.y, -1, 1)));
        double h = Math.sqrt(f.x * f.x + f.z * f.z);
        float yaw = h > 1.0E-3D ? (float) Math.toDegrees(Math.atan2(-f.x, f.z)) : keepYaw;
        Quaternionf level = fromEuler(yaw, pitch, 0);
        Vec3d u0 = up(level);
        Vector3f r = level.transform(new Vector3f(-1, 0, 0));
        double sin = u.x * r.x + u.y * r.y + u.z * r.z;
        double cos = u.dotProduct(u0);
        float roll = (float) Math.toDegrees(Math.atan2(sin, cos));
        return new float[]{yaw, pitch, roll};
    }

    /** World-space rotation that turns vector a toward b by at most maxRad. */
    private static Quaternionf turnToward(Vec3d a, Vec3d b, double fraction, double maxRad) {
        Vec3d axis = a.crossProduct(b);
        double s = axis.length();
        double angle = Math.atan2(s, a.dotProduct(b));
        if (s < 1.0E-6D || angle < 1.0E-5D) return new Quaternionf();
        double turn = Math.min(maxRad, angle * fraction);
        return new Quaternionf().rotateAxis((float) turn, (float) (axis.x / s), (float) (axis.y / s), (float) (axis.z / s));
    }

    /** Starts flight from the rider's view: yaw from the rider, level wings, current pitch limited. */
    public void beginFlight(LivingEntity rider) {
        this.orient.set(fromEuler(rider.getYaw(), MathHelper.clamp(rider.getPitch(), -30, 30), 0));
        this.prevOrient.set(this.orient);
        this.orientValid = true;
        this.mouseDX = this.mouseDY = 0;
        this.rollVelocity = 0;
    }

    /**
     * Rider-controlled flight while the dragon is in FLYING mode. Runs only where the dragon's movement is simulated
     * (the rider's client). Moves the dragon and points the rider's view along the dragon.
     */
    public void tickRider(DragonBaseEntity dragon, LivingEntity rider) {
        this.storePrev();
        if (!this.orientValid) this.beginFlight(rider);
        final double scale = Math.max(0.05D, speedScale(dragon));
        final float agility = agility(dragon);
        final float strafeInput = rider.sidewaysSpeed;     // + = left (A)
        final boolean flapping = rider.forwardSpeed > 0.05F;
        final boolean braking = rider.forwardSpeed < -0.05F;
        final boolean jump = dragon.isGoingUp();
        final boolean tuckKey = dragon.isGoingDown();

        // ---- Controls in the dragon's own frame ----------------------------------------------------------------
        // Roll (A/D): accelerates while held, holds the bank when released (no auto-levelling).
        float rollTarget = Math.abs(strafeInput) > 0.05F ? -Math.signum(strafeInput) * MAX_ROLL_RATE * agility : 0.0F;
        this.rollVelocity += (rollTarget - this.rollVelocity) * (rollTarget == 0 ? 0.35F : 0.25F);
        // Pitch (mouse Y): mouse up = nose up. Rate-limited so the dragon has weight.
        float pitchInput = (float) (this.mouseDY * MOUSE_TO_DEGREES);
        float maxPitch = MAX_PITCH_RATE * agility;
        float pitchDelta = MathHelper.clamp(pitchInput, -maxPitch, maxPitch);
        // Rudder (mouse X): light yaw around the dragon's up axis.
        float yawDelta = MathHelper.clamp((float) (this.mouseDX * MOUSE_TO_DEGREES * RUDDER), -2.5F * agility, 2.5F * agility);
        this.mouseDX = 0;
        this.mouseDY = 0;
        this.orient.rotateZ((float) Math.toRadians(this.rollVelocity))
                .rotateX((float) Math.toRadians(pitchDelta))
                .rotateY((float) Math.toRadians(-yawDelta));

        Vec3d f = forward(this.orient), u = up(this.orient);

        // ---- Velocity in normalized units ----------------------------------------------------------------------
        Vec3d vel = dragon.getVelocity().multiply(1.0D / scale);
        double vf = vel.dotProduct(f);

        // Tuck (dive key): folded wings, less lift and drag.
        this.tuck += ((tuckKey ? 1.0F : 0.0F) - this.tuck) * 0.2F;

        // Lift along the dragon's up axis, from forward airspeed.
        this.stalled = vf < STALL && !flapping && this.burstTicks <= 0;
        double liftMag = vf > 0 ? Math.min(MAX_LIFT, LIFT_K * vf * vf) : 0.0D;
        if (vf < STALL) liftMag *= MathHelper.clamp(vf / STALL, 0.0D, 1.0D);
        liftMag *= 1.0D - 0.8D * this.tuck;
        vel = vel.add(u.multiply(liftMag)).add(0, -GRAVITY, 0);

        // Airflow: the velocity bends toward the nose (wings act as a keel) without losing speed.
        double speed = vel.length();
        if (speed > 1.0E-4D) {
            Vec3d along = f.multiply(speed * Math.signum(Math.max(vf, 0.0D) + 1.0E-6D));
            double align = 0.07D * (1.0D - 0.6D * this.tuck);
            vel = vel.add(along.subtract(vel).multiply(align));
        }
        // Drag: more when the body is broadside to the airflow.
        double side = vel.subtract(f.multiply(vel.dotProduct(f))).length();
        double drag = 0.993D + 0.004D * this.tuck - 0.02D * Math.min(1.0D, side / Math.max(0.2D, vel.length()));
        vel = vel.multiply(drag);

        // ---- Wing beats --------------------------------------------------------------------------------------
        final float staminaUse = 1.0F / Math.max(1.0F, staminaTicks(dragon));
        float flapTarget = 0.0F;
        if (flapping) {
            float power = this.stamina > 0.0F ? 1.0F : 0.3F;
            double need = MathHelper.clamp((CRUISE - vel.dotProduct(f)) / CRUISE, 0.25D, 1.0D);
            vel = vel.add(f.multiply(FLAP_THRUST * need * power)).add(u.multiply(0.012D * power));
            this.stamina = Math.max(0.0F, this.stamina - staminaUse);
            flapTarget = this.stamina > 0.0F ? 1.0F : 0.55F;
        } else if (this.stalled && this.stamina > 0.05F) {
            // Out of airspeed: the dragon beats its wings by itself and lets the nose drop to regain speed.
            vel = vel.add(u.multiply(0.035D)).add(f.multiply(0.02D));
            this.stamina = Math.max(0.0F, this.stamina - staminaUse * 0.6F);
            flapTarget = 0.75F;
        } else if (Math.abs(f.y) < 0.5D) {
            this.stamina = Math.min(1.0F, this.stamina + staminaUse * 0.55F);
        }
        if (vf < STALL) {
            // Stall: nose falls toward the ground (world-space turn of the forward axis toward -Y).
            this.orient.premul(turnToward(f, new Vec3d(0, -1, 0), 0.03D * (1.0D - Math.max(0, vf) / STALL), Math.toRadians(2.0D)));
        }

        if (this.burstCooldown > 0) this.burstCooldown--;
        if (this.burstTicks > 0) this.burstTicks--;
        if (jump && !this.prevJump && this.burstCooldown <= 0 && this.stamina > 0.06F) {
            vel = vel.add(u.multiply(BURST_UP)).add(f.multiply(BURST_FORWARD));
            this.stamina = Math.max(0.0F, this.stamina - 0.07F);
            this.burstCooldown = BURST_COOLDOWN;
            this.burstTicks = 10;
        }
        this.prevJump = jump;
        if (this.burstTicks > 0) flapTarget = 1.0F;
        if (braking) {
            vel = vel.multiply(0.93D);
            flapTarget = Math.max(flapTarget, 0.6F);
        }
        this.flap += (flapTarget - this.flap) * (flapTarget > this.flap ? 0.3F : 0.12F);

        // Weathervane: the nose slowly follows the real flight path (makes banked flight curve).
        if (vel.length() > 0.25D) {
            this.orient.premul(turnToward(f, vel.normalize(), 0.06D, Math.toRadians(3.0D)));
        }
        this.orient.normalize();

        // Cap
        double len = vel.length();
        if (len > MAX_NORMALIZED) vel = vel.multiply(MAX_NORMALIZED / len);

        // ---- Move -------------------------------------------------------------------------------------------
        Vec3d real = vel.multiply(scale);
        double cap = IafCommonConfig.INSTANCE.dragon.immersiveFlightMaxSpeed.getValue() * this.loadedTerrainFactor(dragon, real);
        double realLen = real.length();
        if (realLen > cap) real = real.multiply(cap / realLen);
        dragon.setVelocity(real);
        dragon.move(MovementType.SELF, real);
        if (dragon.horizontalCollision) {
            Vec3d after = dragon.getVelocity();
            dragon.setVelocity(new Vec3d(after.x * 0.35D, Math.max(after.y, 0.05D), after.z * 0.35D));
        }

        // ---- Euler for sync, renderer and the rider's view ------------------------------------------------------
        float[] e = toEuler(this.orient, rider.getYaw());
        this.pitch = e[1];
        this.roll = e[2];
        rider.setYaw(e[0]);
        rider.setPitch(MathHelper.clamp(e[1], -90, 90));
        rider.setHeadYaw(e[0]);
        rider.setBodyYaw(e[0]);

        // ---- Mode changes (sent to the server by ClientEvents) ----------------------------------------------
        if (braking && vel.length() < 0.3D) {
            this.endFlight(dragon, rider, true);
        } else if (dragon.isOnGround()) {
            this.endFlight(dragon, rider, false);
        }
    }

    private void endFlight(DragonBaseEntity dragon, LivingEntity rider, boolean hover) {
        dragon.setFlying(false);
        dragon.setHovering(hover);
        this.flagsDirty = true;
        this.orientValid = false;
        float[] e = toEuler(this.orient, rider.getYaw());
        rider.setPitch(MathHelper.clamp(e[1], -60, 60));
        this.roll = 0;
        this.rollVelocity = 0;
    }

    /**
     * 1.0 when the chunks ahead are loaded; drops toward 0.3 as the dragon nears chunks this world has not loaded.
     */
    private double loadedTerrainFactor(DragonBaseEntity dragon, Vec3d real) {
        double h = Math.sqrt(real.x * real.x + real.z * real.z);
        if (h < 0.2D) return 1.0D;
        double dx = real.x / h, dz = real.z / h;
        var chunks = dragon.getWorld().getChunkManager();
        int[] distances = {32, 64, 96};
        double[] factors = {0.3D, 0.55D, 0.8D};
        for (int i = 0; i < distances.length; i++) {
            int cx = MathHelper.floor(dragon.getX() + dx * distances[i]) >> 4;
            int cz = MathHelper.floor(dragon.getZ() + dz * distances[i]) >> 4;
            if (!chunks.isChunkLoaded(cx, cz)) return factors[i];
        }
        return 1.0D;
    }

    /**
     * Rider-side tick while hovering: body levels, wings keep beating, stamina recovers slowly. W starts flight.
     */
    public void tickRiderHover(DragonBaseEntity dragon, LivingEntity rider) {
        this.storePrev();
        this.orientValid = false;
        this.roll += wrapDegrees(-this.roll) * 0.25F;
        this.rollVelocity = 0;
        this.tuck += (0.0F - this.tuck) * 0.25F;
        this.flap += (1.0F - this.flap) * 0.2F;
        this.pitch += (dragon.getDragonPitch() - this.pitch) * 0.3F;
        this.stamina = Math.min(1.0F, this.stamina + 0.25F / Math.max(1.0F, staminaTicks(dragon)));
        this.burstTicks = 0;
        if (rider.forwardSpeed > 0.05F) {
            dragon.setHovering(false);
            dragon.setFlying(true);
            this.flagsDirty = true;
            this.beginFlight(rider);
            Vec3d f = forward(this.orient);
            double s = 0.45D * speedScale(dragon);
            dragon.setVelocity(dragon.getVelocity().add(f.x * s, 0.05D, f.z * s));
        }
    }

    /**
     * Ground tick for the rider: regenerate stamina, keep the body level.
     */
    public void tickGround(DragonBaseEntity dragon) {
        this.storePrev();
        this.orientValid = false;
        this.roll += wrapDegrees(-this.roll) * 0.3F;
        this.rollVelocity = 0;
        this.tuck *= 0.7F;
        this.flap *= 0.8F;
        this.pitch *= 0.7F;
        this.stamina = Math.min(1.0F, this.stamina + 2.0F / Math.max(1.0F, staminaTicks(dragon)));
    }

    /**
     * Client-side visual smoothing for dragons this client does not control.
     *
     * @param trackedRoll roll from the data tracker (ridden dragons) or NaN for AI dragons
     */
    public void tickVisual(DragonBaseEntity dragon, float trackedRoll, float trackedFlap, float trackedTuck) {
        this.storePrev();
        boolean airborne = dragon.isFlying() || dragon.isHovering();
        if (!airborne) {
            this.roll += wrapDegrees(-this.roll) * 0.3F;
            this.flap *= 0.8F;
            this.tuck *= 0.7F;
            this.hasLastYaw = false;
            return;
        }
        if (!Float.isNaN(trackedRoll)) {
            this.roll = wrapDegrees(this.roll + wrapDegrees(trackedRoll - this.roll) * 0.5F);
            this.flap += (trackedFlap - this.flap) * 0.4F;
            this.tuck += (trackedTuck - this.tuck) * 0.4F;
            return;
        }
        // AI dragon: bank into turns, beat the wings to climb or hover, glide when descending.
        float yaw = dragon.getYaw();
        float yawRate = this.hasLastYaw ? wrapDegrees(yaw - this.lastYaw) : 0.0F;
        this.lastYaw = yaw;
        this.hasLastYaw = true;
        // Client mobs move by interpolation, so the real motion is the position delta of this tick.
        Vec3d v = new Vec3d(dragon.getX() - dragon.prevX, dragon.getY() - dragon.prevY, dragon.getZ() - dragon.prevZ);
        double hSpeed = Math.sqrt(v.x * v.x + v.z * v.z);
        float rollTarget = dragon.isHovering() ? 0.0F : MathHelper.clamp(yawRate * 6.0F, -55.0F, 55.0F);
        this.roll += wrapDegrees(rollTarget - this.roll) * 0.12F;
        float flapTarget;
        if (dragon.isHovering() || v.y > 0.02D || hSpeed < 0.15D) flapTarget = 1.0F;
        else if (v.y < -0.12D) flapTarget = 0.0F;
        else flapTarget = 0.35F;
        this.flap += (flapTarget - this.flap) * 0.1F;
        float tuckTarget = v.y < -0.6D ? 0.8F : 0.0F;
        this.tuck += (tuckTarget - this.tuck) * 0.15F;
    }

    /**
     * Step for {@code flightCycle} (0..3, cycle length 60): wings beat faster when flapping hard and freeze while gliding.
     */
    public int cycleStep() {
        if (this.flap < 0.12F) return 0;
        if (this.flap < 0.45F) return 1;
        if (this.flap < 0.85F) return 2;
        return 3;
    }

    /**
     * Render-frame orientation for the local rider: slerp between ticks so the camera and the dragon stay smooth
     * through loops and rolls. Called by HiroFlightCamera before the camera is positioned.
     */
    public float[] renderEuler(float partialTicks, float keepYaw) {
        Quaternionf q = new Quaternionf(this.prevOrient).slerp(this.orient, partialTicks);
        float[] e = toEuler(q, keepYaw);
        this.renderYaw = e[0];
        this.renderPitch = e[1];
        this.renderRoll = e[2];
        this.renderValid = true;
        return e;
    }
}
