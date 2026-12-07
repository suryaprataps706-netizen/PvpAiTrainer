package dev.pvpai.combat;

import dev.pvpai.bridge.BotEntityBridge;
import dev.pvpai.core.PvpBot;
import dev.pvpai.human.HumanizationEngine;
import dev.pvpai.model.MovementStyle;
import dev.pvpai.model.OpponentModel;
import dev.pvpai.model.TierProfile;
import dev.pvpai.style.PlayerStyleProfile;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * Sword PvP AI: W-tapping, S-tapping, genuine descent-only critical hits,
 * adaptive strafing, i-frame discipline, combo escape, shield flashing,
 * axe shield-breaking punish windows, and Golden Apple healing.
 * Modulated by Tier (skill ceiling) + PlayerStyleProfile (combat tendencies).
 */
public class SwordPvpAi implements CombatModule {
    private int sprintResetTicks = 0;
    private int strafeDir = 1;
    private int strafeSwitchCooldown = 0;
    private int shieldBlockTicks = 0;
    private int comboEscapeTicks = 0;
    private int eatTimeoutTicks = 0;
    private boolean eatingGapple = false;
    private boolean useSTapNext = false;
    private boolean pendingCritJump = false;

    @Override
    public void reset() {
        sprintResetTicks = 0;
        strafeSwitchCooldown = 0;
        shieldBlockTicks = 0;
        comboEscapeTicks = 0;
        eatTimeoutTicks = 0;
        eatingGapple = false;
        useSTapNext = false;
        pendingCritJump = false;
    }

