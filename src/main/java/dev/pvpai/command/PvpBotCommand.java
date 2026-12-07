package dev.pvpai.command;

import dev.pvpai.core.BotManager;
import dev.pvpai.gui.PvpGuiManager;
import dev.pvpai.kit.KitManager;
import dev.pvpai.model.BotConfig;
import dev.pvpai.style.GameplayProfileImporter;
import dev.pvpai.style.PlayerStyleManager;
import dev.pvpai.style.PlayerStyleProfile;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class PvpBotCommand implements CommandExecutor, TabCompleter {
    private final PvpGuiManager gui;
    private final BotManager botManager;
    private final KitManager kitManager;
    private final PlayerStyleManager styleManager;
    private final GameplayProfileImporter importer;

    public PvpBotCommand(PvpGuiManager gui, BotManager botManager, KitManager kitManager,
                         PlayerStyleManager styleManager, GameplayProfileImporter importer) {
        this.gui = gui;
        this.botManager = botManager;
        this.kitManager = kitManager;
        this.styleManager = styleManager;
        this.importer = importer;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("This command can only be used in-game.");
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("gui")) {
            gui.openMainMenu(p);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "spawn" -> {
                BotConfig cfg = gui.draft(p).copy();
                if (args.length >= 2) {
                    cfg.setBotName(args[1]);
                    gui.draft(p).setBotName(args[1]);
                }
                botManager.spawnBot(p, cfg);
                return true;
            }
            case "respawn" -> {
                if (!botManager.respawnActiveBot(p)) {
                    p.sendMessage(Component.text("You don't have an active bot. Use /pvpbot spawn.", NamedTextColor.YELLOW));
                }
                return true;
            }
            case "remove" -> {
                botManager.removeBot(p.getUniqueId());
                p.sendMessage(Component.text("Removed your active bot.", NamedTextColor.RED));
                return true;
            }
            case "stats" -> {
                gui.openStatsMenu(p);
                return true;
            }
            case "kit" -> handleKitCommand(p, args);
            case "style" -> handleStyleCommand(p, args);
            default -> gui.openMainMenu(p);
        }
        return true;
    }

    private void handleKitCommand(Player p, String[] args) {
        if (args.length < 2) {
            p.sendMessage(Component.text("Usage: /pvpbot kit <copy <name>|list|give <name>|delete <name>>", NamedTextColor.YELLOW));
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "list" -> p.sendMessage(Component.text("Saved kits: " + String.join(", ", kitManager.getKitNames()), NamedTextColor.AQUA));
            case "copy" -> {
                if (args.length < 3) {
                    p.sendMessage(Component.text("Usage: /pvpbot kit copy <name>", NamedTextColor.YELLOW));
                    return;
                }
                KitManager.BotKit kit = kitManager.saveFromPlayer(args[2], p);
                gui.draft(p).setKitName(kit.name());
                p.sendMessage(Component.text("Saved inventory, armor, offhand, enchants & effects as kit: " + kit.name(), NamedTextColor.GREEN));
            }
            case "give" -> {
                if (args.length < 3) {
                    p.sendMessage(Component.text("Usage: /pvpbot kit give <name>", NamedTextColor.YELLOW));
                    return;
                }
                if (kitManager.equipKitToPlayer(args[2], p)) {
                    p.sendMessage(Component.text("Equipped kit: " + args[2], NamedTextColor.GREEN));
                } else {
                    p.sendMessage(Component.text("Kit not found: " + args[2], NamedTextColor.RED));
                }
            }
            case "delete" -> {
                if (args.length < 3) {
                    p.sendMessage(Component.text("Usage: /pvpbot kit delete <name>", NamedTextColor.YELLOW));
                    return;
                }
                if (kitManager.deleteKit(args[2])) {
                    p.sendMessage(Component.text("Deleted kit: " + args[2], NamedTextColor.RED));
                } else {
                    p.sendMessage(Component.text("Cannot delete built-in or missing kit: " + args[2], NamedTextColor.YELLOW));
                }
            }
            default -> {
                KitManager.BotKit kit = kitManager.saveFromPlayer(args[1], p);
                gui.draft(p).setKitName(kit.name());
                p.sendMessage(Component.text("Saved kit: " + kit.name(), NamedTextColor.GREEN));
            }
        }
    }

    private void handleStyleCommand(Player p, String[] args) {
        if (args.length < 2) {
            gui.openStyleManagerMenu(p, null);
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "list" -> {
                p.sendMessage(Component.text("Player Styles:", NamedTextColor.LIGHT_PURPLE));
                for (PlayerStyleProfile s : styleManager.getAllProfiles()) {
                    p.sendMessage(Component.text(" - " + s.getId() + " (" + s.getDisplayName() + ") [" + s.getSourceMethod() + "]", NamedTextColor.AQUA));
                }
            }
            case "create" -> {
                if (args.length < 3) {
                    p.sendMessage(Component.text("Usage: /pvpbot style create <Profile Name>", NamedTextColor.YELLOW));
                    return;
                }
                String name = joinArgs(args, 2);
                PlayerStyleProfile s = styleManager.createManualProfile(name);
                gui.draft(p).setPlayerStyleId(s.getId());
                p.sendMessage(Component.text("Created manual Player Style: " + s.getDisplayName(), NamedTextColor.GREEN));
                gui.openStyleEditorMenu(p, s.getId(), null);
            }
            case "edit" -> {
                String id = args.length >= 3 ? args[2] : gui.draft(p).getPlayerStyleId();
                if (!styleManager.exists(id)) {
                    p.sendMessage(Component.text("Style not found: " + id, NamedTextColor.RED));
                    return;
                }
                gui.openStyleEditorMenu(p, id, null);
            }
            case "duplicate" -> {
                if (args.length < 4) {
                    p.sendMessage(Component.text("Usage: /pvpbot style duplicate <sourceId> <New Name>", NamedTextColor.YELLOW));
                    return;
                }
                String newName = joinArgs(args, 3);
                PlayerStyleProfile copy = styleManager.duplicateProfile(args[2], newName);
                gui.draft(p).setPlayerStyleId(copy.getId());
                p.sendMessage(Component.text("Duplicated style as: " + copy.getDisplayName() + " (" + copy.getId() + ")", NamedTextColor.GREEN));
            }
            case "delete" -> {
                if (args.length < 3) {
                    p.sendMessage(Component.text("Usage: /pvpbot style delete <styleId>", NamedTextColor.YELLOW));
                    return;
                }
                if (styleManager.deleteProfile(args[2])) {
                    p.sendMessage(Component.text("Deleted Player Style: " + args[2], NamedTextColor.RED));
                } else {
                    p.sendMessage(Component.text("Cannot delete 'default' or unknown style.", NamedTextColor.YELLOW));
                }
            }
            case "record" -> {
                if (args.length < 3) {
                    p.sendMessage(Component.text("Usage: /pvpbot style record <ProfileName> [seconds] [targetPlayer]", NamedTextColor.YELLOW));
                    return;
                }
                String name = args[2];
                int seconds = 30;
                Player subject = p;
                if (args.length >= 4) {
                    try { seconds = Integer.parseInt(args[3]); } catch (NumberFormatException ignored) {}
                }
                if (args.length >= 5) {
                    Player found = Bukkit.getPlayerExact(args[4]);
                    if (found != null) subject = found;
                }
                importer.startLiveRecording(p, subject, name, seconds);
            }
            case "stoprecord" -> {
                PlayerStyleProfile prof = importer.stopLiveRecording(p.getUniqueId());
                if (prof != null) {
                    gui.draft(p).setPlayerStyleId(prof.getId());
                    p.sendMessage(Component.text("Compiled Player Style: " + prof.getDisplayName(), NamedTextColor.GREEN));
                } else {
                    p.sendMessage(Component.text("No active gameplay recording for you.", NamedTextColor.YELLOW));
                }
            }
            case "import" -> {
                if (args.length < 4) {
                    p.sendMessage(Component.text("Usage: /pvpbot style import <filename.json|csv> <Profile Name>", NamedTextColor.YELLOW));
                    p.sendMessage(Component.text("Place files in plugins/PvpAiTrainer/imports/ (generated via tools/analyze_footage.py).", NamedTextColor.GRAY));
                    return;
                }
                String fileName = args[2];
                String profileName = joinArgs(args, 3);
                try {
                    PlayerStyleProfile imported = importer.importFromFile(fileName, profileName);
                    gui.draft(p).setPlayerStyleId(imported.getId());
                    p.sendMessage(Component.text("Imported Player Style '" + imported.getDisplayName()
                            + "' from " + fileName + " [" + imported.getSourceMethod() + "].", NamedTextColor.GREEN));
                } catch (IOException ex) {
                    p.sendMessage(Component.text("Import failed: " + ex.getMessage(), NamedTextColor.RED));
                }
            }
            default -> gui.openStyleManagerMenu(p, null);
        }
    }

    private String joinArgs(String[] args, int startIdx) {
        return String.join(" ", Arrays.copyOfRange(args, startIdx, args.length));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return filter(List.of("gui", "spawn", "respawn", "remove", "stats", "kit", "style"), args[0]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("kit")) {
            return filter(List.of("copy", "list", "give", "delete"), args[1]);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("kit")
                && (args[1].equalsIgnoreCase("give") || args[1].equalsIgnoreCase("delete"))) {
            return filter(kitManager.getKitNames(), args[2]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("style")) {
            return filter(List.of("list", "create", "edit", "duplicate", "delete", "record", "stoprecord", "import"), args[1]);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("style")) {
            if (args[1].equalsIgnoreCase("edit") || args[1].equalsIgnoreCase("duplicate") || args[1].equalsIgnoreCase("delete")) {
                return filter(styleManager.getProfileIds(), args[2]);
            }
            if (args[1].equalsIgnoreCase("import")) {
                return filter(importer.listImportableFiles(), args[2]);
            }
        }
        return List.of();
    }

    private List<String> filter(List<String> options, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        return options.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(lower)).toList();
    }
}
