package dev.pvpai.human;

import dev.pvpai.model.TierProfile;
import dev.pvpai.style.PlayerStyleProfile;
import org.bukkit.Location;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Random;

/**
 * Imperfect human mouse movement driven by Tier skill ceiling + Player Style aim smoothness.
 * Verified discrete semi-implicit Euler spring-damper guarantees zero instant snapping.
 */
public class HumanAimController {
    private record TimedTarget(long tick, Vector pos, Vector vel) {}

    private final HumanizationEngine human;
    private final Deque<TimedTarget> perceptionQueue = new ArrayDeque<>();

    private float currentYaw;
    private float currentPitch;
    private double yawVelocity;
    private double pitchVelocity;
    private double driftYaw;
    private double driftPitch;
    private int undertrackTicks;
    private Vector lastGoalPoint;

    public HumanAimController(HumanizationEngine human, float initialYaw, float initialPitch) {
        this.human = human;
        this.currentYaw = wrapDegrees(initialYaw);
        this.currentPitch = (float) clamp(initialPitch, -89.5, 89.5);
    }

    public void resetOrientation(float yaw, float pitch) {
        this.currentYaw = wrapDegrees(yaw);
        this.currentPitch = (float) clamp(pitch, -89.5, 89.5);
        this.yawVelocity = 0.0;
        this.pitchVelocity = 0.0;
        this.driftYaw = 0.0;
        this.driftPitch = 0.0;
        this.undertrackTicks = 0;
        this.lastGoalPoint = null;
        this.perceptionQueue.clear();
    }

    public void recordTargetSample(long serverTick, Vector eyeOrCenterPos, Vector targetVelocity) {
        perceptionQueue.addLast(new TimedTarget(serverTick, eyeOrCenterPos.clone(), targetVelocity.clone()));
        while (perceptionQueue.size() > 30) perceptionQueue.removeFirst();
    }

    public float[] updateTowardTarget(long serverTick, Location botEyeLoc, Vector fallbackPoint) {
        TierProfile aim = human.getAimProfile();
        Random rng = human.rng();

        int delay = human.getReactionDelayTicks();
        TimedTarget perceived = null;
        for (TimedTarget sample : perceptionQueue) {
            if (serverTick - sample.tick() >= delay) perceived = sample;
        }

        Vector aimPoint;
        if (perceived != null) {
            double leadTicks = delay * aim.predictionSkill() * (0.80 + rng.nextDouble() * 0.40);
            double errorScale = 1.0 - aim.predictionSkill();
            Vector leadError = new Vector(
                    rng.nextGaussian() * errorScale * 0.26,
                    rng.nextGaussian() * errorScale * 0.16,
                    rng.nextGaussian() * errorScale * 0.26
            );
            aimPoint = perceived.pos().clone()
                    .add(perceived.vel().clone().multiply(leadTicks))
                    .add(leadError);
        } else {
            aimPoint = fallbackPoint.clone();
        }

        return stepCameraToward(botEyeLoc, aimPoint);
    }

