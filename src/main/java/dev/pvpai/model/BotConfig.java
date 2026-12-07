package dev.pvpai.model;

import org.bukkit.configuration.file.FileConfiguration;

/**
 * Full bot spawn and behavior configuration including Player Style pairing.
 * Tier controls overall skill; Player Style controls combat tendencies and preferences.
 */
public class BotConfig {
    private String botName = "TrainerBot";
    private CombatMode combatMode = CombatMode.SWORD;
    private Tier tier = Tier.LT3;
    private String kitName = "default_sword";
    private String playerStyleId = "default";
    private double aggression = 0.60;
    private Tier aimQuality = Tier.LT3;
    private double reactionMultiplier = 1.0;
    private MovementStyle movementStyle = MovementStyle.BALANCED;
    private boolean autoRespawn = true;

    public static BotConfig fromPluginConfig(FileConfiguration cfg) {
        BotConfig c = new BotConfig();
        if (cfg == null) return c;
        c.setBotName(cfg.getString("defaults.bot-name", "TrainerBot"));
        c.setTier(Tier.fromName(cfg.getString("defaults.tier"), Tier.LT3));
        c.setAimQuality(Tier.fromName(cfg.getString("defaults.aim-quality"), Tier.LT3));
        c.setCombatMode(CombatMode.fromName(cfg.getString("defaults.combat-mode"), CombatMode.SWORD));
        c.setKitName(cfg.getString("defaults.kit", "default_sword"));
        c.setPlayerStyleId(cfg.getString("defaults.player-style", "default"));
        c.setAggression(cfg.getDouble("defaults.aggression", 0.60));
        c.setReactionMultiplier(cfg.getDouble("defaults.reaction-multiplier", 1.0));
        c.setMovementStyle(MovementStyle.fromName(cfg.getString("defaults.movement-style"), MovementStyle.BALANCED));
        c.setAutoRespawn(cfg.getBoolean("defaults.auto-respawn", true));
        return c;
    }

    public BotConfig copy() {
        BotConfig c = new BotConfig();
        c.botName = this.botName;
        c.combatMode = this.combatMode;
        c.tier = this.tier;
        c.kitName = this.kitName;
        c.playerStyleId = this.playerStyleId;
        c.aggression = this.aggression;
        c.aimQuality = this.aimQuality;
        c.reactionMultiplier = this.reactionMultiplier;
        c.movementStyle = this.movementStyle;
        c.autoRespawn = this.autoRespawn;
        return c;
    }

    public String getBotName() { return botName; }
    public void setBotName(String botName) {
        if (botName == null || botName.isBlank()) {
            this.botName = "TrainerBot";
        } else {
            String sanitized = botName.trim().replaceAll("[^a-zA-Z0-9_]", "");
            if (sanitized.isEmpty()) sanitized = "TrainerBot";
            this.botName = sanitized.length() > 16 ? sanitized.substring(0, 16) : sanitized;
        }
    }

    public CombatMode getCombatMode() { return combatMode; }
    public void setCombatMode(CombatMode combatMode) { this.combatMode = combatMode; }

    public Tier getTier() { return tier; }
    public void setTier(Tier tier) { this.tier = tier; }

    public String getKitName() { return kitName; }
    public void setKitName(String kitName) { this.kitName = kitName; }

    public String getPlayerStyleId() { return playerStyleId; }
    public void setPlayerStyleId(String playerStyleId) {
        this.playerStyleId = (playerStyleId == null || playerStyleId.isBlank()) ? "default" : playerStyleId;
    }

    public double getAggression() { return aggression; }
    public void setAggression(double aggression) {
        this.aggression = Math.max(0.10, Math.min(1.00, Math.round(aggression * 100.0) / 100.0));
    }

    public Tier getAimQuality() { return aimQuality; }
    public void setAimQuality(Tier aimQuality) { this.aimQuality = aimQuality; }

    public double getReactionMultiplier() { return reactionMultiplier; }
    public void setReactionMultiplier(double reactionMultiplier) {
        this.reactionMultiplier = Math.max(0.70, Math.min(1.50, Math.round(reactionMultiplier * 100.0) / 100.0));
    }

    public MovementStyle getMovementStyle() { return movementStyle; }
    public void setMovementStyle(MovementStyle movementStyle) { this.movementStyle = movementStyle; }

    public boolean isAutoRespawn() { return autoRespawn; }
    public void setAutoRespawn(boolean autoRespawn) { this.autoRespawn = autoRespawn; }
}
