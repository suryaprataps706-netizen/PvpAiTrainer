package dev.pvpai.model;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

public class OpponentModel {
    private Location lastPos;
    private Vector smoothedVelocity = new Vector();
    private double strafeBias;
    private double jumpFrequency;
    private double shieldFrequency;
    private double avgEngageDist = 3.2;
    private int consecutiveHitsTakenByBot;
    private int ticksSinceOpponentShieldBroken = 200;

    public void observe(Player target, Location botLoc, double adaptationRate) {
        if (ticksSinceOpponentShieldBroken < 200) {
            ticksSinceOpponentShieldBroken++;
        }

        Location cur = target.getLocation();
        if (lastPos != null && lastPos.getWorld() != null && lastPos.getWorld().equals(cur.getWorld())) {
            Vector instantVel = cur.toVector().subtract(lastPos.toVector());
            if (instantVel.lengthSquared() < 4.0) {
                smoothedVelocity = smoothedVelocity.multiply(0.65).add(instantVel.multiply(0.35));
            } else {
                smoothedVelocity = new Vector();
            }

            Vector toBot = botLoc.toVector().subtract(cur.toVector()).setY(0);
            if (toBot.lengthSquared() > 0.01) {
                toBot.normalize();
                Vector right = new Vector(-toBot.getZ(), 0, toBot.getX());
                double lateral = instantVel.dot(right);
                strafeBias = strafeBias * (1.0 - 0.10 * adaptationRate) + lateral * (0.10 * adaptationRate);
            }
        }
        lastPos = cur.clone();

        double alpha = 0.05 * adaptationRate;
        jumpFrequency = jumpFrequency * (1.0 - alpha) + (target.getVelocity().getY() > 0.18 ? alpha : 0.0);
        shieldFrequency = shieldFrequency * (1.0 - alpha) + (target.isBlocking() ? alpha : 0.0);

        if (botLoc.getWorld() != null && botLoc.getWorld().equals(cur.getWorld())) {
            double dist = botLoc.distance(cur);
            if (dist < 6.0) {
                avgEngageDist = avgEngageDist * 0.96 + dist * 0.04;
            }
        }
    }

    public void resetRoundState() {
        lastPos = null;
        smoothedVelocity = new Vector();
        consecutiveHitsTakenByBot = 0;
        ticksSinceOpponentShieldBroken = 200;
    }

    public Vector getSmoothedVelocity() { return smoothedVelocity.clone(); }
    public double getStrafeBias() { return strafeBias; }
    public double getJumpFrequency() { return jumpFrequency; }
    public double getShieldFrequency() { return shieldFrequency; }
    public double getAvgEngageDist() { return avgEngageDist; }

    public void onBotHit() { consecutiveHitsTakenByBot++; }
    public void onBotLandedHit() { consecutiveHitsTakenByBot = 0; }
    public int getConsecutiveHitsTakenByBot() { return consecutiveHitsTakenByBot; }
    public void markOpponentShieldBroken() { ticksSinceOpponentShieldBroken = 0; }
    public boolean isOpponentShieldRecentlyBroken() { return ticksSinceOpponentShieldBroken < 95; }
}
