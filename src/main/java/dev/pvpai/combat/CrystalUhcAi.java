package dev.pvpai.combat;

import dev.pvpai.bridge.BotEntityBridge;
import dev.pvpai.core.PvpBot;
import dev.pvpai.human.HumanizationEngine;
import dev.pvpai.model.TierProfile;
import dev.pvpai.style.PlayerStyleProfile;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.RespawnAnchor;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * Crystal UHC AI:
 * - Obsidian + End Crystal placement & detonation with real ray-traced blast exposure
 * - Hit-crystalling (melee knock-up into crystal pop)
 * - Respawn Anchor + Glowstone placement, charging, and safe non-glowstone detonation
 * - Reaction-delayed offhand Totem swapping & double-handing backup totems
 * - Counter-crystalling, Golden Apple healing, and ballistic Ender Pearls
 * Driven by Tier (execution speed/precision) + PlayerStyleProfile (crystal/anchor/totem/defensive tendencies).
 */
public class CrystalUhcAi implements CombatModule {
    private int totemDelayCounter = -1;
    private int actionCooldown = 0;
    private int eatTimeoutTicks = 0;
    private boolean eatingGapple = false;
    private int pearlCooldown = 0;
    private int hitCrystalWindowTicks = 0;

    @Override
    public void reset() {
        totemDelayCounter = -1;
        actionCooldown = 0;
        eatTimeoutTicks = 0;
        eatingGapple = false;
        pearlCooldown = 0;
        hitCrystalWindowTicks = 0;
    }

