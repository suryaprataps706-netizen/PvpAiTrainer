package dev.pvpai.model;

import java.util.EnumMap;
import java.util.Map;

/**
 * Behavioral parameters per tier (LT5 through HT1).
 * Controls overall skill ceiling without any stat hacks (no health/damage/speed cheats).
 */
public record TierProfile(
        Tier tier,
        int reactionMinMs,
        int reactionMaxMs,
        double maxYawSpeedDegPerTick,
        double maxPitchSpeedDegPerTick,
        double aimAcceleration,
        double dampingRatio,
        double overshootFactor,
        double undertrackChance,
        double aimJitterDeg,
        double predictionSkill,
        double missHitChance,
        double cpsMean,
        double cpsStdDev,
        double sprintResetSkill,
        double strafeSkill,
        double crystalSkill,
        int totemSwapDelayTicks,
        double spearLungeSkill,
        double maceSkill,
        double mistakeChance,
        double adaptationRate
) {
    private static final Map<Tier, TierProfile> PROFILES = new EnumMap<>(Tier.class);

    static {
        //                      Tier      rMin rMax yawSp pitSp  acc   zeta  over  under  jit   pred  miss   cps  std  wTap  strf  crys tot spear  mace  mist   adapt
        put(new TierProfile(Tier.LT5, 340, 480,  7.5,  5.5, 0.14, 0.62, 0.34, 0.30, 3.00, 0.12, 0.240,  5.2, 1.40, 0.10, 0.15, 0.15, 11, 0.15, 0.12, 0.320, 0.05));
        put(new TierProfile(Tier.HT5, 290, 410,  9.5,  7.0, 0.18, 0.66, 0.28, 0.24, 2.35, 0.22, 0.190,  6.2, 1.30, 0.22, 0.25, 0.25,  9, 0.25, 0.22, 0.260, 0.10));
        put(new TierProfile(Tier.LT4, 250, 350, 12.0,  8.5, 0.22, 0.70, 0.22, 0.19, 1.85, 0.34, 0.150,  7.2, 1.20, 0.36, 0.38, 0.38,  7, 0.36, 0.34, 0.200, 0.18));
        put(new TierProfile(Tier.HT4, 220, 310, 14.5, 10.0, 0.27, 0.74, 0.18, 0.15, 1.48, 0.45, 0.120,  8.0, 1.10, 0.48, 0.48, 0.48,  6, 0.48, 0.45, 0.160, 0.26));
        put(new TierProfile(Tier.LT3, 190, 265, 17.5, 12.0, 0.32, 0.78, 0.14, 0.11, 1.12, 0.57, 0.090,  9.0, 1.00, 0.62, 0.60, 0.60,  5, 0.60, 0.58, 0.120, 0.38));
        put(new TierProfile(Tier.HT3, 165, 230, 20.5, 14.0, 0.38, 0.82, 0.11, 0.08, 0.86, 0.68, 0.070,  9.8, 0.90, 0.72, 0.70, 0.70,  4, 0.70, 0.68, 0.090, 0.48));
        put(new TierProfile(Tier.LT2, 145, 200, 24.0, 16.5, 0.44, 0.86, 0.08, 0.06, 0.64, 0.77, 0.050, 10.8, 0.80, 0.81, 0.80, 0.80,  3, 0.80, 0.78, 0.065, 0.62));
        put(new TierProfile(Tier.HT2, 128, 178, 27.0, 18.5, 0.50, 0.90, 0.06, 0.045,0.48, 0.84, 0.038, 11.6, 0.70, 0.88, 0.87, 0.87,  2, 0.87, 0.86, 0.048, 0.74));
        put(new TierProfile(Tier.LT1, 112, 155, 30.5, 21.0, 0.56, 0.94, 0.045,0.030,0.35, 0.90, 0.025, 12.4, 0.60, 0.93, 0.93, 0.92,  2, 0.92, 0.92, 0.032, 0.85));
        put(new TierProfile(Tier.HT1, 100, 140, 34.0, 23.5, 0.62, 0.97, 0.035,0.020,0.26, 0.94, 0.018, 13.2, 0.55, 0.96, 0.96, 0.96,  1, 0.96, 0.96, 0.022, 0.94));
    }

    private static void put(TierProfile profile) { PROFILES.put(profile.tier(), profile); }
    public static TierProfile of(Tier tier) { return PROFILES.get(tier); }
}
