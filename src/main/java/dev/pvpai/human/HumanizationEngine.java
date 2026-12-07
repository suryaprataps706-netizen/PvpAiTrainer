package dev.pvpai.human;

import dev.pvpai.model.BotConfig;
import dev.pvpai.model.TierProfile;
import dev.pvpai.style.PlayerStyleProfile;

import java.util.Random;

/**
 * Combines Tier (overall skill ceiling) with PlayerStyleProfile (combat tendencies)
 * plus per-bot human variance. Never cheats with stat inflation.
 */
public class HumanizationEngine {
    private final Random rng;
    private final TierProfile decisionProfile;
    private final TierProfile aimProfile;
    private final PlayerStyleProfile style;
    private final double baseReactionTimeMs;
    private final double personalCpsBias;
    private final double personalStrafeBias;
    private final double personalMistakeScale;
    private final double personalAggressionBias;

    private int cachedReactionTicks;
    private int reactionRefreshCountdown = 0;
    private int hesitationTicks = 0;
    private long nextAllowedClickMs = 0L;

    public HumanizationEngine(BotConfig config, PlayerStyleProfile style, long seed) {
        this.rng = new Random(seed);
        this.decisionProfile = TierProfile.of(config.getTier());
        this.aimProfile = TierProfile.of(config.getAimQuality());
        this.style = style != null ? style : new PlayerStyleProfile("default", "Default Balanced", "DEFAULT", "");

        double rawReaction = decisionProfile.reactionMinMs()
                + rng.nextDouble() * (decisionProfile.reactionMaxMs() - decisionProfile.reactionMinMs());
        // Style reaction bias modulates within realistic human floor (never below 90ms)
        this.baseReactionTimeMs = Math.max(90.0,
                rawReaction * config.getReactionMultiplier() * this.style.getReactionBias());
        this.cachedReactionTicks = Math.max(1, (int) Math.round(this.baseReactionTimeMs / 50.0));
        this.personalCpsBias = (1.0 + (rng.nextGaussian() * 0.07)) * this.style.getCpsMultiplier();

        // Style strafe direction bias determines preferred strafe side probabilistically
        double rightProb = 0.5 + (this.style.getStrafeDirectionBias() * 0.40);
        this.personalStrafeBias = rng.nextDouble() < rightProb ? 1.0 : -1.0;

        this.personalMistakeScale = 0.85 + rng.nextDouble() * 0.30;
        this.personalAggressionBias = (rng.nextDouble() - 0.5) * 0.12 + this.style.getAggressionOffset();
    }

    public int getReactionDelayTicks() {
        if (reactionRefreshCountdown <= 0) {
            double jitter = rng.nextGaussian() * 18.0;
            double ms = Math.max(85.0, baseReactionTimeMs + jitter);
            cachedReactionTicks = Math.max(1, Math.min(18, (int) Math.round(ms / 50.0)));
            reactionRefreshCountdown = 14 + rng.nextInt(18);
        } else {
            reactionRefreshCountdown--;
        }
        return cachedReactionTicks;
    }

    public boolean canClickNow(long nowMs) {
        if (nowMs < nextAllowedClickMs) return false;
        double cps = Math.max(2.5,
                (decisionProfile.cpsMean() + rng.nextGaussian() * decisionProfile.cpsStdDev()) * personalCpsBias);
        long intervalMs = (long) (1000.0 / cps);
        intervalMs += (long) (rng.nextGaussian() * 14.0);
        nextAllowedClickMs = nowMs + Math.max(55L, intervalMs);
        return true;
    }

    public float getEffectiveAttackCooldownThreshold() {
        double skill = decisionProfile.sprintResetSkill();
        float base = (float) (0.78 + 0.16 * skill);
        if (rollMistake()) {
            base -= (float) (0.12 + rng.nextDouble() * 0.14);
        }
        return Math.max(0.55f, Math.min(0.96f, base));
    }

    public boolean shouldRespectInvulnerabilityFrames(int targetNoDamageTicks) {
        if (targetNoDamageTicks <= 10) return true;
        return rng.nextDouble() > (0.15 + 0.80 * decisionProfile.sprintResetSkill());
    }

    public int computeEffectiveTotemDelayTicks() {
        int tierBase = decisionProfile.totemSwapDelayTicks();
        // Style totemPriority (0.20..1.00) nudges delay without overriding Tier ceiling
        double scale = 1.35 - (0.55 * style.getTotemPriority());
        int adjusted = Math.max(1, (int) Math.round(tierBase * scale));
        if (rollMistake()) adjusted += 2 + rng.nextInt(3);
        return adjusted;
    }

    public boolean rollMistake() {
        return rng.nextDouble() < (decisionProfile.mistakeChance() * personalMistakeScale);
    }

    public boolean rollIntentionalMiss() {
        return rng.nextDouble() < aimProfile.missHitChance();
    }

    public boolean checkHesitation() {
        if (hesitationTicks > 0) {
            hesitationTicks--;
            return true;
        }
        if (rng.nextDouble() < decisionProfile.mistakeChance() * 0.14) {
            hesitationTicks = 2 + rng.nextInt(4);
            return true;
        }
        return false;
    }

    public TierProfile getDecisionProfile() { return decisionProfile; }
    public TierProfile getAimProfile() { return aimProfile; }
    public PlayerStyleProfile getStyle() { return style; }
    public double getPersonalStrafeBias() { return personalStrafeBias; }
    public double getPersonalAggressionBias() { return personalAggressionBias; }
    public Random rng() { return rng; }
}
