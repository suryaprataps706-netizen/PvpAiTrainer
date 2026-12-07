package dev.pvpai.combat;

import dev.pvpai.bridge.BotEntityBridge;
import dev.pvpai.core.PvpBot;
import dev.pvpai.human.HumanizationEngine;
import dev.pvpai.model.OpponentModel;
import dev.pvpai.model.TierProfile;
import dev.pvpai.style.PlayerStyleProfile;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * Mace PvP AI:
 * - Authentic straight-down Wind Charge vertical launch (pitch >= 82 deg)
 * - Real BotServerPlayer fall-distance smash calculation & airborne target prediction
 * - Wind Burst bounce chain-smash tracking
 * - Shield-break Axe swap against blocking targets during descent
 * - Incoming enemy Mace smash dodging & defensive shielding
 */
public class MacePvpAi implements CombatModule {
    private int windChargeCooldown = 0;
    private boolean aimingDownForLaunch = false;
    private int launchPrepTicks = 0;

    @Override
    public void reset() {
        windChargeCooldown = 0;
        aimingDownForLaunch = false;
        launchPrepTicks = 0;
    }

    @Override
    public void tick(PvpBot bot, Player target, long serverTick) {
        BotEntityBridge entity = bot.getBridge();
        HumanizationEngine human = bot.getHuman();
        TierProfile p = human.getDecisionProfile();
        PlayerStyleProfile style = human.getStyle();
        OpponentModel opp = bot.getOpponentModel();

        if (windChargeCooldown > 0) windChargeCooldown--;

        Location botLoc = entity.getLocation();
        Location targetLoc = target.getLocation();
        double dist = botLoc.distance(targetLoc);

        // 1. Dodge incoming enemy Mace smash
        boolean enemySmashing = !target.isOnGround()
                && target.getVelocity().getY() < -0.32
                && target.getInventory().getItemInMainHand().getType() == Material.MACE
                && dist < 6.8;

        double dodgeChance = (0.25 + 0.65 * p.maceSkill()) * (0.75 + 0.50 * style.getDefensiveTendency());
        if (enemySmashing && human.rng().nextDouble() < dodgeChance) {
            float[] rot = bot.getAim().stepCameraToward(entity.getEyeLocation(), target.getEyeLocation().toVector());
            entity.setRotation(rot[0], rot[1]);
            entity.applyMovementInput(-0.70, human.getPersonalStrafeBias() * 1.0, true, false);
            if (entity.hasOffhand(Material.SHIELD)) entity.setUsingOffhand(true);
            return;
        }
        entity.setUsingOffhand(false);

        // 2. Airborne smash & Wind Burst re-bounce tracking phase
        boolean airborne = !entity.isOnGround();
        double fallDist = entity.getFallDistance();

        if (airborne && (entity.getVelocity().getY() < 0.08 || entity.getVelocity().getY() > 0.32)) {
            double dy = Math.max(0.5, botLoc.getY() - targetLoc.getY());
            double timeToLandTicks = Math.max(1.0, Math.min(12.0, dy / 0.45));
            Vector predicted = target.getEyeLocation().toVector()
                    .add(opp.getSmoothedVelocity().multiply(timeToLandTicks * p.predictionSkill()));

            float[] rot = bot.getAim().stepCameraToward(entity.getEyeLocation(), predicted);
            entity.setRotation(rot[0], rot[1]);

            // Air-strafe directly toward predicted landing point
            entity.applyMovementInput(1.0, human.getPersonalStrafeBias() * 0.20, true, false);

            double requiredFall = 1.55 + (1.0 - p.maceSkill()) * 1.15;
            if (fallDist >= requiredFall && entity.getVelocity().getY() < -0.08) {
                // High tiers with eager weapon-switch swap to Axe if opponent shields the smash
                boolean breakShield = target.isBlocking()
                        && p.tier().rank >= 5
                        && style.getWeaponSwitchEagerness() >= 0.65
                        && entity.selectFirstMatching(m -> m.name().endsWith("_AXE"));
                if (!breakShield) {
                    entity.selectMaterial(Material.MACE);
                }

                double aimErr = bot.getAim().getAngularErrorDeg(entity.getEyeLocation(), predicted);
                if (dist <= 3.40 && aimErr < 18.0 && human.canClickNow(System.currentTimeMillis())) {
                    bot.getStats().swings++;
                    if (!human.rollIntentionalMiss() && entity.attackEntity(target)) {
                        bot.getStats().recordHit(!breakShield);
                        if (!breakShield) bot.getStats().maceSmashes++;
                        else opp.markOpponentShieldBroken();
                        opp.onBotLandedHit();

                        if (p.maceSkill() > 0.65 && style.getWeaponSwitchEagerness() > 0.55
                                && entity.hasMaterial(Material.WIND_CHARGE)) {
                            entity.selectMaterial(Material.WIND_CHARGE);
                        }
                    } else {
                        entity.swingMainHand();
                    }
                }
            }
            return;
        }

        // 3. Straight-down Wind Charge jump-launch sequence
        if (aimingDownForLaunch) {
            Vector straightDown = botLoc.toVector().add(new Vector(0, -3.5, 0));
            float[] rot = bot.getAim().stepCameraToward(entity.getEyeLocation(), straightDown);
            entity.setRotation(rot[0], rot[1]);
            entity.selectMaterial(Material.WIND_CHARGE);
            launchPrepTicks--;

            if (rot[1] >= 82.0f || launchPrepTicks <= 0) {
                entity.setRotation(rot[0], Math.max(83.0f, rot[1]));
                entity.applyMovementInput(0.70, 0.0, true, true);
                entity.useMainHandOnce();
                aimingDownForLaunch = false;
                windChargeCooldown = Math.max(18, 42 - p.tier().rank * 2);
            }
            return;
        }

        double launchProb = (0.14 + 0.52 * p.maceSkill()) * (1.0 + style.getAggressionOffset());
        boolean shouldLaunch = entity.isOnGround()
                && windChargeCooldown == 0
                && entity.hasMaterial(Material.WIND_CHARGE)
                && entity.hasMaterial(Material.MACE)
                && dist >= 2.0 && dist <= 7.2
                && human.rng().nextDouble() < launchProb;

        if (shouldLaunch) {
            aimingDownForLaunch = true;
            launchPrepTicks = Math.max(2, 6 - p.tier().rank / 2);
            return;
        }

        // 4. Neutral ground trades
        Vector aimPoint = target.getEyeLocation().toVector().add(new Vector(0, -0.3, 0));
        float[] rot = bot.getAim().updateTowardTarget(serverTick, entity.getEyeLocation(), aimPoint);
        entity.setRotation(rot[0], rot[1]);

        if (!entity.selectFirstMatching(m -> m.name().endsWith("_SWORD"))) {
            entity.selectMaterial(Material.MACE);
        }
        double spacing = 3.0 + style.getSpacingBias();
        entity.applyMovementInput(dist > spacing ? 0.90 : 0.25,
                human.getPersonalStrafeBias() * 0.75, dist > spacing + 0.2, false);

        if (dist <= 3.05
                && entity.getAttackCooldownProgress() >= human.getEffectiveAttackCooldownThreshold()
                && human.shouldRespectInvulnerabilityFrames(target.getNoDamageTicks())
                && human.canClickNow(System.currentTimeMillis())) {
            bot.getStats().swings++;
            if (bot.getAim().getAngularErrorDeg(entity.getEyeLocation(), aimPoint) < 15.0 && !human.rollIntentionalMiss()) {
                if (entity.attackEntity(target)) {
                    bot.getStats().recordHit(false);
                    opp.onBotLandedHit();
                }
            } else {
                entity.swingMainHand();
            }
        }
    }
}
