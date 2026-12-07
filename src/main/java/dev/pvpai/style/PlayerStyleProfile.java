package dev.pvpai.style;

import java.util.Locale;

/**
 * Defines a reusable Player Style behavioral preset covering all 11 gameplay dimensions.
 * Works together with Tier (LT5-HT1): Tier controls overall skill ceiling and execution
 * reliability, while PlayerStyleProfile controls combat tendencies and preferences.
 *
 * Profiles are created either manually (Method A) or by importing/recording publicly
 * observable gameplay data (Method B). Entering a username never fetches private data.
 */
public class PlayerStyleProfile {
    private String id;
    private String displayName;
    private String sourceMethod;      // DEFAULT, MANUAL, LIVE_RECORDING, TELEMETRY_IMPORT, FOOTAGE_IMPORT
    private String inspirationNote;

    // 1. Movement patterns
    private double spacingBias = 0.0;           // -0.45 (close rush) to +0.45 (max-range spacing)
    private double critJumpBias = 0.50;         // 0.0 (grounded combos) to 1.0 (heavy crit fishing)

    // 2. Strafing preferences
    private double strafeFrequency = 1.00;      // 0.50 (steady) to 1.80 (rapid A/D switching)
    private double strafeDirectionBias = 0.0;   // -1.0 (left dominant) to +1.0 (right dominant)

    // 3. CPS patterns
    private double cpsMultiplier = 1.00;        // 0.75 (slow timed) to 1.30 (fast bursty)

    // 4. Aim smoothness
    private double aimSmoothness = 0.55;        // 0.20 (snappy/flicky) to 1.00 (silky tracking)

    // 5. Reaction time tendency (layered cleanly with Tier)
    private double reactionBias = 1.00;         // 0.85 (slightly quicker bias) to 1.25 (deliberate)

    // 6. Crystal placement preferences
    private double crystalPreference = 0.60;    // 0.0 (anchor-heavy) to 1.0 (pure crystal-heavy)
    private double crystalAggression = 0.55;    // 0.20 (safe low self-dmg) to 1.0 (bold hit-crystal)

    // 7. Totem usage
    private double totemPriority = 0.65;        // 0.20 (risky/late) to 1.0 (fast + double-handing)

    // 8. Combo strategies
    private double sTapRatio = 0.35;            // 0.0 (pure W-tap) to 1.0 (heavy S-tap)
    private double comboCommitment = 0.55;      // 0.20 (disengages early) to 1.0 (relentless press)

    // 9. Weapon switching
    private double weaponSwitchEagerness = 0.60;// 0.20 (stays on primary) to 1.0 (rapid axe/sword/spear/mace swaps)

    // 10. Aggression
    private double aggressionOffset = 0.0;      // -0.30 (passive) to +0.30 (hyper-aggressive)

    // 11. Defensive behaviour
    private double defensiveTendency = 0.45;    // 0.10 (fearless) to 1.0 (frequent shield/gapple/pearl escape)

    public PlayerStyleProfile(String id, String displayName, String sourceMethod, String inspirationNote) {
        this.id = normalizeId(id);
        this.displayName = (displayName == null || displayName.isBlank()) ? this.id : displayName.trim();
        this.sourceMethod = (sourceMethod == null || sourceMethod.isBlank()) ? "MANUAL" : sourceMethod;
        this.inspirationNote = (inspirationNote == null) ? "" : inspirationNote;
    }

