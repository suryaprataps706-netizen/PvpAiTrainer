package dev.pvpai.combat;

import dev.pvpai.bridge.BotEntityBridge;
import dev.pvpai.core.PvpBot;
import dev.pvpai.human.HumanizationEngine;
import dev.pvpai.model.OpponentModel;
import dev.pvpai.model.TierProfile;
import dev.pvpai.style.PlayerStyleProfile;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/**
 * Spear PvP AI (Minecraft 26.3 Spear mechanics):
 * - Spear Charge attacks (right-click hold while sprinting, releasing cleanly before fatigue)
 * - Jab attacks at mid-range spacing
 * - Lunge enchantment dash + Lunge-to-Sword/Jab combo chains
 * - Lateral dodging against incoming lunges/charges
 * Driven by Tier (skill ceiling) + PlayerStyleProfile (combat tendencies).
 */
public class SpearPvpAi implements CombatModule {
    private static final NamespacedKey LUNGE_KEY = NamespacedKey.minecraft("lunge");
    private int lungeCooldownTicks = 0;
    private int chargeCooldownTicks = 0;
    private int chargingTicks = 0;
    private int maxChargeTicks = 18;
    private int postLungeComboTicks = 0;
    private int dodgeTicks = 0;
    private int dodgeDir = 1;

    @Override
    public void reset() {
        lungeCooldownTicks = 0;
        chargeCooldownTicks = 0;
        chargingTicks = 0;
        postLungeComboTicks = 0;
        dodgeTicks = 0;
    }