    @Override
    public void tick(PvpBot bot, Player target, long serverTick) {
        BotEntityBridge entity = bot.getBridge();
        HumanizationEngine human = bot.getHuman();
        TierProfile p = human.getDecisionProfile();
        PlayerStyleProfile style = human.getStyle();

        if (actionCooldown > 0) actionCooldown--;
        if (pearlCooldown > 0) pearlCooldown--;
        if (hitCrystalWindowTicks > 0) hitCrystalWindowTicks--;

        // 1. Offhand Totem management with Tier + Style reaction delay
        if (!entity.hasOffhand(Material.TOTEM_OF_UNDYING)) {
            if (totemDelayCounter < 0) {
                totemDelayCounter = human.computeEffectiveTotemDelayTicks();
            } else if (totemDelayCounter == 0) {
                if (entity.moveItemToOffhand(Material.TOTEM_OF_UNDYING)) {
                    bot.getStats().totemsSwapped++;
                }
                totemDelayCounter = -1;
            } else {
                totemDelayCounter--;
            }
        } else {
            totemDelayCounter = -1;
        }

        Location botLoc = entity.getLocation();
        Location targetLoc = target.getLocation();
        World world = botLoc.getWorld();
        if (world == null) return;
        double dist = botLoc.distance(targetLoc);

        // Double-hand safety: when critically low and offhand totem is missing or style is high totemPriority
        if (entity.getHealth() < 7.5
                && !entity.hasOffhand(Material.TOTEM_OF_UNDYING)
                && style.getTotemPriority() >= 0.65
                && entity.selectMaterial(Material.TOTEM_OF_UNDYING)) {
            entity.applyMovementInput(-0.7, human.getPersonalStrafeBias() * 0.8, false, false);
            return;
        }

        // 2. Golden Apple healing (tracked against real ServerPlayer item-use completion)
        if (eatingGapple) {
            eatTimeoutTicks--;
            entity.selectMaterial(Material.GOLDEN_APPLE);
            entity.setUsingMainHand(true);
            entity.applyMovementInput(-0.45, human.getPersonalStrafeBias() * 0.6, false, false);
            if (eatTimeoutTicks <= 0 || (!entity.isUsingItem() && eatTimeoutTicks < 30)) {
                eatingGapple = false;
                entity.setUsingMainHand(false);
            }
            return;
        }
        double gappleHp = 9.0 + style.getDefensiveTendency() * 4.5;
        if (entity.getHealth() < gappleHp
                && entity.hasOffhand(Material.TOTEM_OF_UNDYING)
                && entity.hasMaterial(Material.GOLDEN_APPLE)
                && dist > 3.4) {
            eatingGapple = true;
            eatTimeoutTicks = 35;
            entity.selectMaterial(Material.GOLDEN_APPLE);
            entity.setUsingMainHand(true);
            return;
        }

        // 3. Tactical Ender Pearl (ballistic arc compensation for chase or emergency escape)
        if (pearlCooldown == 0 && entity.hasMaterial(Material.ENDER_PEARL)) {
            double escapeHp = 6.5 + style.getDefensiveTendency() * 4.0;
            boolean needEscape = entity.getHealth() < escapeHp && !entity.hasOffhand(Material.TOTEM_OF_UNDYING);
            double effectiveAgg = bot.getConfig().getAggression() + style.getAggressionOffset();
            boolean needChase = dist > 9.5 && effectiveAgg > 0.48 && p.crystalSkill() > 0.42;
            if (needEscape || needChase) {
                Vector away = botLoc.toVector().subtract(targetLoc.toVector()).setY(0);
                if (away.lengthSquared() < 0.01) away = new Vector(1, 0, 0);
                else away.normalize();

                double pitchBoost = Math.min(4.8, dist * 0.16);
                Vector pearlAim = needChase
                        ? targetLoc.toVector().add(new Vector(0, 1.4 + pitchBoost, 0))
                        : botLoc.toVector().add(away.multiply(9.0).setY(3.5));
                float[] rot = bot.getAim().stepCameraToward(entity.getEyeLocation(), pearlAim);
                entity.setRotation(rot[0], rot[1]);
                if (bot.getAim().getAngularErrorDeg(entity.getEyeLocation(), pearlAim) < 12.0) {
                    entity.selectMaterial(Material.ENDER_PEARL);
                    entity.useMainHandOnce();
                    pearlCooldown = 60;
                    return;
                }
            }
        }

        // 4. Counter-crystal / Detonate existing advantageous End Crystals
        EnderCrystal bestCrystal = findBestCrystalToBreak(world, botLoc, targetLoc, target, p, style);
        if (bestCrystal != null) {
            // Optional hit-crystal: pop enemy slightly upward with sword first on high tiers & aggressive styles
            if (hitCrystalWindowTicks == 0
                    && dist <= 3.05
                    && target.isOnGround()
                    && p.tier().rank >= 5
                    && style.getCrystalAggression() >= 0.65
                    && entity.getAttackCooldownProgress() >= 0.75f
                    && entity.selectFirstMatching(m -> m.name().endsWith("_SWORD"))) {
                Vector swordAim = target.getEyeLocation().toVector().add(new Vector(0, -0.25, 0));
                float[] rot = bot.getAim().stepCameraToward(entity.getEyeLocation(), swordAim);
                entity.setRotation(rot[0], rot[1]);
                if (bot.getAim().getAngularErrorDeg(entity.getEyeLocation(), swordAim) < 16.0) {
                    if (entity.attackEntity(target)) {
                        bot.getStats().recordHit(false);
                        hitCrystalWindowTicks = 12;
                    }
                    return;
                }
            }

            Vector cPos = bestCrystal.getLocation().toVector().add(new Vector(0, 0.5, 0));
            float[] rot = bot.getAim().stepCameraToward(entity.getEyeLocation(), cPos);
            entity.setRotation(rot[0], rot[1]);
            entity.applyMovementInput(-0.25, human.getPersonalStrafeBias() * 0.7, false, false);

            if (actionCooldown == 0 && bot.getAim().getAngularErrorDeg(entity.getEyeLocation(), cPos) < 16.0) {
                if (entity.attackEntity(bestCrystal)) {
                    bot.getStats().crystalsDetonated++;
                    actionCooldown = Math.max(1, 5 - (p.tier().rank / 2));
                }
            }
            return;
        }

        // 5. Anchor PvP in non-Nether dimensions (prioritized when style.crystalPreference is lower)
        boolean preferAnchorNow = world.getEnvironment() != World.Environment.NETHER
                && dist < 5.0
                && entity.hasMaterial(Material.RESPAWN_ANCHOR)
                && entity.hasMaterial(Material.GLOWSTONE)
                && (p.crystalSkill() >= 0.35 || style.getCrystalPreference() < 0.45)
                && human.rng().nextDouble() < (1.15 - style.getCrystalPreference() * 0.75);
        if (preferAnchorNow && tryAnchorPlay(bot, target, world, p, style)) {
            return;
        }

        // 6. Predict enemy position & evaluate optimal Obsidian / End Crystal placement
        Vector predictedEnemy = targetLoc.toVector().add(
                bot.getOpponentModel().getSmoothedVelocity().multiply(3.0 * p.predictionSkill()));
        Block candidate = findBestCrystalBase(world, botLoc, predictedEnemy.toLocation(world), target, p, style, human);

        if (candidate != null && actionCooldown == 0) {
            Vector blockCenter = candidate.getLocation().toVector().add(new Vector(0.5, 1.0, 0.5));
            float[] rot = bot.getAim().stepCameraToward(entity.getEyeLocation(), blockCenter);
            entity.setRotation(rot[0], rot[1]);

            if (bot.getAim().getAngularErrorDeg(entity.getEyeLocation(), blockCenter) < 15.0) {
                Material type = candidate.getType();
                if (type == Material.OBSIDIAN || type == Material.BEDROCK) {
                    if (entity.selectMaterial(Material.END_CRYSTAL) && entity.placeCrystalOn(candidate)) {
                        bot.getStats().crystalsPlaced++;
                        actionCooldown = Math.max(1, 6 - (p.tier().rank / 2));
                    }
                } else if (type.isAir() && entity.selectMaterial(Material.OBSIDIAN)) {
                    if (entity.placeBlock(candidate, Material.OBSIDIAN)) {
                        actionCooldown = Math.max(1, 4 - (p.tier().rank / 3));
                    }
                }
            }
            double spacing = 3.4 + style.getSpacingBias();
            double forward = dist > spacing + 0.6 ? 0.85 : (dist < spacing - 0.8 ? -0.60 : 0.15);
            entity.applyMovementInput(forward, human.getPersonalStrafeBias() * 0.75, dist > spacing + 0.8, false);
            return;
        }

        // 7. Fallback melee spacing to disrupt opponent & force them onto flat/open terrain
        Vector aimPoint = target.getEyeLocation().toVector().add(new Vector(0, -0.3, 0));
        float[] rot = bot.getAim().updateTowardTarget(serverTick, entity.getEyeLocation(), aimPoint);
        entity.setRotation(rot[0], rot[1]);
        entity.selectFirstMatching(m -> m.name().endsWith("_SWORD"));
        entity.applyMovementInput(dist > 3.2 ? 0.9 : 0.2, human.getPersonalStrafeBias() * 0.7, dist > 3.5, false);
        if (dist <= 3.0
                && entity.getAttackCooldownProgress() >= human.getEffectiveAttackCooldownThreshold()
                && human.shouldRespectInvulnerabilityFrames(target.getNoDamageTicks())
                && human.canClickNow(System.currentTimeMillis())) {
            bot.getStats().swings++;
            if (bot.getAim().getAngularErrorDeg(entity.getEyeLocation(), aimPoint) < 16.0 && !human.rollIntentionalMiss()) {
                if (entity.attackEntity(target)) {
                    bot.getStats().recordHit(false);
                }
            } else {
                entity.swingMainHand();
            }
        }
    }

