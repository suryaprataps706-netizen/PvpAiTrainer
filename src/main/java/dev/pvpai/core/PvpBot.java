package dev.pvpai.core;

import com.destroystokyo.paper.profile.ProfileProperty;
import dev.pvpai.bridge.BotEntityBridge;
import dev.pvpai.combat.CombatModule;
import dev.pvpai.combat.CrystalUhcAi;
import dev.pvpai.combat.MacePvpAi;
import dev.pvpai.combat.SpearPvpAi;
import dev.pvpai.combat.SwordPvpAi;
import dev.pvpai.human.HumanAimController;
import dev.pvpai.human.HumanizationEngine;
import dev.pvpai.model.BotConfig;
import dev.pvpai.model.BotStats;
import dev.pvpai.model.CombatMode;
import dev.pvpai.model.OpponentModel;
import dev.pvpai.style.PlayerStyleProfile;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.UUID;

public class PvpBot {
    private final UUID ownerId;
    private final BotConfig config;
    private final PlayerStyleProfile style;
    private final BotEntityBridge bridge;
    private final HumanizationEngine human;
    private final HumanAimController aim;
    private final CombatModule combatModule;
    private final OpponentModel opponentModel = new OpponentModel();
    private final BotStats stats = new BotStats();
    private final ProfileProperty cachedSkin;

    private boolean awaitingRespawn = false;
    private int corpseTicksRemaining = 0;
    private int respawnTicksRemaining = 0;

    public PvpBot(UUID ownerId, BotConfig config, PlayerStyleProfile style,
                  BotEntityBridge bridge, Location spawnLoc, ProfileProperty skinTexture) {
        this.ownerId = ownerId;
        this.config = config;
        this.style = style;
        this.bridge = bridge;
        this.cachedSkin = skinTexture;
        this.human = new HumanizationEngine(config, style, System.nanoTime() ^ ownerId.getMostSignificantBits());
        this.aim = new HumanAimController(human, spawnLoc.getYaw(), spawnLoc.getPitch());
        this.combatModule = createModule(config.getCombatMode());
        this.bridge.spawn(spawnLoc, config.getBotName(), skinTexture);
    }

    private CombatModule createModule(CombatMode mode) {
        return switch (mode) {
            case CRYSTAL_UHC -> new CrystalUhcAi();
            case SWORD -> new SwordPvpAi();
            case SPEAR -> new SpearPvpAi();
            case MACE -> new MacePvpAi();
        };
    }

    public void markDied(int deathCorpseTicks, int respawnDelayTicks) {
        if (awaitingRespawn) return;
        this.awaitingRespawn = true;
        this.corpseTicksRemaining = Math.max(1, deathCorpseTicks);
        this.respawnTicksRemaining = Math.max(corpseTicksRemaining + 5, respawnDelayTicks);
    }

    public boolean isAwaitingRespawn() {
        return awaitingRespawn;
    }

    /**
     * Advances death corpse animation and respawn countdown.
     * Returns true on the exact tick when the bot is ready to respawn.
     */
    public boolean tickDeathAndRespawn() {
        if (!awaitingRespawn) return false;
        if (corpseTicksRemaining > 0) {
            corpseTicksRemaining--;
            bridge.tickPhysics();
            if (corpseTicksRemaining == 0) {
                bridge.despawn();
            }
        }
        if (respawnTicksRemaining > 0) {
            respawnTicksRemaining--;
        }
        return respawnTicksRemaining <= 0;
    }

    public void respawnAt(Location newSpawnLoc) {
        bridge.despawn();
        this.awaitingRespawn = false;
        this.corpseTicksRemaining = 0;
        this.respawnTicksRemaining = 0;
        this.opponentModel.resetRoundState();
        this.combatModule.reset();
        this.aim.resetOrientation(newSpawnLoc.getYaw(), newSpawnLoc.getPitch());
        this.bridge.spawn(newSpawnLoc, config.getBotName(), cachedSkin);
    }

    public void tick(Player target, long serverTick, double maxEngageDistance) {
        if (awaitingRespawn) return;
        if (!bridge.isAlive() || target == null || !target.isOnline() || target.isDead()) return;
        Location botLoc = bridge.getLocation();
        if (botLoc.getWorld() == null || !target.getWorld().equals(botLoc.getWorld())) return;
        if (botLoc.distanceSquared(target.getLocation()) > maxEngageDistance * maxEngageDistance) return;

        opponentModel.observe(target, botLoc, human.getDecisionProfile().adaptationRate());
        aim.recordTargetSample(serverTick, target.getEyeLocation().toVector(), opponentModel.getSmoothedVelocity());

        combatModule.tick(this, target, serverTick);
        bridge.tickPhysics();
    }

    public void despawn() {
        bridge.despawn();
    }

    public UUID getOwnerId() { return ownerId; }
    public UUID getBotEntityId() { return bridge.getUniqueId(); }
    public BotConfig getConfig() { return config; }
    public PlayerStyleProfile getStyle() { return style; }
    public BotEntityBridge getBridge() { return bridge; }
    public HumanizationEngine getHuman() { return human; }
    public HumanAimController getAim() { return aim; }
    public OpponentModel getOpponentModel() { return opponentModel; }
    public BotStats getStats() { return stats; }
}