    @Override
    public void tick(PvpBot bot, Player target, long serverTick) {
        BotEntityBridge entity = bot.getBridge();
        HumanizationEngine human = bot.getHuman();
        TierProfile p = human.getDecisionProfile();
        PlayerStyleProfile style = human.getStyle();
        OpponentModel opp = bot.getOpponentModel();

        if (lungeCooldownTicks > 0) lungeCooldownTicks--;
        if (chargeCooldownTicks > 0) chargeCooldownTicks--;
        if (postLungeComboTicks > 0) postLungeComboTicks--;

        Location botLoc = entity.getLocation();
        Location targetLoc = target.getLocation();
        double dist = botLoc.distance(targetLoc);

        Vector leadPos = target.getEyeLocation().toVector()
                .add(opp.getSmoothedVelocity().multiply(2.5 * p.predictionSkill()))
                .add(new Vector(0, -0.35, 0));
        float[] rot = bot.getAim().updateTowardTarget(serverTick, entity.getEyeLocation(), leadPos);
        entity.setRotation(rot[0], rot[1]);

        Vector toBot = botLoc.toVector().subtract(targetLoc.toVector()).setY(0);
        double closingSpeed = toBot.lengthSquared() > 0.01
                ? opp.getSmoothedVelocity().dot(toBot.clone().normalize())
                : 0.0;

        // 1. Active Spear Charge state (hold right-click while closing, release before tired/disengaged)
        if (chargingTicks > 0) {
            chargingTicks++;
            entity.selectFirstMatching(m -> m.name().endsWith("_SPEAR"));
            entity.setUsingMainHand(true);
            entity.applyMovementInput(1.0, human.getPersonalStrafeBias() * 0.20, true, false);

            boolean reachedTarget = dist <= 3.6 && bot.getAim().getAngularErrorDeg(entity.getEyeLocation(), leadPos) < 16.0;
            if (reachedTarget || chargingTicks >= maxChargeTicks || dist > 8.5) {
                entity.releaseUsingMainHand();
                chargingTicks = 0;
                chargeCooldownTicks = Math.max(24, 48 - p.tier().rank * 2);
                if (reachedTarget) {
                    bot.getStats().spearCharges++;
                    postLungeComboTicks = 12;
                }
            }
            return;
        }

        // 2. Lateral dodge against incoming Spear Lunge or fast charge
        if (closingSpeed > 0.40 && dist < 5.8 && dodgeTicks <= 0
                && human.rng().nextDouble() < (p.spearLungeSkill() * (0.7 + 0.5 * style.getDefensiveTendency()))) {
            dodgeTicks = 6;
            dodgeDir = opp.getStrafeBias() >= 0 ? -1 : 1;
        }
        if (dodgeTicks > 0) {
            dodgeTicks--;
            entity.applyMovementInput(-0.20, dodgeDir * 1.0, true, false);
            return;
        }

        // 3. Weapon switch: Spear -> Sword on close range or post-lunge combo follow-up
        double closeSwapDist = 2.05 + (style.getWeaponSwitchEagerness() * 0.55);
        boolean comboSwap = (dist < closeSwapDist || (postLungeComboTicks > 0 && dist < 3.05))
                && (p.spearLungeSkill() > 0.40 || style.getWeaponSwitchEagerness() > 0.70);
        if (comboSwap && entity.selectFirstMatching(m -> m.name().endsWith("_SWORD"))) {
            double fwd = postLungeComboTicks > 0 ? 0.55 : -0.35;
            entity.applyMovementInput(fwd, dodgeDir * 0.85, postLungeComboTicks > 0, false);
            if (dist <= 3.05
                    && entity.getAttackCooldownProgress() >= human.getEffectiveAttackCooldownThreshold()
                    && human.shouldRespectInvulnerabilityFrames(target.getNoDamageTicks())
                    && human.canClickNow(System.currentTimeMillis())) {
                bot.getStats().swings++;
                if (bot.getAim().getAngularErrorDeg(entity.getEyeLocation(), leadPos) < 16.0 && !human.rollIntentionalMiss()) {
                    if (entity.attackEntity(target)) {
                        bot.getStats().recordHit(false);
                        opp.onBotLandedHit();
                    }
                } else {
                    entity.swingMainHand();
                }
            }
            return;
        }

        // 4. Select Spear (dynamic *_SPEAR material resolution for Paper 26.3)
        entity.selectFirstMatching(m -> m.name().endsWith("_SPEAR"));
        ItemStack held = entity.getMainHandItem();
        int lungeLevel = getLungeLevel(held);

        boolean safePath = isTerrainSafeAhead(botLoc, targetLoc);
        boolean aimAligned = bot.getAim().getAngularErrorDeg(entity.getEyeLocation(), leadPos) < 13.0;

        // 5. Initiate Spear Charge attack on mid-long closing approach
        if (chargeCooldownTicks == 0
                && dist >= 4.2 && dist <= 7.2
                && safePath
                && aimAligned
                && human.rng().nextDouble() < (0.14 + 0.30 * p.spearLungeSkill() * style.getComboCommitment())) {
            chargingTicks = 1;
            maxChargeTicks = 14 + human.rng().nextInt(9);
            entity.setUsingMainHand(true);
            entity.applyMovementInput(1.0, 0.0, true, false);
            return;
        }

        // 6. Situational Lunge dash + combo initiation
        boolean opponentRetreating = closingSpeed < -0.10;
        boolean opponentRecovering = target.getNoDamageTicks() <= 2
                && dist >= 3.5 && dist <= (4.6 + lungeLevel * 0.7);
        boolean smartLunge = lungeLevel > 0
                && lungeCooldownTicks == 0
                && safePath
                && aimAligned
                && (opponentRetreating || opponentRecovering)
                && entity.getFoodLevel() > 8;

        boolean lungeCommit = smartLunge
                && human.rng().nextDouble() < (0.30 + 0.60 * p.spearLungeSkill()) * (0.75 + 0.50 * style.getComboCommitment());
        if (!smartLunge && lungeLevel > 0 && lungeCooldownTicks == 0 && dist < 6.0 && human.rollMistake()) {
            lungeCommit = p.tier().rank <= 3;
        }

        if (lungeCommit) {
            entity.applyMovementInput(1.0, 0.0, true, false);
            entity.useMainHandOnce();
            bot.getStats().spearLunges++;
            lungeCooldownTicks = Math.max(16, 36 - p.tier().rank * 2);
            postLungeComboTicks = 14;
            return;
        }

        // 7. Mid-range Spear spacing & Jab attacks
        double idealMin = 2.85 + style.getSpacingBias() * 0.6;
        double idealMax = 3.95 + style.getSpacingBias() * 0.6;
        double forward = dist > idealMax ? 1.0 : (dist < idealMin ? -0.60 : 0.20);
        double strafe = human.getPersonalStrafeBias() * (0.45 + 0.45 * p.strafeSkill()) * Math.min(1.2, style.getStrafeFrequency());
        entity.applyMovementInput(forward, strafe, dist > idealMax - 0.2, false);

        if (dist <= 4.15
                && entity.getAttackCooldownProgress() >= human.getEffectiveAttackCooldownThreshold()
                && human.shouldRespectInvulnerabilityFrames(target.getNoDamageTicks())
                && human.canClickNow(System.currentTimeMillis())) {
            bot.getStats().swings++;
            if (bot.getAim().getAngularErrorDeg(entity.getEyeLocation(), leadPos) < 14.0 && !human.rollIntentionalMiss()) {
                if (entity.attackEntity(target)) {
                    bot.getStats().recordHit(!entity.isOnGround() && entity.getVelocity().getY() < -0.08);
                    opp.onBotLandedHit();
                }
            } else {
                entity.swingMainHand();
            }
        }
    }

    private int getLungeLevel(ItemStack item) {
        if (item == null || item.getType().isAir()) return 0;
        Enchantment lunge = RegistryAccess.registryAccess()
                .getRegistry(RegistryKey.ENCHANTMENT)
                .get(LUNGE_KEY);
        return lunge != null ? item.getEnchantmentLevel(lunge) : 0;
    }

    private boolean isTerrainSafeAhead(Location botLoc, Location targetLoc) {
        Vector step = targetLoc.toVector().subtract(botLoc.toVector()).setY(0);
        if (step.lengthSquared() < 0.01) return false;
        step.normalize().multiply(2.5);
        Location ahead = botLoc.clone().add(step);
        for (int y = 0; y >= -3; y--) {
            Material m = ahead.clone().add(0, y, 0).getBlock().getType();
            if (m.name().contains("LAVA")) return false;
            if (m.isSolid()) return true;
        }
        return false;
    }
}