    @Override
    public void tick(PvpBot bot, Player target, long serverTick) {
        BotEntityBridge entity = bot.getBridge();
        HumanizationEngine human = bot.getHuman();
        TierProfile p = human.getDecisionProfile();
        PlayerStyleProfile style = human.getStyle();
        OpponentModel opp = bot.getOpponentModel();

        Location botLoc = entity.getLocation();
        Location targetLoc = target.getLocation();
        double dist = botLoc.distance(targetLoc);

        Vector aimPoint = target.getEyeLocation().toVector().add(new Vector(0, -0.25, 0));
        float[] rot = bot.getAim().updateTowardTarget(serverTick, entity.getEyeLocation(), aimPoint);
        entity.setRotation(rot[0], rot[1]);

        // 1. Golden Apple healing when hurt and safe (threshold driven by Player Style defensiveTendency)
        if (eatingGapple) {
            eatTimeoutTicks--;
            entity.selectMaterial(Material.GOLDEN_APPLE);
            entity.setUsingMainHand(true);
            entity.applyMovementInput(-0.65, strafeDir * 0.6, false, false);
            if (eatTimeoutTicks <= 0 || (!entity.isUsingItem() && eatTimeoutTicks < 30) || dist < 2.2) {
                eatingGapple = false;
                entity.setUsingMainHand(false);
            }
            return;
        }
        double eatHpThreshold = 8.5 + (style.getDefensiveTendency() * 5.0);
        if (entity.getHealth() <= eatHpThreshold
                && entity.hasMaterial(Material.GOLDEN_APPLE)
                && dist >= 4.0
                && !opp.isOpponentShieldRecentlyBroken()) {
            eatingGapple = true;
            eatTimeoutTicks = 35;
            entity.selectMaterial(Material.GOLDEN_APPLE);
            entity.setUsingMainHand(true);
            return;
        }

        if (human.checkHesitation()) {
            entity.applyMovementInput(0.15, 0.0, false, false);
            return;
        }

        // 2. Shield counter: swap to axe when opponent blocks (scaled by style.weaponSwitchEagerness)
        boolean enemyBlocking = target.isBlocking();
        boolean wantAxeBreak = enemyBlocking
                && (p.tier().rank >= 2 || style.getWeaponSwitchEagerness() > 0.75)
                && dist < 3.55
                && human.rng().nextDouble() < (0.45 + 0.55 * style.getWeaponSwitchEagerness());
        boolean holdingAxeForBreak = false;
        if (wantAxeBreak && entity.selectFirstMatching(m -> m.name().endsWith("_AXE"))) {
            holdingAxeForBreak = true;
        } else {
            entity.selectFirstMatching(m -> m.name().endsWith("_SWORD"));
        }

        // 3. Defensive shield flash when taking hits (scaled by style.defensiveTendency)
        if (shieldBlockTicks > 0) {
            shieldBlockTicks--;
            entity.setUsingOffhand(true);
        } else {
            entity.setUsingOffhand(false);
            int triggerHits = style.getDefensiveTendency() > 0.70 ? 1 : 2;
            if (opp.getConsecutiveHitsTakenByBot() >= triggerHits
                    && entity.hasOffhand(Material.SHIELD)
                    && dist < 3.4
                    && human.rng().nextDouble() < (p.strafeSkill() * 0.25 + style.getDefensiveTendency() * 0.30)) {
                shieldBlockTicks = 4 + human.rng().nextInt(5);
            }
        }

        // 4. Combo escape when combo-locked (threshold respects style.comboCommitment)
        int escapeHits = style.getComboCommitment() > 0.75 ? 4 : 3;
        if (opp.getConsecutiveHitsTakenByBot() >= escapeHits
                && comboEscapeTicks <= 0
                && human.rng().nextDouble() < p.strafeSkill()) {
            comboEscapeTicks = 6 + human.rng().nextInt(5);
            strafeDir = -strafeDir;
        }

        // 5. Adaptive strafe switching driven by Tier + Style strafeFrequency & strafeDirectionBias
        if (strafeSwitchCooldown > 0) {
            strafeSwitchCooldown--;
        } else {
            double switchChance = (0.06 + p.strafeSkill() * 0.14) * style.getStrafeFrequency();
            if (bot.getConfig().getMovementStyle() == MovementStyle.STRAFE_HEAVY) {
                switchChance *= 1.45;
            }
            if (human.rng().nextDouble() < switchChance) {
                if (human.rng().nextDouble() < p.adaptationRate() && Math.abs(opp.getStrafeBias()) > 0.03) {
                    strafeDir = opp.getStrafeBias() > 0 ? -1 : 1;
                } else {
                    double rightProb = 0.5 + (style.getStrafeDirectionBias() * 0.38);
                    strafeDir = human.rng().nextDouble() < rightProb ? 1 : -1;
                }
                int baseCd = Math.max(4, 18 - p.tier().rank);
                strafeSwitchCooldown = Math.max(3, (int) Math.round(baseCd / style.getStrafeFrequency()));
            }
        }

        double desiredDist = computeDesiredSpacing(bot, opp.isOpponentShieldRecentlyBroken());
        double forward;
        double strafe;
        boolean sprint = true;
        boolean jump = false;

        if (comboEscapeTicks > 0) {
            comboEscapeTicks--;
            forward = -0.85;
            strafe = strafeDir * 0.90;
            sprint = false;
        } else if (sprintResetTicks > 0) {
            sprintResetTicks--;
            forward = useSTapNext ? -0.55 : 0.0;
            sprint = false;
            strafe = strafeDir * (0.40 + 0.40 * p.strafeSkill());
        } else {
            if (dist > desiredDist + 0.35) {
                forward = 1.0;
                strafe = dist < 5.8 ? strafeDir * (0.35 + 0.45 * p.strafeSkill()) : 0.0;
            } else if (dist < desiredDist - 0.35) {
                forward = -0.50;
                sprint = false;
                strafe = strafeDir * 0.85;
            } else {
                forward = 0.65;
                strafe = strafeDir * (0.55 + 0.45 * p.strafeSkill());
            }
        }

        // 6. Genuine Minecraft critical hit timing: jump on ascent, HOLD swing, strike non-sprinting on descent
        if (entity.isOnGround()) {
            pendingCritJump = false;
            double critProb = (0.08 + p.sprintResetSkill() * 0.22) * (0.35 + 1.30 * style.getCritJumpBias());
            if (opp.isOpponentShieldRecentlyBroken()) critProb *= 1.6;
            boolean shouldCrit = !holdingAxeForBreak
                    && dist >= 2.15 && dist <= 3.35
                    && entity.getAttackCooldownProgress() >= 0.68f
                    && opp.getConsecutiveHitsTakenByBot() == 0
                    && human.rng().nextDouble() < critProb;
            if (shouldCrit) {
                jump = true;
                pendingCritJump = true;
            }
        }

        boolean descendingForCrit = !entity.isOnGround()
                && entity.getFallDistance() > 0.05f
                && entity.getVelocity().getY() < -0.05;
        boolean ascendingForCrit = pendingCritJump && !entity.isOnGround() && entity.getVelocity().getY() >= -0.04;

        // Vanilla MC cancels crits if sprinting when landing the hit
        if (descendingForCrit && pendingCritJump) {
            sprint = false;
        }

        entity.applyMovementInput(forward, strafe, sprint, jump);

        // Hold swing briefly while rising so the hit connects as a real 1.5x falling crit
        if (ascendingForCrit && p.tier().rank >= 3) {
            return;
        }

        double aimErr = bot.getAim().getAngularErrorDeg(entity.getEyeLocation(), aimPoint);
        double maxConeDeg = 13.5 + (1.0 - human.getAimProfile().predictionSkill()) * 10.5;
        float cdThreshold = human.getEffectiveAttackCooldownThreshold();
        boolean cooldownReady = entity.getAttackCooldownProgress() >= cdThreshold;
        boolean iframeOk = holdingAxeForBreak || human.shouldRespectInvulnerabilityFrames(target.getNoDamageTicks());

        if (dist <= 3.05 && cooldownReady && iframeOk && human.canClickNow(System.currentTimeMillis())) {
            bot.getStats().swings++;
            if (aimErr <= maxConeDeg && !human.rollIntentionalMiss()) {
                boolean hit = entity.attackEntity(target);
                if (hit) {
                    boolean realCrit = descendingForCrit && !sprint;
                    bot.getStats().recordHit(realCrit);
                    opp.onBotLandedHit();
                    if (holdingAxeForBreak && enemyBlocking) {
                        opp.markOpponentShieldBroken();
                    }

                    if (human.rng().nextDouble() < p.sprintResetSkill()) {
                        double sTapProb = style.getSTapRatio();
                        if (bot.getConfig().getMovementStyle() == MovementStyle.COMBO_FOCUSED) {
                            sTapProb = Math.min(0.95, sTapProb + 0.25);
                        }
                        useSTapNext = dist < 2.75 && human.rng().nextDouble() < sTapProb;
                        sprintResetTicks = useSTapNext ? 2 : 1;
                    }
                    pendingCritJump = false;
                }
            } else {
                entity.swingMainHand();
            }
        }
    }

    private double computeDesiredSpacing(PvpBot bot, boolean shieldBrokenPunish) {
        PlayerStyleProfile style = bot.getHuman().getStyle();
        double base = 2.82 + style.getSpacingBias();
        double agg = bot.getConfig().getAggression() + bot.getHuman().getPersonalAggressionBias();
        base -= (agg - 0.5) * 0.35;
        if (shieldBrokenPunish) base -= 0.25;
        if (bot.getConfig().getMovementStyle() == MovementStyle.PASSIVE) base += 0.35;
        if (bot.getConfig().getMovementStyle() == MovementStyle.AGGRESSIVE) base -= 0.20;
        if (bot.getHuman().rollMistake()) {
            base += (bot.getHuman().rng().nextDouble() - 0.5) * 0.75;
        }
        return Math.max(2.05, Math.min(3.45, base));
    }
}