    public float[] stepCameraToward(Location botEyeLoc, Vector worldPoint) {
        TierProfile aim = human.getAimProfile();
        PlayerStyleProfile style = human.getStyle();
        Random rng = human.rng();

        // Style smoothness (0.20 = flicky/snappy, 1.00 = ultra-smooth tracking)
        double smoothNorm = (style.getAimSmoothness() - 0.55); // -0.35 .. +0.45

        Vector delta = worldPoint.clone().subtract(botEyeLoc.toVector());
        double horiz = Math.sqrt(delta.getX() * delta.getX() + delta.getZ() * delta.getZ());
        float desiredYaw = (float) Math.toDegrees(Math.atan2(-delta.getX(), delta.getZ()));
        float desiredPitch = (float) Math.toDegrees(-Math.atan2(delta.getY(), Math.max(0.0001, horiz)));

        if (lastGoalPoint != null && lastGoalPoint.distanceSquared(worldPoint) > 3.5) {
            double switchYaw = wrapDegrees(desiredYaw - currentYaw);
            double switchPitch = desiredPitch - currentPitch;
            if (Math.hypot(switchYaw, switchPitch) > 22.0) {
                double flickScale = Math.max(0.04, aim.overshootFactor() * (1.0 - smoothNorm * 0.65));
                double flickBias = flickScale * 0.22;
                yawVelocity += clamp(switchYaw * flickBias, -aim.maxYawSpeedDegPerTick() * 0.5, aim.maxYawSpeedDegPerTick() * 0.5);
                pitchVelocity += clamp(switchPitch * flickBias * 0.7, -aim.maxPitchSpeedDegPerTick() * 0.4, aim.maxPitchSpeedDegPerTick() * 0.4);
            }
        }
        lastGoalPoint = worldPoint.clone();

        if (undertrackTicks <= 0 && rng.nextDouble() < aim.undertrackChance() * 0.12) {
            undertrackTicks = 2 + rng.nextInt(4);
        }
        double trackingGain = 1.0;
        if (undertrackTicks > 0) {
            undertrackTicks--;
            trackingGain = 0.45;
        }

        double jitterScale = 1.0 - smoothNorm * 0.45;
        driftYaw = driftYaw * 0.80 + rng.nextGaussian() * (aim.aimJitterDeg() * jitterScale) * 0.30;
        driftPitch = driftPitch * 0.80 + rng.nextGaussian() * (aim.aimJitterDeg() * jitterScale * 0.65) * 0.30;

        double yawErr = wrapDegrees(desiredYaw - currentYaw) + driftYaw;
        double pitchErr = (desiredPitch - currentPitch) + driftPitch;

        // Verified discrete spring-damper modulated safely by style smoothness
        double baseK = clamp(aim.aimAcceleration() * (1.0 - smoothNorm * 0.22), 0.10, 0.72);
        double k = baseK * trackingGain;
        double zeta = clamp(aim.dampingRatio() + smoothNorm * 0.14, 0.55, 0.99);
        double cCrit = 2.0 * Math.sqrt(Math.max(0.01, baseK)) - baseK;
        double c = clamp(zeta * cCrit, 0.15, 0.96);

        yawVelocity = (1.0 - c) * yawVelocity + k * yawErr;
        pitchVelocity = (1.0 - c) * pitchVelocity + k * pitchErr;

        yawVelocity = clamp(yawVelocity, -aim.maxYawSpeedDegPerTick(), aim.maxYawSpeedDegPerTick());
        pitchVelocity = clamp(pitchVelocity, -aim.maxPitchSpeedDegPerTick(), aim.maxPitchSpeedDegPerTick());

        currentYaw = wrapDegrees((float) (currentYaw + yawVelocity));
        currentPitch = (float) clamp(currentPitch + pitchVelocity, -89.5, 89.5);

        return new float[]{currentYaw, currentPitch};
    }

    public double getAngularErrorDeg(Location botEyeLoc, Vector targetPoint) {
        Vector delta = targetPoint.clone().subtract(botEyeLoc.toVector());
        double horiz = Math.sqrt(delta.getX() * delta.getX() + delta.getZ() * delta.getZ());
        float desiredYaw = (float) Math.toDegrees(Math.atan2(-delta.getX(), delta.getZ()));
        float desiredPitch = (float) Math.toDegrees(-Math.atan2(delta.getY(), Math.max(0.0001, horiz)));
        double dy = wrapDegrees(desiredYaw - currentYaw);
        double dp = desiredPitch - currentPitch;
        return Math.hypot(dy, dp);
    }

    public float getYaw() { return currentYaw; }
    public float getPitch() { return currentPitch; }

    private static float wrapDegrees(float deg) {
        float d = deg % 360.0f;
        if (d >= 180.0f) d -= 360.0f;
        if (d < -180.0f) d += 360.0f;
        return d;
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
