package dev.pvpai.core;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

public class CombatEventListener implements Listener {
    private final JavaPlugin plugin;
    private final BotManager botManager;

    public CombatEventListener(JavaPlugin plugin, BotManager botManager) {
        this.plugin = plugin;
        this.botManager = botManager;
    }

    @EventHandler
    public void onBotDamaged(EntityDamageByEntityEvent event) {
        PvpBot bot = botManager.getBotByEntityId(event.getEntity().getUniqueId());
        if (bot == null) return;
        bot.getOpponentModel().onBotHit();
        bot.getStats().recordHitTaken();
    }

    @EventHandler
    public void onBotDeath(EntityDeathEvent event) {
        PvpBot bot = botManager.getBotByEntityId(event.getEntity().getUniqueId());
        if (bot == null) return;

        bot.getStats().losses++;
        if (botManager.shouldClearDropsOnBotDeath()) {
            event.getDrops().clear();
            event.setDroppedExp(0);
        }

        Player owner = Bukkit.getPlayer(bot.getOwnerId());
        if (owner != null && owner.isOnline()) {
            String suffix = bot.getConfig().isAutoRespawn() ? " Respawning shortly..." : "";
            owner.sendMessage(Component.text(
                    "You defeated " + bot.getConfig().getBotName()
                            + " [" + bot.getConfig().getTier().label
                            + " + " + bot.getStyle().getDisplayName() + "]!" + suffix,
                    NamedTextColor.GOLD));
        }

        // Preserve stats and play death animation before auto-respawn or despawn
        botManager.notifyBotDied(bot);
    }

    @EventHandler
    public void onOwnerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        PvpBot bot = botManager.getBot(player.getUniqueId());
        if (bot == null) return;
        bot.getStats().wins++;
        player.sendMessage(Component.text(
                bot.getConfig().getBotName() + " [" + bot.getConfig().getTier().label
                        + " + " + bot.getStyle().getDisplayName() + "] won the round.",
                NamedTextColor.RED));
    }

    @EventHandler
    public void onViewerJoin(PlayerJoinEvent event) {
        Player viewer = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (viewer.isOnline()) botManager.syncAllBotsToViewer(viewer);
        }, 10L);
    }

    @EventHandler
    public void onViewerChangedWorld(PlayerChangedWorldEvent event) {
        Player viewer = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (viewer.isOnline()) botManager.syncAllBotsToViewer(viewer);
        }, 5L);
    }

    @EventHandler
    public void onOwnerQuit(PlayerQuitEvent event) {
        botManager.removeBot(event.getPlayer().getUniqueId());
    }
}