    private boolean tryAnchorPlay(PvpBot bot, Player target, World world, TierProfile p, PlayerStyleProfile style) {
        BotEntityBridge entity = bot.getBridge();
        Location botLoc = entity.getLocation();
        Location targetLoc = target.getLocation();

        Block existing = findNearbyBlock(targetLoc, 3, Material.RESPAWN_ANCHOR);
        if (existing != null) {
            Vector pos = existing.getLocation().toVector().add(new Vector(0.5, 0.5, 0.5));
            float[] rot = bot.getAim().stepCameraToward(entity.getEyeLocation(), pos);
            entity.setRotation(rot[0], rot[1]);
            if (bot.getAim().getAngularErrorDeg(entity.getEyeLocation(), pos) > 16.0) return true;

            if (existing.getBlockData() instanceof RespawnAnchor anchor) {
                if (anchor.getCharges() == 0) {
                    if (entity.selectMaterial(Material.GLOWSTONE)) {
                        entity.interactBlock(existing);
                        actionCooldown = Math.max(1, 4 - p.tier().rank / 3);
                    }
                    return true;
                } else {
                    double selfDmg = estimateBlastDamage(world, pos, botLoc, null, 10.0);
                    double enemyDmg = estimateBlastDamage(world, pos, targetLoc, target, 10.0);
                    double selfTolerance = 0.70 + (style.getCrystalAggression() * 0.55);
                    if (enemyDmg > selfDmg * (1.25 - selfTolerance * 0.4) || entity.hasOffhand(Material.TOTEM_OF_UNDYING)) {
                        // Safe non-glowstone hand selection so detonation works even with 0 obsidian
                        entity.selectNonMaterial(Material.GLOWSTONE);
                        if (entity.interactBlock(existing)) {
                            bot.getStats().anchorsDetonated++;
                            actionCooldown = Math.max(2, 6 - p.tier().rank / 2);
                        }
                        return true;
                    }
                }
            }
        } else if (actionCooldown == 0 && entity.selectMaterial(Material.RESPAWN_ANCHOR)) {
            Block placeSpot = findAnchorPlacementSpot(botLoc, targetLoc);
            if (placeSpot != null) {
                Vector pos = placeSpot.getLocation().toVector().add(new Vector(0.5, 0.5, 0.5));
                float[] rot = bot.getAim().stepCameraToward(entity.getEyeLocation(), pos);
                entity.setRotation(rot[0], rot[1]);
                if (bot.getAim().getAngularErrorDeg(entity.getEyeLocation(), pos) < 16.0) {
                    if (entity.placeBlock(placeSpot, Material.RESPAWN_ANCHOR)) {
                        actionCooldown = Math.max(1, 4 - p.tier().rank / 3);
                    }
                }
                return true;
            }
        }
        return false;
    }

