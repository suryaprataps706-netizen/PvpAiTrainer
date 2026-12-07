package dev.pvpai.gui;

import dev.pvpai.core.BotManager;
import dev.pvpai.core.PvpBot;
import dev.pvpai.kit.KitManager;
import dev.pvpai.model.BotConfig;
import dev.pvpai.model.BotStats;
import dev.pvpai.model.Tier;
import dev.pvpai.model.TierProfile;
import dev.pvpai.style.GameplayProfileImporter;
import dev.pvpai.style.PlayerStyleManager;
import dev.pvpai.style.PlayerStyleProfile;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PvpGuiManager implements Listener {
    private enum MenuType {
        MAIN, SPAWN_BY_NAME, SPAWN_CONFIG, TIER_SELECT, STYLE_MANAGER, STYLE_EDITOR, KIT_MANAGER, STATS
    }

    private enum ChatPromptType {
        BOT_NAME_CONFIG, PLAYER_USERNAME_SPAWN, NEW_STYLE_NAME, DUPLICATE_STYLE_NAME, RECORD_STYLE_NAME, NEW_KIT_NAME
    }

    private record PendingPrompt(ChatPromptType type, String extraId) {}

    private record MenuHolder(MenuType type, String contextId, MenuType returnMenu) implements InventoryHolder {
        @Override
        public Inventory getInventory() { return null; }
    }

    private final JavaPlugin plugin;
    private final BotManager botManager;
    private final KitManager kitManager;
    private final PlayerStyleManager styleManager;
    private final GameplayProfileImporter importer;

    private final Map<UUID, BotConfig> playerDrafts = new ConcurrentHashMap<>();
    private final Map<UUID, PendingPrompt> pendingChatPrompts = new ConcurrentHashMap<>();

    public PvpGuiManager(JavaPlugin plugin, BotManager botManager, KitManager kitManager,
                         PlayerStyleManager styleManager, GameplayProfileImporter importer) {
        this.plugin = plugin;
        this.botManager = botManager;
        this.kitManager = kitManager;
        this.styleManager = styleManager;
        this.importer = importer;
    }

    public BotConfig draft(Player p) {
        return playerDrafts.computeIfAbsent(
                p.getUniqueId(),
                k -> BotConfig.fromPluginConfig(plugin.getConfig())
        );
    }

    public void openMainMenu(Player p) {
        BotConfig cfg = draft(p);
        PlayerStyleProfile style = styleManager.getProfile(cfg.getPlayerStyleId());
        Inventory inv = Bukkit.createInventory(new MenuHolder(MenuType.MAIN, null, null), 36,
                Component.text("PvP AI Trainer", NamedTextColor.AQUA, TextDecoration.BOLD));
        fillBorder(inv);

        inv.setItem(10, icon(Material.LIME_DYE, "Spawn Bot (Quick)", NamedTextColor.GREEN,
                "Immediately spawns bot with current settings",
                "Name: " + cfg.getBotName(),
                "Tier + Style: " + cfg.getTier().label + " + " + style.getDisplayName()));
        inv.setItem(11, icon(Material.PLAYER_HEAD, "Spawn by Player Name", NamedTextColor.AQUA,
                "Enter any Minecraft username (e.g. ItzRealMe, Swight, Coldified)",
                "Pair with Tier (LT5-HT1) + custom Player Style",
                "Note: Username sets name/skin; playstyle comes from your Style profile"));
        inv.setItem(12, icon(Material.RED_DYE, "Remove Bot", NamedTextColor.RED,
                "Despawn your active training bot"));
        inv.setItem(13, icon(Material.DIAMOND_SWORD, "Combat Mode: " + cfg.getCombatMode().displayName, NamedTextColor.GOLD,
                "Click to cycle Crystal UHC / Sword / Spear / Mace"));
        inv.setItem(14, icon(Material.NETHER_STAR, "Player Tier: " + cfg.getTier().label, NamedTextColor.YELLOW,
                "Click to select from LT5 through HT1"));
        inv.setItem(15, icon(Material.WRITABLE_BOOK, "Player Styles: " + style.getDisplayName(), NamedTextColor.LIGHT_PURPLE,
                "Create, Edit, Duplicate, Delete, Record or Import styles",
                "Controls movement, strafing, aim, CPS, crystal & defensive tendencies"));
        inv.setItem(16, icon(Material.CHEST, "Bot Kits: " + cfg.getKitName(), NamedTextColor.AQUA,
                "Open Kit Manager (Select / Copy Inventory / Equip / Delete)"));
        inv.setItem(20, icon(Material.EXPERIENCE_BOTTLE, "Quick Difficulty Preset", NamedTextColor.LIGHT_PURPLE,
                "Cycles Tier and syncs Aim Quality + 1.0x Reaction"));
        inv.setItem(22, icon(Material.BOOK, "View Bot Statistics", NamedTextColor.GOLD,
                "Accuracy, Combos, Crystals, Lunges, Charges, Smashes"));
        inv.setItem(24, icon(Material.COMPARATOR, "Advanced Bot Settings", NamedTextColor.WHITE,
                "Configure Name, Aim Quality, Reaction, Aggression, Movement, Auto-Respawn"));

        p.openInventory(inv);
    }

    /**
     * Dedicated Spawn by Player Name menu with all 6 requested controls:
     * 1. Username input  2. Combat Mode  3. Player Tier  4. Player Style  5. Kit  6. Spawn Bot
     */
    public void openSpawnByNameMenu(Player p) {
        BotConfig cfg = draft(p);
        PlayerStyleProfile style = styleManager.getProfile(cfg.getPlayerStyleId());
        Inventory inv = Bukkit.createInventory(new MenuHolder(MenuType.SPAWN_BY_NAME, null, MenuType.MAIN), 36,
                Component.text("Spawn by Player Name", NamedTextColor.AQUA, TextDecoration.BOLD));
        fillBorder(inv);

        inv.setItem(10, icon(Material.NAME_TAG, "1. Minecraft Username: " + cfg.getBotName(), NamedTextColor.WHITE,
                "Click to enter a Minecraft player name in chat",
                "Examples: ItzRealMe, Swight, Coldified",
                "Loads public skin where available (never claims private data)"));
        inv.setItem(11, icon(Material.DIAMOND_SWORD, "2. Combat Mode: " + cfg.getCombatMode().displayName, NamedTextColor.GOLD,
                "Click to cycle Crystal UHC / Sword / Spear / Mace"));
        inv.setItem(12, icon(Material.NETHER_STAR, "3. Player Tier: " + cfg.getTier().label, NamedTextColor.YELLOW,
                "Controls overall skill ceiling (LT5 through HT1)",
                "Click to select Tier"));
        inv.setItem(13, icon(Material.WRITABLE_BOOK, "4. Player Style: " + style.getDisplayName(), NamedTextColor.LIGHT_PURPLE,
                "Controls combat tendencies & preferences",
                "Source: " + style.getSourceMethod(),
                "Left-Click: Cycle styles | Right-Click: Open Style Manager"));
        inv.setItem(14, icon(Material.ANVIL, "Create/Edit '" + cfg.getBotName() + " Style'", NamedTextColor.YELLOW,
                "Creates or opens a custom profile named '" + cfg.getBotName() + " Style'",
                "Configure manually or import recorded gameplay data"));
        inv.setItem(15, icon(Material.CHEST, "5. Kit: " + cfg.getKitName(), NamedTextColor.AQUA,
                "Left-Click: Cycle kits | Right-Click: Copy YOUR inventory"));

        inv.setItem(22, icon(Material.EMERALD_BLOCK, "6. SPAWN BOT", NamedTextColor.GREEN,
                "Spawns: " + cfg.getBotName(),
                "Pairing: " + style.getDisplayName() + " + " + cfg.getTier().label,
                "Mode: " + cfg.getCombatMode().displayName + " | Kit: " + cfg.getKitName()));
        inv.setItem(31, icon(Material.ARROW, "Back to Main Menu", NamedTextColor.GRAY));

        p.openInventory(inv);
    }

    public void openSpawnConfigMenu(Player p) {
        BotConfig cfg = draft(p);
        PlayerStyleProfile style = styleManager.getProfile(cfg.getPlayerStyleId());
        Inventory inv = Bukkit.createInventory(new MenuHolder(MenuType.SPAWN_CONFIG, null, MenuType.MAIN), 45,
                Component.text("Advanced Bot Settings", NamedTextColor.GREEN, TextDecoration.BOLD));
        fillBorder(inv);

        inv.setItem(10, icon(Material.NAME_TAG, "1. Bot Name: " + cfg.getBotName(), NamedTextColor.WHITE,
                "Click to enter a new name in chat"));
        inv.setItem(11, icon(Material.END_CRYSTAL, "2. Combat Mode: " + cfg.getCombatMode().displayName, NamedTextColor.GOLD,
                "Click to cycle combat mode"));
        inv.setItem(12, icon(Material.NETHER_STAR, "3. Player Tier: " + cfg.getTier().label, NamedTextColor.YELLOW,
                "Decision-making & skill ceiling"));
        inv.setItem(13, icon(Material.CHEST, "4. Kit: " + cfg.getKitName(), NamedTextColor.AQUA,
                "Left-Click: Cycle | Right-Click: Copy Yours"));
        inv.setItem(14, icon(Material.BLAZE_POWDER, "5. Aggression: " + Math.round(cfg.getAggression() * 100) + "%", NamedTextColor.RED,
                "Left-Click: +10% | Right-Click: -10%"));
        inv.setItem(15, icon(Material.SPYGLASS, "6. Aim Quality: " + cfg.getAimQuality().label, NamedTextColor.LIGHT_PURPLE,
                "Independent of Combat Tier",
                "Left-Click: Next | Right-Click: Previous"));
        inv.setItem(16, icon(Material.CLOCK, "7. Reaction Speed: " + String.format("%.2fx", cfg.getReactionMultiplier()), NamedTextColor.GREEN,
                "Left-Click: Faster (-0.1x) | Right-Click: Slower (+0.1x)"));
        inv.setItem(19, icon(Material.LEATHER_BOOTS, "8. Movement: " + cfg.getMovementStyle().displayName, NamedTextColor.AQUA,
                "Click to cycle movement style"));
        inv.setItem(20, icon(Material.WRITABLE_BOOK, "9. Player Style: " + style.getDisplayName(), NamedTextColor.LIGHT_PURPLE,
                "Left-Click: Cycle | Right-Click: Manage/Edit Styles"));
        inv.setItem(21, icon(cfg.isAutoRespawn() ? Material.TOTEM_OF_UNDYING : Material.BARRIER,
                "10. Auto-Respawn: " + (cfg.isAutoRespawn() ? "ON" : "OFF"),
                cfg.isAutoRespawn() ? NamedTextColor.GREEN : NamedTextColor.RED,
                "Click to toggle automatic respawn after bot death"));

        inv.setItem(25, icon(Material.EMERALD_BLOCK, "CONFIRM & SPAWN BOT", NamedTextColor.GREEN,
                "Spawns " + cfg.getBotName() + " [" + cfg.getTier().label + " + " + style.getDisplayName() + "]"));
        inv.setItem(40, icon(Material.ARROW, "Back to Main Menu", NamedTextColor.GRAY));

        p.openInventory(inv);
    }

    public void openTierSelectMenu(Player p, MenuType returnTo) {
        Inventory inv = Bukkit.createInventory(new MenuHolder(MenuType.TIER_SELECT, null, returnTo), 27,
                Component.text("Select Player Tier (LT5 to HT1)", NamedTextColor.YELLOW, TextDecoration.BOLD));
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21};
        Tier[] tiers = Tier.values();
        for (int i = 0; i < tiers.length; i++) {
            Tier t = tiers[i];
            TierProfile pr = TierProfile.of(t);
            inv.setItem(slots[i], icon(Material.NETHER_STAR, t.label, NamedTextColor.GOLD,
                    "Reaction: " + pr.reactionMinMs() + "-" + pr.reactionMaxMs() + "ms",
                    "CPS: ~" + pr.cpsMean(),
                    "Prediction: " + Math.round(pr.predictionSkill() * 100) + "%",
                    "Mistake Rate: " + Math.round(pr.mistakeChance() * 100) + "%"));
        }
        inv.setItem(26, icon(Material.ARROW, "Back", NamedTextColor.GRAY));
        p.openInventory(inv);
    }

    public void openStyleManagerMenu(Player p, MenuType returnTo) {
        BotConfig cfg = draft(p);
        Inventory inv = Bukkit.createInventory(new MenuHolder(MenuType.STYLE_MANAGER, null, returnTo), 54,
                Component.text("Player Style Profiles", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD));
        fillBorder(inv);

        List<PlayerStyleProfile> all = styleManager.getAllProfiles();
        int[] contentSlots = {
                10, 11, 12, 13, 14, 15, 16,
                19, 20, 21, 22, 23, 24, 25,
                28, 29, 30, 31, 32, 33, 34
        };
        for (int i = 0; i < Math.min(all.size(), contentSlots.length); i++) {
            PlayerStyleProfile st = all.get(i);
            boolean selected = st.getId().equals(cfg.getPlayerStyleId());
            inv.setItem(contentSlots[i], icon(
                    selected ? Material.ENCHANTED_BOOK : Material.BOOK,
                    (selected ? "[ACTIVE] " : "") + st.getDisplayName(),
                    selected ? NamedTextColor.GREEN : NamedTextColor.YELLOW,
                    "Source: " + st.getSourceMethod(),
                    "Aim Smooth: " + Math.round(st.getAimSmoothness() * 100) + "% | CPS: " + st.getCpsMultiplier() + "x",
                    "Strafe: " + st.getStrafeFrequency() + "x | Def: " + Math.round(st.getDefensiveTendency() * 100) + "%",
                    "Left-Click: Select | Right-Click: Edit",
                    "Shift-Left: Duplicate | Shift-Right: Delete"));
        }

        inv.setItem(38, icon(Material.ANVIL, "Method A: Create Manual Style", NamedTextColor.GREEN,
                "Enter a name (e.g. 'ItzRealMe Style') and tune all 11 behaviors"));
        boolean rec = importer.isRecording(p.getUniqueId());
        inv.setItem(40, icon(rec ? Material.REDSTONE_BLOCK : Material.CLOCK,
                rec ? "STOP Live Gameplay Recording" : "Method B: Record Live Gameplay",
                rec ? NamedTextColor.RED : NamedTextColor.AQUA,
                rec ? "Click to finish recording and compile your Player Style"
                        : "Records 30s of your PvP combat to approximate a style"));
        inv.setItem(42, icon(Material.HOPPER, "Method B: Import Footage / Telemetry", NamedTextColor.GOLD,
                "Shows available files in plugins/PvpAiTrainer/imports/",
                "Use tools/analyze_footage.py + /pvpbot style import"));
        inv.setItem(49, icon(Material.ARROW, "Back", NamedTextColor.GRAY));

        p.openInventory(inv);
    }

    public void openStyleEditorMenu(Player p, String styleId, MenuType returnTo) {
        PlayerStyleProfile s = styleManager.getProfile(styleId);
        Inventory inv = Bukkit.createInventory(new MenuHolder(MenuType.STYLE_EDITOR, s.getId(), returnTo), 54,
                Component.text("Edit Style: " + s.getDisplayName(), NamedTextColor.YELLOW, TextDecoration.BOLD));
        fillBorder(inv);

        inv.setItem(10, icon(Material.ARROW, "1. Spacing Bias: " + String.format("%+.2f", s.getSpacingBias()), NamedTextColor.AQUA,
                "Movement distance preference (-0.45 close .. +0.45 far)", "Left: +0.05 | Right: -0.05"));
        inv.setItem(11, icon(Material.FEATHER, "2. Crit Jump Bias: " + Math.round(s.getCritJumpBias() * 100) + "%", NamedTextColor.AQUA,
                "Grounded combos (0%) vs heavy crit-fishing (100%)", "Left: +10% | Right: -10%"));
        inv.setItem(12, icon(Material.SUGAR, "3. Strafe Frequency: " + String.format("%.2fx", s.getStrafeFrequency()), NamedTextColor.GREEN,
                "How frequently bot switches A/D strafe direction", "Left: +0.10x | Right: -0.10x"));
        inv.setItem(13, icon(Material.COMPASS, "4. Strafe Side: " + s.describeDirectionBias(), NamedTextColor.GREEN,
                "Preferred strafing direction", "Left: More Right | Right: More Left"));
        inv.setItem(14, icon(Material.FLINT, "5. CPS Pattern: " + String.format("%.2fx", s.getCpsMultiplier()), NamedTextColor.GOLD,
                "Scales Tier CPS rhythm (0.75x - 1.30x)", "Left: +0.05x | Right: -0.05x"));
        inv.setItem(15, icon(Material.SPYGLASS, "6. Aim Smoothness: " + Math.round(s.getAimSmoothness() * 100) + "%", NamedTextColor.LIGHT_PURPLE,
                "Low = snappy flicks | High = silky continuous tracking", "Left: +10% | Right: -10%"));
        inv.setItem(16, icon(Material.CLOCK, "7. Reaction Bias: " + String.format("%.2fx", s.getReactionBias()), NamedTextColor.LIGHT_PURPLE,
                "Tendency modifier on top of Tier reaction time", "Left: Faster (-0.05x) | Right: Slower (+0.05x)"));

        inv.setItem(19, icon(Material.END_CRYSTAL, "8. Crystal vs Anchor: " + Math.round(s.getCrystalPreference() * 100) + "%", NamedTextColor.LIGHT_PURPLE,
                "0% = Anchor-heavy | 100% = Crystal-heavy", "Left: +10% | Right: -10%"));
        inv.setItem(20, icon(Material.TNT, "9. Crystal Aggression: " + Math.round(s.getCrystalAggression() * 100) + "%", NamedTextColor.RED,
                "Boldness for self-damage trades & hit-crystalling", "Left: +10% | Right: -10%"));
        inv.setItem(21, icon(Material.TOTEM_OF_UNDYING, "10. Totem Priority: " + Math.round(s.getTotemPriority() * 100) + "%", NamedTextColor.YELLOW,
                "Offhand totem urgency & double-handing backup totems", "Left: +10% | Right: -10%"));
        inv.setItem(22, icon(Material.DIAMOND_SWORD, "11. S-Tap Ratio: " + Math.round(s.getSTapRatio() * 100) + "%", NamedTextColor.GOLD,
                "0% = Pure W-tap | 100% = Heavy S-tap combo resets", "Left: +10% | Right: -10%"));
        inv.setItem(23, icon(Material.BLAZE_ROD, "12. Combo Commitment: " + Math.round(s.getComboCommitment() * 100) + "%", NamedTextColor.GOLD,
                "How relentlessly bot holds combos & spear charges", "Left: +10% | Right: -10%"));
        inv.setItem(24, icon(Material.DIAMOND_AXE, "13. Weapon Switch: " + Math.round(s.getWeaponSwitchEagerness() * 100) + "%", NamedTextColor.AQUA,
                "Axe-vs-shield, Spear-to-Sword, Wind Burst swaps", "Left: +10% | Right: -10%"));
        inv.setItem(25, icon(Material.BLAZE_POWDER, "14. Aggression Offset: " + String.format("%+.0f%%", s.getAggressionOffset() * 100), NamedTextColor.RED,
                "Shifts combat push aggression (-30% .. +30%)", "Left: +5% | Right: -5%"));
        inv.setItem(28, icon(Material.SHIELD, "15. Defensive Tendency: " + Math.round(s.getDefensiveTendency() * 100) + "%", NamedTextColor.BLUE,
                "Shield flashing, gapple HP threshold, pearl escapes", "Left: +10% | Right: -10%"));

        inv.setItem(39, icon(Material.PAPER, "Duplicate Style", NamedTextColor.AQUA,
                "Clone this profile under a new custom name"));
        inv.setItem(41, icon(Material.LIME_WOOL, "Select & Save", NamedTextColor.GREEN,
                "Assign '" + s.getDisplayName() + "' to your bot and return"));
        if (!"default".equals(s.getId())) {
            inv.setItem(43, icon(Material.BARRIER, "Delete Style", NamedTextColor.RED,
                    "Permanently delete this custom profile"));
        }
        inv.setItem(49, icon(Material.ARROW, "Back to Styles", NamedTextColor.GRAY));

        p.openInventory(inv);
    }

    public void openKitManagerMenu(Player p, MenuType returnTo) {
        BotConfig cfg = draft(p);
        Inventory inv = Bukkit.createInventory(new MenuHolder(MenuType.KIT_MANAGER, null, returnTo), 45,
                Component.text("Kit Manager", NamedTextColor.AQUA, TextDecoration.BOLD));
        fillBorder(inv);

        List<String> kitNames = kitManager.getKitNames();
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        for (int i = 0; i < Math.min(kitNames.size(), slots.length); i++) {
            String name = kitNames.get(i);
            boolean active = name.equalsIgnoreCase(cfg.getKitName());
            inv.setItem(slots[i], icon(
                    active ? Material.ENDER_CHEST : Material.CHEST,
                    (active ? "[SELECTED] " : "") + name,
                    active ? NamedTextColor.GREEN : NamedTextColor.AQUA,
                    "Left-Click: Select for Bot",
                    "Right-Click: Equip Kit to YOURSELF",
                    name.startsWith("default_") ? "Built-in starter kit" : "Shift-Right: Delete custom kit"));
        }

        inv.setItem(30, icon(Material.ANVIL, "Copy YOUR Current Inventory", NamedTextColor.GREEN,
                "Saves inventory, armor, offhand, hotbar, enchants & potion effects",
                "Click to name your new kit in chat"));
        inv.setItem(32, icon(Material.LIME_DYE, "Quick Copy (" + p.getName() + "_kit)", NamedTextColor.YELLOW,
                "One-click save & assign your exact loadout to the bot"));
        inv.setItem(40, icon(Material.ARROW, "Back", NamedTextColor.GRAY));
        p.openInventory(inv);
    }

    public void openStatsMenu(Player p) {
        Inventory inv = Bukkit.createInventory(new MenuHolder(MenuType.STATS, null, MenuType.MAIN), 27,
                Component.text("Active Bot Statistics", NamedTextColor.GOLD, TextDecoration.BOLD));
        PvpBot bot = botManager.getBot(p.getUniqueId());
        if (bot == null) {
            inv.setItem(13, icon(Material.BARRIER, "No Active Bot", NamedTextColor.RED, "Spawn a bot first."));
        } else {
            BotStats s = bot.getStats();
            inv.setItem(11, icon(Material.IRON_SWORD, "Melee & Aim", NamedTextColor.AQUA,
                    "Bot: " + bot.getConfig().getBotName() + " [" + bot.getConfig().getTier().label + "]",
                    "Style: " + bot.getStyle().getDisplayName(),
                    "Hits: " + s.hitsLanded + " / " + s.swings,
                    String.format("Accuracy: %.1f%%", s.accuracyPercent()),
                    "Crits: " + s.critsLanded + " | Max Combo: " + s.maxCombo,
                    "Hits Taken: " + s.hitsTaken));
            inv.setItem(13, icon(Material.END_CRYSTAL, "Crystal & Anchor", NamedTextColor.LIGHT_PURPLE,
                    "Crystals Placed: " + s.crystalsPlaced,
                    "Crystals Detonated: " + s.crystalsDetonated,
                    "Anchors Detonated: " + s.anchorsDetonated,
                    "Totems Swapped: " + s.totemsSwapped));
            inv.setItem(15, icon(Material.MACE, "Spear, Mace & Record", NamedTextColor.YELLOW,
                    "Spear Lunges: " + s.spearLunges + " | Charges: " + s.spearCharges,
                    "Mace Smashes: " + s.maceSmashes,
                    "Bot Wins: " + s.wins + " | Losses: " + s.losses));
            inv.setItem(20, icon(Material.TOTEM_OF_UNDYING, "Respawn Bot Now", NamedTextColor.GREEN,
                    "Respawns bot with full HP and fresh kit"));
            inv.setItem(24, icon(Material.REDSTONE, "Reset Statistics", NamedTextColor.RED,
                    "Zeroes all combat counters for this bot"));
        }
        inv.setItem(22, icon(Material.ARROW, "Back", NamedTextColor.GRAY));
        p.openInventory(inv);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof MenuHolder) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (!(e.getInventory().getHolder() instanceof MenuHolder holder)) return;
        e.setCancelled(true);
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= e.getInventory().getSize()) return;

        BotConfig cfg = draft(p);
        MenuType ret = holder.returnMenu() != null ? holder.returnMenu() : MenuType.MAIN;

        switch (holder.type()) {
            case MAIN -> {
                switch (slot) {
                    case 10 -> { botManager.spawnBot(p, cfg.copy()); p.closeInventory(); }
                    case 11 -> openSpawnByNameMenu(p);
                    case 12 -> {
                        botManager.removeBot(p.getUniqueId());
                        p.sendMessage(Component.text("Bot removed.", NamedTextColor.RED));
                        p.closeInventory();
                    }
                    case 13 -> { cfg.setCombatMode(cfg.getCombatMode().next()); openMainMenu(p); }
                    case 14 -> openTierSelectMenu(p, MenuType.MAIN);
                    case 15 -> openStyleManagerMenu(p, MenuType.MAIN);
                    case 16 -> openKitManagerMenu(p, MenuType.MAIN);
                    case 20 -> {
                        cfg.setTier(cfg.getTier().next());
                        cfg.setAimQuality(cfg.getTier());
                        cfg.setReactionMultiplier(1.0);
                        openMainMenu(p);
                    }
                    case 22 -> openStatsMenu(p);
                    case 24 -> openSpawnConfigMenu(p);
                    default -> {}
                }
            }
            case SPAWN_BY_NAME -> {
                switch (slot) {
                    case 10 -> promptChat(p, ChatPromptType.PLAYER_USERNAME_SPAWN, null,
                            "Type a Minecraft username in chat (e.g. ItzRealMe, Swight, Coldified):");
                    case 11 -> { cfg.setCombatMode(cfg.getCombatMode().next()); openSpawnByNameMenu(p); }
                    case 12 -> openTierSelectMenu(p, MenuType.SPAWN_BY_NAME);
                    case 13 -> {
                        if (e.isRightClick()) openStyleManagerMenu(p, MenuType.SPAWN_BY_NAME);
                        else { cfg.setPlayerStyleId(styleManager.nextProfileId(cfg.getPlayerStyleId())); openSpawnByNameMenu(p); }
                    }
                    case 14 -> {
                        String targetName = cfg.getBotName() + " Style";
                        String normId = PlayerStyleProfile.normalizeId(targetName);
                        PlayerStyleProfile st = styleManager.exists(normId)
                                ? styleManager.getProfile(normId)
                                : styleManager.createManualProfile(targetName);
                        cfg.setPlayerStyleId(st.getId());
                        openStyleEditorMenu(p, st.getId(), MenuType.SPAWN_BY_NAME);
                    }
                    case 15 -> {
                        if (e.isRightClick()) {
                            String kitName = p.getName().toLowerCase(Locale.ROOT) + "_kit";
                            kitManager.saveFromPlayer(kitName, p);
                            cfg.setKitName(kitName);
                            p.sendMessage(Component.text("Copied your inventory to kit: " + kitName, NamedTextColor.GREEN));
                        } else {
                            cfg.setKitName(kitManager.nextKit(cfg.getKitName()));
                        }
                        openSpawnByNameMenu(p);
                    }
                    case 22 -> { botManager.spawnBot(p, cfg.copy()); p.closeInventory(); }
                    case 31 -> openMainMenu(p);
                    default -> {}
                }
            }
            case SPAWN_CONFIG -> {
                switch (slot) {
                    case 10 -> promptChat(p, ChatPromptType.BOT_NAME_CONFIG, null,
                            "Type the new bot name in chat (max 16 chars):");
                    case 11 -> { cfg.setCombatMode(cfg.getCombatMode().next()); openSpawnConfigMenu(p); }
                    case 12 -> openTierSelectMenu(p, MenuType.SPAWN_CONFIG);
                    case 13 -> {
                        if (e.isRightClick()) {
                            String kitName = p.getName().toLowerCase(Locale.ROOT) + "_kit";
                            kitManager.saveFromPlayer(kitName, p);
                            cfg.setKitName(kitName);
                            p.sendMessage(Component.text("Copied your inventory to kit: " + kitName, NamedTextColor.GREEN));
                        } else {
                            cfg.setKitName(kitManager.nextKit(cfg.getKitName()));
                        }
                        openSpawnConfigMenu(p);
                    }
                    case 14 -> { cfg.setAggression(cfg.getAggression() + (e.isRightClick() ? -0.1 : 0.1)); openSpawnConfigMenu(p); }
                    case 15 -> { cfg.setAimQuality(e.isRightClick() ? cfg.getAimQuality().previous() : cfg.getAimQuality().next()); openSpawnConfigMenu(p); }
                    case 16 -> { cfg.setReactionMultiplier(cfg.getReactionMultiplier() + (e.isRightClick() ? 0.1 : -0.1)); openSpawnConfigMenu(p); }
                    case 19 -> { cfg.setMovementStyle(cfg.getMovementStyle().next()); openSpawnConfigMenu(p); }
                    case 20 -> {
                        if (e.isRightClick()) openStyleManagerMenu(p, MenuType.SPAWN_CONFIG);
                        else { cfg.setPlayerStyleId(styleManager.nextProfileId(cfg.getPlayerStyleId())); openSpawnConfigMenu(p); }
                    }
                    case 21 -> { cfg.setAutoRespawn(!cfg.isAutoRespawn()); openSpawnConfigMenu(p); }
                    case 25 -> { botManager.spawnBot(p, cfg.copy()); p.closeInventory(); }
                    case 40 -> openMainMenu(p);
                    default -> {}
                }
            }
            case TIER_SELECT -> {
                int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21};
                for (int i = 0; i < slots.length; i++) {
                    if (slot == slots[i]) {
                        cfg.setTier(Tier.values()[i]);
                        reopenMenu(p, ret);
                        return;
                    }
                }
                if (slot == 26) reopenMenu(p, ret);
            }
            case STYLE_MANAGER -> handleStyleManagerClick(p, cfg, slot, e.isRightClick(), e.isShiftClick(), ret);
            case STYLE_EDITOR -> handleStyleEditorClick(p, cfg, holder.contextId(), slot, e.isRightClick(), ret);
            case KIT_MANAGER -> handleKitManagerClick(p, cfg, slot, e.isRightClick(), e.isShiftClick(), ret);
            case STATS -> {
                PvpBot bot = botManager.getBot(p.getUniqueId());
                if (slot == 20 && bot != null) { botManager.respawnActiveBot(p); p.closeInventory(); }
                else if (slot == 24 && bot != null) { bot.getStats().resetAll(); openStatsMenu(p); }
                else if (slot == 22) openMainMenu(p);
            }
        }
    }

    private void handleStyleManagerClick(Player p, BotConfig cfg, int slot, boolean right, boolean shift, MenuType ret) {
        if (slot == 49) { reopenMenu(p, ret); return; }
        if (slot == 38) {
            promptChat(p, ChatPromptType.NEW_STYLE_NAME, null,
                    "Type the new Player Style name in chat (e.g. 'ItzRealMe Style'):");
            return;
        }
        if (slot == 40) {
            if (importer.isRecording(p.getUniqueId())) {
                PlayerStyleProfile prof = importer.stopLiveRecording(p.getUniqueId());
                if (prof != null) {
                    cfg.setPlayerStyleId(prof.getId());
                    p.sendMessage(Component.text("Stopped recording & saved style: " + prof.getDisplayName(), NamedTextColor.GREEN));
                }
                openStyleManagerMenu(p, ret);
            } else {
                promptChat(p, ChatPromptType.RECORD_STYLE_NAME, null,
                        "Type a name for the recorded Player Style (recording will run 30s):");
            }
            return;
        }
        if (slot == 42) {
            p.closeInventory();
            List<String> files = importer.listImportableFiles();
            p.sendMessage(Component.text("--- Gameplay Profile Import (Method B) ---", NamedTextColor.GOLD));
            p.sendMessage(Component.text("1. Analyze public footage or CSV telemetry with tools/analyze_footage.py", NamedTextColor.GRAY));
            p.sendMessage(Component.text("2. Drop the .json or .csv file into: plugins/PvpAiTrainer/imports/", NamedTextColor.GRAY));
            p.sendMessage(Component.text("3. Run: /pvpbot style import <filename> <Profile Name>", NamedTextColor.YELLOW));
            p.sendMessage(Component.text("Files ready to import: " + (files.isEmpty() ? "(none yet)" : String.join(", ", files)), NamedTextColor.AQUA));
            return;
        }

        int[] contentSlots = {
                10, 11, 12, 13, 14, 15, 16,
                19, 20, 21, 22, 23, 24, 25,
                28, 29, 30, 31, 32, 33, 34
        };
        List<PlayerStyleProfile> all = styleManager.getAllProfiles();
        for (int i = 0; i < Math.min(all.size(), contentSlots.length); i++) {
            if (slot == contentSlots[i]) {
                PlayerStyleProfile clicked = all.get(i);
                if (shift && right) {
                    if (styleManager.deleteProfile(clicked.getId())) {
                        if (cfg.getPlayerStyleId().equals(clicked.getId())) cfg.setPlayerStyleId("default");
                        p.sendMessage(Component.text("Deleted Player Style: " + clicked.getDisplayName(), NamedTextColor.RED));
                    } else {
                        p.sendMessage(Component.text("Cannot delete the default style.", NamedTextColor.YELLOW));
                    }
                    openStyleManagerMenu(p, ret);
                } else if (shift) {
                    promptChat(p, ChatPromptType.DUPLICATE_STYLE_NAME, clicked.getId(),
                            "Type a new name for the duplicated style:");
                } else if (right) {
                    openStyleEditorMenu(p, clicked.getId(), ret);
                } else {
                    cfg.setPlayerStyleId(clicked.getId());
                    p.sendMessage(Component.text("Selected Player Style: " + clicked.getDisplayName(), NamedTextColor.GREEN));
                    reopenMenu(p, ret);
                }
                return;
            }
        }
    }

    private void handleStyleEditorClick(Player p, BotConfig cfg, String styleId, int slot, boolean right, MenuType ret) {
        PlayerStyleProfile s = styleManager.getProfile(styleId);
        double dir = right ? -1.0 : 1.0;

        switch (slot) {
            case 10 -> s.setSpacingBias(s.getSpacingBias() + dir * 0.05);
            case 11 -> s.setCritJumpBias(s.getCritJumpBias() + dir * 0.10);
            case 12 -> s.setStrafeFrequency(s.getStrafeFrequency() + dir * 0.10);
            case 13 -> s.setStrafeDirectionBias(s.getStrafeDirectionBias() + dir * 0.20);
            case 14 -> s.setCpsMultiplier(s.getCpsMultiplier() + dir * 0.05);
            case 15 -> s.setAimSmoothness(s.getAimSmoothness() + dir * 0.10);
            case 16 -> s.setReactionBias(s.getReactionBias() - dir * 0.05);
            case 19 -> s.setCrystalPreference(s.getCrystalPreference() + dir * 0.10);
            case 20 -> s.setCrystalAggression(s.getCrystalAggression() + dir * 0.10);
            case 21 -> s.setTotemPriority(s.getTotemPriority() + dir * 0.10);
            case 22 -> s.setSTapRatio(s.getSTapRatio() + dir * 0.10);
            case 23 -> s.setComboCommitment(s.getComboCommitment() + dir * 0.10);
            case 24 -> s.setWeaponSwitchEagerness(s.getWeaponSwitchEagerness() + dir * 0.10);
            case 25 -> s.setAggressionOffset(s.getAggressionOffset() + dir * 0.05);
            case 28 -> s.setDefensiveTendency(s.getDefensiveTendency() + dir * 0.10);
            case 39 -> {
                promptChat(p, ChatPromptType.DUPLICATE_STYLE_NAME, s.getId(),
                        "Type a name for the duplicated style:");
                return;
            }
            case 41 -> {
                styleManager.saveProfile(s);
                cfg.setPlayerStyleId(s.getId());
                p.sendMessage(Component.text("Saved & selected Player Style: " + s.getDisplayName(), NamedTextColor.GREEN));
                reopenMenu(p, ret);
                return;
            }
            case 43 -> {
                if (styleManager.deleteProfile(s.getId())) {
                    if (cfg.getPlayerStyleId().equals(s.getId())) cfg.setPlayerStyleId("default");
                    p.sendMessage(Component.text("Deleted Player Style: " + s.getDisplayName(), NamedTextColor.RED));
                    openStyleManagerMenu(p, ret);
                }
                return;
            }
            case 49 -> { openStyleManagerMenu(p, ret); return; }
            default -> { return; }
        }
        styleManager.saveProfile(s);
        openStyleEditorMenu(p, s.getId(), ret);
    }

    private void handleKitManagerClick(Player p, BotConfig cfg, int slot, boolean right, boolean shift, MenuType ret) {
        if (slot == 40) { reopenMenu(p, ret); return; }
        if (slot == 30) {
            promptChat(p, ChatPromptType.NEW_KIT_NAME, null, "Type a name for your copied kit in chat:");
            return;
        }
        if (slot == 32) {
            String kitName = p.getName().toLowerCase(Locale.ROOT) + "_kit";
            kitManager.saveFromPlayer(kitName, p);
            cfg.setKitName(kitName);
            p.sendMessage(Component.text("Saved & selected kit: " + kitName, NamedTextColor.GREEN));
            openKitManagerMenu(p, ret);
            return;
        }
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        List<String> kitNames = kitManager.getKitNames();
        for (int i = 0; i < Math.min(kitNames.size(), slots.length); i++) {
            if (slot == slots[i]) {
                String name = kitNames.get(i);
                if (shift && right) {
                    if (kitManager.deleteKit(name)) {
                        if (cfg.getKitName().equalsIgnoreCase(name)) cfg.setKitName("default_sword");
                        p.sendMessage(Component.text("Deleted kit: " + name, NamedTextColor.RED));
                    }
                    openKitManagerMenu(p, ret);
                } else if (right) {
                    kitManager.equipKitToPlayer(name, p);
                    p.sendMessage(Component.text("Equipped kit '" + name + "' to your inventory.", NamedTextColor.AQUA));
                } else {
                    cfg.setKitName(name);
                    p.sendMessage(Component.text("Selected bot kit: " + name, NamedTextColor.GREEN));
                    reopenMenu(p, ret);
                }
                return;
            }
        }
    }

    private void promptChat(Player p, ChatPromptType type, String extraId, String message) {
        pendingChatPrompts.put(p.getUniqueId(), new PendingPrompt(type, extraId));
        p.closeInventory();
        p.sendMessage(Component.text(message + " (type 'cancel' to abort)", NamedTextColor.YELLOW));
    }

    private void reopenMenu(Player p, MenuType menu) {
        switch (menu) {
            case SPAWN_BY_NAME -> openSpawnByNameMenu(p);
            case SPAWN_CONFIG -> openSpawnConfigMenu(p);
            case STYLE_MANAGER -> openStyleManagerMenu(p, MenuType.MAIN);
            case KIT_MANAGER -> openKitManagerMenu(p, MenuType.MAIN);
            default -> openMainMenu(p);
        }
    }

    @EventHandler
    public void onChatInput(AsyncChatEvent e) {
        Player p = e.getPlayer();
        PendingPrompt prompt = pendingChatPrompts.remove(p.getUniqueId());
        if (prompt == null) return;
        e.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) return;
            if (text.equalsIgnoreCase("cancel") || text.isEmpty()) {
                p.sendMessage(Component.text("Cancelled.", NamedTextColor.GRAY));
                openMainMenu(p);
                return;
            }
            BotConfig cfg = draft(p);
            switch (prompt.type()) {
                case BOT_NAME_CONFIG -> {
                    cfg.setBotName(text);
                    botManager.prewarmSkin(cfg.getBotName());
                    openSpawnConfigMenu(p);
                }
                case PLAYER_USERNAME_SPAWN -> {
                    cfg.setBotName(text);
                    botManager.prewarmSkin(cfg.getBotName());
                    p.sendMessage(Component.text("Username set to '" + cfg.getBotName()
                            + "'. Select Tier + Player Style, then click SPAWN BOT.", NamedTextColor.AQUA));
                    openSpawnByNameMenu(p);
                }
                case NEW_STYLE_NAME -> {
                    PlayerStyleProfile st = styleManager.createManualProfile(text);
                    cfg.setPlayerStyleId(st.getId());
                    openStyleEditorMenu(p, st.getId(), MenuType.MAIN);
                }
                case DUPLICATE_STYLE_NAME -> {
                    PlayerStyleProfile copy = styleManager.duplicateProfile(prompt.extraId(), text);
                    cfg.setPlayerStyleId(copy.getId());
                    openStyleEditorMenu(p, copy.getId(), MenuType.MAIN);
                }
                case RECORD_STYLE_NAME -> importer.startLiveRecording(p, p, text, 30);
                case NEW_KIT_NAME -> {
                    KitManager.BotKit kit = kitManager.saveFromPlayer(text, p);
                    cfg.setKitName(kit.name());
                    p.sendMessage(Component.text("Saved your inventory, armor, offhand & effects as kit: " + kit.name(), NamedTextColor.GREEN));
                    openKitManagerMenu(p, MenuType.MAIN);
                }
            }
        });
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        pendingChatPrompts.remove(id);
        playerDrafts.remove(id);
    }

    private void fillBorder(Inventory inv) {
        ItemStack pane = icon(Material.GRAY_STAINED_GLASS_PANE, " ", NamedTextColor.DARK_GRAY);
        for (int i = 0; i < inv.getSize(); i++) {
            if (i < 9 || i >= inv.getSize() - 9 || i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, pane);
            }
        }
    }

    private ItemStack icon(Material mat, String title, NamedTextColor color, String... loreLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(title, color).decoration(TextDecoration.ITALIC, false));
            List<Component> lore = new ArrayList<>();
            for (String line : loreLines) {
                lore.add(Component.text(line, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }
}
