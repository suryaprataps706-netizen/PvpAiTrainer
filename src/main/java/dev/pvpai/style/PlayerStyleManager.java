package dev.pvpai.style;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Manages creation, editing, duplication, deletion, and YAML persistence of Player Style profiles.
 * Includes neutral starter templates only — never pretends to possess private player data.
 */
public class PlayerStyleManager {
    private final JavaPlugin plugin;
    private final File file;
    private final Map<String, PlayerStyleProfile> profiles = new LinkedHashMap<>();

    public PlayerStyleManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "styles.yml");
        load();
        ensureStarterTemplates();
    }

    public PlayerStyleProfile getProfile(String id) {
        if (id == null) return profiles.get("default");
        PlayerStyleProfile p = profiles.get(PlayerStyleProfile.normalizeId(id));
        return p != null ? p : profiles.get("default");
    }

    public boolean exists(String id) {
        return id != null && profiles.containsKey(PlayerStyleProfile.normalizeId(id));
    }

    public List<PlayerStyleProfile> getAllProfiles() {
        return new ArrayList<>(profiles.values());
    }

    public List<String> getProfileIds() {
        return new ArrayList<>(profiles.keySet());
    }

    public String nextProfileId(String currentId) {
        List<String> ids = getProfileIds();
        if (ids.isEmpty()) return "default";
        int idx = ids.indexOf(PlayerStyleProfile.normalizeId(currentId));
        return ids.get((idx + 1) % ids.size());
    }

    public String previousProfileId(String currentId) {
        List<String> ids = getProfileIds();
        if (ids.isEmpty()) return "default";
        int idx = ids.indexOf(PlayerStyleProfile.normalizeId(currentId));
        if (idx < 0) idx = 0;
        return ids.get((idx - 1 + ids.size()) % ids.size());
    }

    public PlayerStyleProfile createManualProfile(String displayName) {
        String baseId = PlayerStyleProfile.normalizeId(displayName);
        String uniqueId = makeUniqueId(baseId);
        PlayerStyleProfile profile = new PlayerStyleProfile(
                uniqueId, displayName.trim(), "MANUAL",
                "User-configured manual Player Style profile"
        );
        profiles.put(uniqueId, profile);
        save();
        return profile;
    }

    public PlayerStyleProfile duplicateProfile(String sourceId, String newDisplayName) {
        PlayerStyleProfile src = getProfile(sourceId);
        String uniqueId = makeUniqueId(PlayerStyleProfile.normalizeId(newDisplayName));
        PlayerStyleProfile copy = src.copy(uniqueId, newDisplayName.trim());
        copy.setSourceMethod("MANUAL");
        copy.setInspirationNote("Duplicated from " + src.getDisplayName());
        profiles.put(uniqueId, copy);
        save();
        return copy;
    }

    public void saveProfile(PlayerStyleProfile profile) {
        if (profile == null) return;
        profiles.put(profile.getId(), profile);
        save();
    }

    public boolean deleteProfile(String id) {
        String norm = PlayerStyleProfile.normalizeId(id);
        if ("default".equals(norm)) return false;
        boolean removed = profiles.remove(norm) != null;
        if (removed) save();
        return removed;
    }

    private String makeUniqueId(String baseId) {
        if (!profiles.containsKey(baseId)) return baseId;
        int n = 2;
        while (profiles.containsKey(baseId + "_" + n)) n++;
        return baseId + "_" + n;
    }

    private void ensureStarterTemplates() {
        boolean changed = false;
        if (!profiles.containsKey("default")) {
            profiles.put("default", new PlayerStyleProfile(
                    "default", "Default Balanced", "DEFAULT",
                    "Neutral baseline style — Tier alone governs behavior"
            ));
            changed = true;
        }
        if (!profiles.containsKey("template_aggressive_rusher")) {
            PlayerStyleProfile p = new PlayerStyleProfile(
                    "template_aggressive_rusher", "Template: Aggressive Rusher", "DEFAULT",
                    "Editable starter template (duplicate/rename to create custom player styles)"
            );
            p.setSpacingBias(-0.25);
            p.setCritJumpBias(0.65);
            p.setStrafeFrequency(1.35);
            p.setCpsMultiplier(1.15);
            p.setAimSmoothness(0.38);
            p.setReactionBias(0.94);
            p.setCrystalPreference(0.75);
            p.setCrystalAggression(0.85);
            p.setTotemPriority(0.75);
            p.setSTapRatio(0.20);
            p.setComboCommitment(0.88);
            p.setWeaponSwitchEagerness(0.85);
            p.setAggressionOffset(0.20);
            p.setDefensiveTendency(0.25);
            profiles.put(p.getId(), p);
            changed = true;
        }
        if (!profiles.containsKey("template_smooth_combo")) {
            PlayerStyleProfile p = new PlayerStyleProfile(
                    "template_smooth_combo", "Template: Smooth Combo Specialist", "DEFAULT",
                    "Editable starter template focusing on smooth tracking, S-taps & spacing"
            );
            p.setSpacingBias(0.18);
            p.setCritJumpBias(0.28);
            p.setStrafeFrequency(1.45);
            p.setStrafeDirectionBias(0.30);
            p.setCpsMultiplier(1.05);
            p.setAimSmoothness(0.88);
            p.setReactionBias(0.96);
            p.setCrystalPreference(0.55);
            p.setCrystalAggression(0.50);
            p.setTotemPriority(0.80);
            p.setSTapRatio(0.72);
            p.setComboCommitment(0.78);
            p.setWeaponSwitchEagerness(0.70);
            p.setAggressionOffset(0.05);
            p.setDefensiveTendency(0.45);
            profiles.put(p.getId(), p);
            changed = true;
        }
        if (!profiles.containsKey("template_defensive_anchor")) {
            PlayerStyleProfile p = new PlayerStyleProfile(
                    "template_defensive_anchor", "Template: Defensive Anchor & Shield", "DEFAULT",
                    "Editable starter template prioritizing safety, anchors, totems & shield counters"
            );
            p.setSpacingBias(0.30);
            p.setCritJumpBias(0.40);
            p.setStrafeFrequency(0.85);
            p.setCpsMultiplier(0.92);
            p.setAimSmoothness(0.74);
            p.setReactionBias(1.04);
            p.setCrystalPreference(0.25);
            p.setCrystalAggression(0.35);
            p.setTotemPriority(0.95);
            p.setSTapRatio(0.50);
            p.setComboCommitment(0.40);
            p.setWeaponSwitchEagerness(0.80);
            p.setAggressionOffset(-0.18);
            p.setDefensiveTendency(0.85);
            profiles.put(p.getId(), p);
            changed = true;
        }
        if (changed) save();
    }

    private void load() {
        if (!file.exists()) return;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = cfg.getConfigurationSection("styles");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            String b = "styles." + id;
            PlayerStyleProfile p = new PlayerStyleProfile(
                    id,
                    cfg.getString(b + ".display-name", id),
                    cfg.getString(b + ".source-method", "MANUAL"),
                    cfg.getString(b + ".note", "")
            );
            p.setSpacingBias(cfg.getDouble(b + ".spacing-bias", 0.0));
            p.setCritJumpBias(cfg.getDouble(b + ".crit-jump-bias", 0.50));
            p.setStrafeFrequency(cfg.getDouble(b + ".strafe-frequency", 1.00));
            p.setStrafeDirectionBias(cfg.getDouble(b + ".strafe-direction-bias", 0.0));
            p.setCpsMultiplier(cfg.getDouble(b + ".cps-multiplier", 1.00));
            p.setAimSmoothness(cfg.getDouble(b + ".aim-smoothness", 0.55));
            p.setReactionBias(cfg.getDouble(b + ".reaction-bias", 1.00));
            p.setCrystalPreference(cfg.getDouble(b + ".crystal-preference", 0.60));
            p.setCrystalAggression(cfg.getDouble(b + ".crystal-aggression", 0.55));
            p.setTotemPriority(cfg.getDouble(b + ".totem-priority", 0.65));
            p.setSTapRatio(cfg.getDouble(b + ".s-tap-ratio", 0.35));
            p.setComboCommitment(cfg.getDouble(b + ".combo-commitment", 0.55));
            p.setWeaponSwitchEagerness(cfg.getDouble(b + ".weapon-switch-eagerness", 0.60));
            p.setAggressionOffset(cfg.getDouble(b + ".aggression-offset", 0.0));
            p.setDefensiveTendency(cfg.getDouble(b + ".defensive-tendency", 0.45));
            profiles.put(p.getId(), p);
        }
    }

    public void save() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (PlayerStyleProfile p : profiles.values()) {
            String b = "styles." + p.getId();
            cfg.set(b + ".display-name", p.getDisplayName());
            cfg.set(b + ".source-method", p.getSourceMethod());
            cfg.set(b + ".note", p.getInspirationNote());
            cfg.set(b + ".spacing-bias", p.getSpacingBias());
            cfg.set(b + ".crit-jump-bias", p.getCritJumpBias());
            cfg.set(b + ".strafe-frequency", p.getStrafeFrequency());
            cfg.set(b + ".strafe-direction-bias", p.getStrafeDirectionBias());
            cfg.set(b + ".cps-multiplier", p.getCpsMultiplier());
            cfg.set(b + ".aim-smoothness", p.getAimSmoothness());
            cfg.set(b + ".reaction-bias", p.getReactionBias());
            cfg.set(b + ".crystal-preference", p.getCrystalPreference());
            cfg.set(b + ".crystal-aggression", p.getCrystalAggression());
            cfg.set(b + ".totem-priority", p.getTotemPriority());
            cfg.set(b + ".s-tap-ratio", p.getSTapRatio());
            cfg.set(b + ".combo-commitment", p.getComboCommitment());
            cfg.set(b + ".weapon-switch-eagerness", p.getWeaponSwitchEagerness());
            cfg.set(b + ".aggression-offset", p.getAggressionOffset());
            cfg.set(b + ".defensive-tendency", p.getDefensiveTendency());
        }
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            cfg.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("Failed to save styles.yml: " + ex.getMessage());
        }
    }
}