    private Block findAnchorPlacementSpot(Location botLoc, Location targetLoc) {
        World w = targetLoc.getWorld();
        if (w == null) return null;
        int ex = targetLoc.getBlockX(), ey = targetLoc.getBlockY(), ez = targetLoc.getBlockZ();
        int[][] offsets = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] off : offsets) {
            Block b = w.getBlockAt(ex + off[0], ey, ez + off[1]);
            if (b.getType().isAir() && !b.getRelative(0, -1, 0).getType().isAir()
                    && b.getLocation().distance(botLoc) <= 4.3) {
                return b;
            }
        }
        return null;
    }

    private EnderCrystal findBestCrystalToBreak(World world, Location botLoc, Location targetLoc,
                                                Player target, TierProfile p, PlayerStyleProfile style) {
        EnderCrystal best = null;
        double bestScore = -999.0;
        for (Entity e : world.getNearbyEntities(botLoc, 5.0, 4.0, 5.0)) {
            if (!(e instanceof EnderCrystal crystal)) continue;
            Vector cOrigin = crystal.getLocation().toVector();
            double enemyDmg = estimateBlastDamage(world, cOrigin, targetLoc, target, 12.0);
            double selfDmg = estimateBlastDamage(world, cOrigin, botLoc, null, 12.0);

            double selfWeight = (0.70 + 0.60 * p.crystalSkill()) * (1.25 - 0.55 * style.getCrystalAggression());
            double score = enemyDmg - (selfDmg * selfWeight);
            if (score > bestScore && (enemyDmg > 3.0 || selfDmg < 4.5)) {
                bestScore = score;
                best = crystal;
            }
        }
        return best;
    }

    private Block findBestCrystalBase(World world, Location botLoc, Location enemyLoc, Player target,
                                      TierProfile p, PlayerStyleProfile style, HumanizationEngine human) {
        Block best = null;
        double bestScore = -999.0;
        int ex = enemyLoc.getBlockX(), ey = enemyLoc.getBlockY(), ez = enemyLoc.getBlockZ();

        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    Block base = world.getBlockAt(ex + dx, ey + dy - 1, ez + dz);
                    Block above = base.getRelative(0, 1, 0);
                    if (!above.getType().isAir()) continue;
                    if (base.getLocation().distance(botLoc) > 4.5) continue;

                    Material t = base.getType();
                    boolean readyObsidian = (t == Material.OBSIDIAN || t == Material.BEDROCK);
                    boolean placeable = t.isAir() && !base.getRelative(0, -1, 0).getType().isAir();
                    if (!readyObsidian && !placeable) continue;

                    Vector blastOrigin = base.getLocation().toVector().add(new Vector(0.5, 1.0, 0.5));
                    double enemyDmg = estimateBlastDamage(world, blastOrigin, enemyLoc, target, 12.0);
                    double selfDmg = estimateBlastDamage(world, blastOrigin, botLoc, null, 12.0);

                    double selfWeight = (0.65 + 0.55 * p.crystalSkill()) * (1.25 - 0.55 * style.getCrystalAggression());
                    double score = enemyDmg - (selfDmg * selfWeight) + (readyObsidian ? 2.2 : 0.0);
                    if (human.rollMistake()) {
                        score += (human.rng().nextDouble() - 0.5) * 6.0;
                    }
                    if (score > bestScore) {
                        bestScore = score;
                        best = base;
                    }
                }
            }
        }
        return bestScore > 1.8 ? best : null;
    }

    /**
     * 4-point ray-traced blast exposure + Blast Protection / armor estimation.
     * Accurately rewards obsidian feet-shielding and penalizes blocked sightlines.
     */
    private double estimateBlastDamage(World world, Vector explosionPos, Location targetLoc,
                                       Player targetPlayer, double diameter) {
        double dist = explosionPos.distance(targetLoc.toVector());
        if (dist > diameter) return 0.0;

        double[] sampleHeights = {0.15, 0.65, 1.15, 1.62};
        int visible = 0;
        Location originLoc = explosionPos.toLocation(world);
        for (double h : sampleHeights) {
            Vector samplePt = targetLoc.toVector().add(new Vector(0, h, 0));
            Vector dir = samplePt.clone().subtract(explosionPos);
            double len = dir.length();
            if (len < 0.05) {
                visible++;
                continue;
            }
            RayTraceResult hit = world.rayTraceBlocks(originLoc, dir.normalize(), len, FluidCollisionMode.NEVER, true);
            if (hit == null) visible++;
        }

        double exposure = visible / (double) sampleHeights.length;
        if (exposure <= 0.0) return 0.0;

        double impact = (1.0 - (dist / diameter)) * exposure;
        double raw = (impact * impact + impact) * 0.5 * 7.0 * diameter + 1.0;

        // Approximate armor + Blast Protection EPF mitigation
        double mitigation = 0.24;
        if (targetPlayer != null) {
            int epf = 0;
            for (ItemStack armor : targetPlayer.getInventory().getArmorContents()) {
                if (armor == null) continue;
                epf += armor.getEnchantmentLevel(Enchantment.PROTECTION);
                epf += armor.getEnchantmentLevel(Enchantment.BLAST_PROTECTION) * 2;
            }
            double epfReduction = Math.min(20, epf) / 25.0;
            mitigation = 0.34 * (1.0 - epfReduction);
        }
        return raw * mitigation;
    }

    private Block findNearbyBlock(Location center, int radius, Material mat) {
        World w = center.getWorld();
        if (w == null) return null;
        int cx = center.getBlockX(), cy = center.getBlockY(), cz = center.getBlockZ();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    Block b = w.getBlockAt(cx + dx, cy + dy, cz + dz);
                    if (b.getType() == mat) return b;
                }
            }
        }
        return null;
    }
}
