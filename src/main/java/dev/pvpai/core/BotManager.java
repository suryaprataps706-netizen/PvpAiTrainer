package dev.pvpai.core;

import com.destroystokyo.paper.profile.ProfileProperty;
import dev.pvpai.bridge.PaperFakePlayerBridge;
import dev.pvpai.bridge.SkinCache;
import dev.pvpai.kit.KitManager;
import dev.pvpai.model.BotConfig;
import dev.pvpai.style.PlayerStyleManager;
import dev.pvpai.style.PlayerStyleProfile;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class BotManager {
    private final JavaPlugin plugin;
    private final KitManager kitManager;
    private final PlayerStyleManager styleManager;
    private final SkinCache skinCache;
    private final Map<UUID, PvpBot> botsByOwner = new ConcurrentHashMap<>();
    private final Map<UUID, PvpBot> botsByEntityId = new ConcurrentHashMap<>();
    private BukkitTask tickTask;
    private long tickCounter = 0;

    public BotManager(JavaPlugin plugin, KitManager kitManager, PlayerStyleManager styleManager) {
        this.plugin = plugin;
        this.kitManager = kitManager;
        this.styleManager = styleManager;
        boolean fetchMojang = plugin.getConfig().getBoolean("bot.fetch-mojang-skin", true);
        long timeoutMs = plugin.getConfig().getLong("bot.skin-lookup-timeout-ms", 1500L);
        this.skinCache = new SkinCache(fetchMojang, timeoutMs);
    }

    public void start() {
        double maxEngage = plugin.getConfig().getDouble("bot.max-engage-distance", 48.0);
        int corpseTicks = plugin.getConfig().getInt("bot.death-corpse-ticks", 20);
        int respawnDelay = plugin.getConfig().getInt("bot.respawn-delay-ticks", 40);

        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            tickCounter++;
            Iterator<Map.Entry<UUID, PvpBot>> it = botsByOwner.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<UUID, PvpBot> entry = it.next();
                Player owner = Bukkit.getPlayer(entry.getKey());
                PvpBot bot = entry.getValue();

                if (owner == null || !owner.isOnline()) {
                    botsByEntityId.remove(bot.getBotEntityId());
                    bot.despawn();
                    it.remove();
                    continue;
                }

                if (bot.isAwaitingRespawn()) {
                    boolean ready = bot.tickDeathAndRespawn();
                    if (ready) {
                        if (bot.getConfig().isAutoRespawn()) {
                            respawnBotInternal(owner, bot);
                        } else {
                            botsByEntityId.remove(bot.getBotEntityId());
                            bot.despawn();
                            it.remove();
                        }
                    }
                    continue;
                }

                if (!bot.getBridge().isAlive()) {
                    bot.markDied(corpseTicks, respawnDelay);
                    continue;
                }

                bot.tick(owner, tickCounter, maxEngage);
            }
        }, 1L, 1L);
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        botsByOwner.values().forEach(PvpBot::despawn);
        botsByOwner.clear();
        botsByEntityId.clear();
        skinCache.clear();
    }

    public void prewarmSkin(String username) {
        skinCache.prewarmAsync(username);
    }

    public void spawnBot(Player owner, BotConfig config) {
        UUID ownerId = owner.getUniqueId();
        skinCache.resolveTextureAsync(config.getBotName(), owner).thenAccept(skinTexture ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    Player liveOwner = Bukkit.getPlayer(ownerId);
                    if (liveOwner == null || !liveOwner.isOnline()) return;
                    spawnBotSync(liveOwner, config, skinTexture);
                })
        );
    }

    private void spawnBotSync(Player owner, BotConfig config, ProfileProperty skinTexture) {
        removeBot(owner.getUniqueId());

        Location spawnLoc = computeSpawnLocation(owner);
        double trackDist = plugin.getConfig().getDouble("bot.viewer-track-distance", 96.0);
        PaperFakePlayerBridge bridge = new PaperFakePlayerBridge(trackDist);
        PlayerStyleProfile style = styleManager.getProfile(config.getPlayerStyleId());

        PvpBot bot = new PvpBot(owner.getUniqueId(), config, style, bridge, spawnLoc, skinTexture);
        kitManager.applyKit(config.getKitName(), bridge);

        botsByOwner.put(owner.getUniqueId(), bot);
        botsByEntityId.put(bot.getBotEntityId(), bot);

        owner.sendMessage(Component.text(
                "Spawned " + config.getBotName()
                        + " [" + config.getTier().label
                        + " | Style: " + style.getDisplayName()
                        + " | " + config.getCombatMode().displayName
                        + " | Aim: " + config.getAimQuality().label
                        + " | Kit: " + config.getKitName() + "]",
                NamedTextColor.GREEN));
    }

    public boolean respawnActiveBot(Player owner) {
        PvpBot bot = botsByOwner.get(owner.getUniqueId());
        if (bot == null) return false;
        respawnBotInternal(owner, bot);
        return true;
    }

    private void respawnBotInternal(Player owner, PvpBot bot) {
        UUID oldEntityId = bot.getBotEntityId();
        if (oldEntityId != null) botsByEntityId.remove(oldEntityId);

        Location loc = computeSpawnLocation(owner);
        bot.respawnAt(loc);
        kitManager.applyKit(bot.getConfig().getKitName(), bot.getBridge());
        botsByEntityId.put(bot.getBotEntityId(), bot);

        owner.sendMessage(Component.text(
                bot.getConfig().getBotName() + " respawned [" + bot.getConfig().getTier().label
                        + " + " + bot.getStyle().getDisplayName() + "].",
                NamedTextColor.AQUA));
    }

    private Location computeSpawnLocation(Player owner) {
        double spawnDist = plugin.getConfig().getDouble("bot.spawn-distance", 4.5);
        Vector horizDir = owner.getLocation().getDirection().setY(0);
        if (horizDir.lengthSquared() < 0.001) horizDir = new Vector(0, 0, 1);
        else horizDir.normalize();

        Location spawnLoc = owner.getLocation().clone().add(horizDir.multiply(spawnDist));
        spawnLoc.setYaw(owner.getLocation().getYaw() + 180.0f);
        spawnLoc.setPitch(0.0f);
        return spawnLoc;
    }

    public void notifyBotDied(PvpBot bot) {
        int corpseTicks = plugin.getConfig().getInt("bot.death-corpse-ticks", 20);
        int respawnDelay = plugin.getConfig().getInt("bot.respawn-delay-ticks", 40);
        bot.markDied(corpseTicks, respawnDelay);
    }

    public void syncAllBotsToViewer(Player viewer) {
        for (PvpBot bot : botsByOwner.values()) {
            if (!bot.isAwaitingRespawn() && bot.getBridge().isAlive()) {
                bot.getBridge().syncViewer(viewer);
            }
        }
    }

    public void removeBot(UUID ownerId) {
        PvpBot old = botsByOwner.remove(ownerId);
        if (old != null) {
            if (old.getBotEntityId() != null) botsByEntityId.remove(old.getBotEntityId());
            old.despawn();
        }
    }

    public PvpBot getBot(UUID ownerId) { return botsByOwner.get(ownerId); }
    public PvpBot getBotByEntityId(UUID entityId) { return botsByEntityId.get(entityId); }
    public boolean shouldClearDropsOnBotDeath() { return plugin.getConfig().getBoolean("bot.clear-drops-on-bot-death", true); }
}