    public static String normalizeId(String raw) {
        if (raw == null || raw.isBlank()) return "custom_style";
        String cleaned = raw.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9_\-\s]", "")
                .replaceAll("[\s\-]+", "_");
        return cleaned.isEmpty() ? "custom_style" : cleaned;
    }

    public PlayerStyleProfile copy(String newId, String newDisplayName) {
        PlayerStyleProfile c = new PlayerStyleProfile(newId, newDisplayName, this.sourceMethod, this.inspirationNote);
        c.spacingBias = this.spacingBias;
        c.critJumpBias = this.critJumpBias;
        c.strafeFrequency = this.strafeFrequency;
        c.strafeDirectionBias = this.strafeDirectionBias;
        c.cpsMultiplier = this.cpsMultiplier;
        c.aimSmoothness = this.aimSmoothness;
        c.reactionBias = this.reactionBias;
        c.crystalPreference = this.crystalPreference;
        c.crystalAggression = this.crystalAggression;
        c.totemPriority = this.totemPriority;
        c.sTapRatio = this.sTapRatio;
        c.comboCommitment = this.comboCommitment;
        c.weaponSwitchEagerness = this.weaponSwitchEagerness;
        c.aggressionOffset = this.aggressionOffset;
        c.defensiveTendency = this.defensiveTendency;
        return c;
    }

    public String getId() { return id; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) {
        if (displayName != null && !displayName.isBlank()) this.displayName = displayName.trim();
    }
    public String getSourceMethod() { return sourceMethod; }
    public void setSourceMethod(String sourceMethod) { this.sourceMethod = sourceMethod; }
    public String getInspirationNote() { return inspirationNote; }
    public void setInspirationNote(String inspirationNote) { this.inspirationNote = inspirationNote; }

    public double getSpacingBias() { return spacingBias; }
    public void setSpacingBias(double v) { this.spacingBias = clampRound(v, -0.45, 0.45); }

    public double getCritJumpBias() { return critJumpBias; }
    public void setCritJumpBias(double v) { this.critJumpBias = clampRound(v, 0.0, 1.0); }

    public double getStrafeFrequency() { return strafeFrequency; }
    public void setStrafeFrequency(double v) { this.strafeFrequency = clampRound(v, 0.50, 1.80); }

    public double getStrafeDirectionBias() { return strafeDirectionBias; }
    public void setStrafeDirectionBias(double v) { this.strafeDirectionBias = clampRound(v, -1.0, 1.0); }

    public double getCpsMultiplier() { return cpsMultiplier; }
    public void setCpsMultiplier(double v) { this.cpsMultiplier = clampRound(v, 0.75, 1.30); }

    public double getAimSmoothness() { return aimSmoothness; }
    public void setAimSmoothness(double v) { this.aimSmoothness = clampRound(v, 0.20, 1.00); }

    public double getReactionBias() { return reactionBias; }
    public void setReactionBias(double v) { this.reactionBias = clampRound(v, 0.85, 1.25); }

    public double getCrystalPreference() { return crystalPreference; }
    public void setCrystalPreference(double v) { this.crystalPreference = clampRound(v, 0.0, 1.0); }

    public double getCrystalAggression() { return crystalAggression; }
    public void setCrystalAggression(double v) { this.crystalAggression = clampRound(v, 0.20, 1.00); }

    public double getTotemPriority() { return totemPriority; }
    public void setTotemPriority(double v) { this.totemPriority = clampRound(v, 0.20, 1.00); }

    public double getSTapRatio() { return sTapRatio; }
    public void setSTapRatio(double v) { this.sTapRatio = clampRound(v, 0.0, 1.0); }

    public double getComboCommitment() { return comboCommitment; }
    public void setComboCommitment(double v) { this.comboCommitment = clampRound(v, 0.20, 1.00); }

    public double getWeaponSwitchEagerness() { return weaponSwitchEagerness; }
    public void setWeaponSwitchEagerness(double v) { this.weaponSwitchEagerness = clampRound(v, 0.20, 1.00); }

    public double getAggressionOffset() { return aggressionOffset; }
    public void setAggressionOffset(double v) { this.aggressionOffset = clampRound(v, -0.30, 0.30); }

    public double getDefensiveTendency() { return defensiveTendency; }
    public void setDefensiveTendency(double v) { this.defensiveTendency = clampRound(v, 0.10, 1.00); }

    public String describeDirectionBias() {
        if (strafeDirectionBias < -0.25) return "Left-Favored (" + Math.round(strafeDirectionBias * 100) + "%)";
        if (strafeDirectionBias > 0.25) return "Right-Favored (+" + Math.round(strafeDirectionBias * 100) + "%)";
        return "Balanced (" + Math.round(strafeDirectionBias * 100) + "%)";
    }

    private static double clampRound(double val, double min, double max) {
        double clamped = Math.max(min, Math.min(max, val));
        return Math.round(clamped * 100.0) / 100.0;
    }
}
