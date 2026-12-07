package dev.pvpai;

import dev.pvpai.command.PvpBotCommand;
import dev.pvpai.core.BotManager;
import dev.pvpai.core.CombatEventListener;
import dev.pvpai.gui.PvpGuiManager;
import dev.pvpai.kit.KitManager;
import dev.pvpai.style.GameplayProfileImporter;
import dev.pvpai.style.PlayerStyleManager;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public class PvpAiPlugin extends JavaPlugin {
    private BotManager botManager;
    private GameplayProfileImporter importer;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        KitManager kitManager = new KitManager(this);
        PlayerStyleManager styleManager = new PlayerStyleManager(this);
        this.importer = new GameplayProfileImporter(this, styleManager);
        this.botManager = new BotManager(this, kitManager, styleManager);
        PvpGuiManager guiManager = new PvpGuiManager(this, botManager, kitManager, styleManager, importer);
        CombatEventListener combatListener = new CombatEventListener(this, botManager);

        getServer().getPluginManager().registerEvents(guiManager, this);
        getServer().getPluginManager().registerEvents(combatListener, this);
        getServer().getPluginManager().registerEvents(importer, this);

        PluginCommand cmd = getCommand("pvpbot");
        if (cmd != null) {
            PvpBotCommand executor = new PvpBotCommand(guiManager, botManager, kitManager, styleManager, importer);
            cmd.setExecutor(executor);
            cmd.setTabCompleter(executor);
        } else {
            getLogger().severe("Command 'pvpbot' missing from plugin.yml!");
        }

        importer.start();
        botManager.start();
        getLogger().info("PvpAiTrainer enabled. Use /pvpbot in-game to open the trainer GUI.");
    }

    @Override
    public void onDisable() {
        if (importer != null) {
            importer.shutdown();
        }
        if (botManager != null) {
            botManager.shutdown();
        }
    }
}
