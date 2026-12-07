package dev.pvpai.kit;

import dev.pvpai.bridge.BotEntityBridge;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lossless kit copying, saving, loading, and equipping.
 * Uses Paper's ItemStack.serializeAsBytes() Base64 encoding to preserve all Minecraft 26.3
 * Data Components, enchantments, trims, exact hotbar slots, armor, offhand, and potion effects.
 */
public class KitManager {
    public record BotKit(
            String name,
            ItemStack[] storage,
            ItemStack[] armor,
            ItemStack offhand,
            List<PotionEffect> effects
    ) {}

    private final JavaPlugin plugin;
    private final File file;
    private final Map<String, BotKit> kits = new LinkedHashMap<>();

    public KitManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "kits.yml");
        load();
        ensureDefaults();
    }

    public BotKit saveFromPlayer(String kitName, Player player) {
        PlayerInventory inv = player.getInventory();
        ItemStack[] storage = padArray(cloneArray(inv.getStorageContents()), 36);
        ItemStack[] armor = padArray(cloneArray(inv.getArmorContents()), 4);
        ItemStack offhand = inv.getItemInOffHand().clone();
        List<PotionEffect> effects = new ArrayList<>(player.getActivePotionEffects());

        String normalized = kitName.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_\-]", "_");
        if (normalized.isEmpty()) normalized = "custom_kit";
        BotKit kit = new BotKit(normalized, storage, armor, offhand, effects);
        kits.put(normalized, kit);
        save();
        return kit;
    }

    public void applyKit(String kitName, BotEntityBridge bot) {
        BotKit kit = kits.get(kitName == null ? "" : kitName.toLowerCase(Locale.ROOT));
        if (kit == null) kit = kits.values().stream().findFirst().orElse(null);
        if (kit == null) return;
        bot.applyEquipment(
                cloneArray(kit.storage()),
                cloneArray(kit.armor()),
                kit.offhand() == null ? new ItemStack(Material.AIR) : kit.offhand().clone(),
                kit.effects()
        );
    }

    public boolean equipKitToPlayer(String kitName, Player player) {
        BotKit kit = kits.get(kitName == null ? "" : kitName.toLowerCase(Locale.ROOT));
        if (kit == null) return false;
        PlayerInventory inv = player.getInventory();
        inv.clear();
        inv.setStorageContents(padArray(cloneArray(kit.storage()), 36));
        inv.setArmorContents(padArray(cloneArray(kit.armor()), 4));
        inv.setItemInOffHand(kit.offhand() == null ? new ItemStack(Material.AIR) : kit.offhand().clone());
        for (PotionEffect active : new ArrayList<>(player.getActivePotionEffects())) {
            player.removePotionEffect(active.getType());
        }
        for (PotionEffect effect : kit.effects()) {
            if (effect != null) player.addPotionEffect(effect);
        }
        return true;
    }

    public boolean deleteKit(String kitName) {
        if (kitName == null) return false;
        String norm = kitName.toLowerCase(Locale.ROOT);
        if (norm.startsWith("default_")) return false;
        boolean removed = kits.remove(norm) != null;
        if (removed) save();
        return removed;
    }

    public List<String> getKitNames() {
        return new ArrayList<>(kits.keySet());
    }

    public String nextKit(String current) {
        List<String> names = getKitNames();
        if (names.isEmpty()) return "default_sword";
        int idx = names.indexOf(current);
        return names.get((idx + 1) % names.size());
    }

    private void ensureDefaults() {
        boolean changed = false;
        if (!kits.containsKey("default_sword")) {
            ItemStack[] storage = new ItemStack[36];
            storage[0] = enchant(new ItemStack(Material.DIAMOND_SWORD), "sharpness", 3, "unbreaking", 3);
            storage[1] = enchant(new ItemStack(Material.DIAMOND_AXE), "sharpness", 2, "efficiency", 3);
            storage[2] = new ItemStack(Material.GOLDEN_APPLE, 16);
            ItemStack[] armor = new ItemStack[]{
                    enchant(new ItemStack(Material.DIAMOND_BOOTS), "protection", 3, "unbreaking", 3),
                    enchant(new ItemStack(Material.DIAMOND_LEGGINGS), "protection", 3, "unbreaking", 3),
                    enchant(new ItemStack(Material.DIAMOND_CHESTPLATE), "protection", 3, "unbreaking", 3),
                    enchant(new ItemStack(Material.DIAMOND_HELMET), "protection", 3, "unbreaking", 3)
            };
            kits.put("default_sword", new BotKit("default_sword", storage, armor, new ItemStack(Material.SHIELD), List.of()));
            changed = true;
        }
        if (!kits.containsKey("default_crystal")) {
            ItemStack[] storage = new ItemStack[36];
            storage[0] = enchant(new ItemStack(Material.NETHERITE_SWORD), "sharpness", 5, "knockback", 1);
            storage[1] = new ItemStack(Material.OBSIDIAN, 64);
            storage[2] = new ItemStack(Material.END_CRYSTAL, 64);
            storage[3] = new ItemStack(Material.RESPAWN_ANCHOR, 16);
            storage[4] = new ItemStack(Material.GLOWSTONE, 64);
            storage[5] = new ItemStack(Material.ENDER_PEARL, 16);
            storage[6] = new ItemStack(Material.GOLDEN_APPLE, 32);
            storage[7] = new ItemStack(Material.TOTEM_OF_UNDYING);
            storage[8] = new ItemStack(Material.TOTEM_OF_UNDYING);
            for (int i = 9; i < 15; i++) storage[i] = new ItemStack(Material.TOTEM_OF_UNDYING);
            ItemStack[] armor = new ItemStack[]{
                    enchant(new ItemStack(Material.NETHERITE_BOOTS), "protection", 4, "feather_falling", 4),
                    enchant(new ItemStack(Material.NETHERITE_LEGGINGS), "blast_protection", 4, "unbreaking", 3),
                    enchant(new ItemStack(Material.NETHERITE_CHESTPLATE), "protection", 4, "unbreaking", 3),
                    enchant(new ItemStack(Material.NETHERITE_HELMET), "protection", 4, "unbreaking", 3)
            };
            kits.put("default_crystal", new BotKit("default_crystal", storage, armor, new ItemStack(Material.TOTEM_OF_UNDYING), List.of()));
            changed = true;
        }
        if (!kits.containsKey("default_mace")) {
            ItemStack[] storage = new ItemStack[36];
            storage[0] = enchant(new ItemStack(Material.MACE), "density", 4, "wind_burst", 1);
            storage[1] = new ItemStack(Material.WIND_CHARGE, 64);
            storage[2] = enchant(new ItemStack(Material.DIAMOND_SWORD), "sharpness", 3);
            storage[3] = enchant(new ItemStack(Material.DIAMOND_AXE), "sharpness", 2);
            storage[4] = new ItemStack(Material.GOLDEN_APPLE, 16);
            ItemStack[] armor = new ItemStack[]{
                    enchant(new ItemStack(Material.DIAMOND_BOOTS), "protection", 3, "feather_falling", 4),
                    enchant(new ItemStack(Material.DIAMOND_LEGGINGS), "protection", 3),
                    enchant(new ItemStack(Material.DIAMOND_CHESTPLATE), "protection", 3),
                    enchant(new ItemStack(Material.DIAMOND_HELMET), "protection", 3)
            };
            kits.put("default_mace", new BotKit("default_mace", storage, armor, new ItemStack(Material.SHIELD), List.of()));
            changed = true;
        }
        if (!kits.containsKey("default_spear")) {
            ItemStack[] storage = new ItemStack[36];
            Material spearMat = Material.matchMaterial("DIAMOND_SPEAR");
            ItemStack spear = new ItemStack(spearMat != null ? spearMat : Material.TRIDENT);
            storage[0] = enchant(spear, "lunge", 3, "sharpness", 3);
            storage[1] = enchant(new ItemStack(Material.DIAMOND_SWORD), "sharpness", 3);
            storage[2] = new ItemStack(Material.GOLDEN_APPLE, 16);
            ItemStack[] armor = new ItemStack[]{
                    enchant(new ItemStack(Material.DIAMOND_BOOTS), "protection", 3),
                    enchant(new ItemStack(Material.DIAMOND_LEGGINGS), "protection", 3),
                    enchant(new ItemStack(Material.DIAMOND_CHESTPLATE), "protection", 3),
                    enchant(new ItemStack(Material.DIAMOND_HELMET), "protection", 3)
            };
            kits.put("default_spear", new BotKit("default_spear", storage, armor, new ItemStack(Material.SHIELD), List.of()));
            changed = true;
        }
        if (changed) save();
    }

    private ItemStack enchant(ItemStack item, Object... pairs) {
        Registry<Enchantment> reg = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT);
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            String key = String.valueOf(pairs[i]);
            int lvl = ((Number) pairs[i + 1]).intValue();
            Enchantment ench = reg.get(NamespacedKey.minecraft(key));
            if (ench != null) {
                item.addUnsafeEnchantment(ench, lvl);
            }
        }
        return item;
    }

    private void load() {
        if (!file.exists()) return;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = cfg.getConfigurationSection("kits");
        if (section == null) return;
        Registry<PotionEffectType> effectReg = RegistryAccess.registryAccess().getRegistry(RegistryKey.MOB_EFFECT);

        for (String name : section.getKeys(false)) {
            String base = "kits." + name;
            ItemStack[] storage = new ItemStack[36];
            ConfigurationSection stSec = cfg.getConfigurationSection(base + ".storage_b64");
            if (stSec != null) {
                for (String slotKey : stSec.getKeys(false)) {
                    try {
                        int idx = Integer.parseInt(slotKey);
                        if (idx >= 0 && idx < 36) storage[idx] = decodeItem(stSec.getString(slotKey));
                    } catch (Exception ignored) {}
                }
            }
            ItemStack[] armor = new ItemStack[4];
            ConfigurationSection arSec = cfg.getConfigurationSection(base + ".armor_b64");
            if (arSec != null) {
                for (String slotKey : arSec.getKeys(false)) {
                    try {
                        int idx = Integer.parseInt(slotKey);
                        if (idx >= 0 && idx < 4) armor[idx] = decodeItem(arSec.getString(slotKey));
                    } catch (Exception ignored) {}
                }
            }
            ItemStack off = decodeItem(cfg.getString(base + ".offhand_b64"));
            if (off == null) off = new ItemStack(Material.AIR);

            List<PotionEffect> effects = new ArrayList<>();
            for (String rawEff : cfg.getStringList(base + ".effects_str")) {
                String[] parts = rawEff.split(":");
                if (parts.length >= 4) {
                    NamespacedKey key = NamespacedKey.fromString(parts[0] + ":" + parts[1]);
                    PotionEffectType type = key != null ? effectReg.get(key) : null;
                    if (type != null) {
                        try {
                            int duration = Integer.parseInt(parts[2]);
                            int amp = Integer.parseInt(parts[3]);
                            effects.add(new PotionEffect(type, duration, amp));
                        } catch (NumberFormatException ignored) {}
                    }
                }
            }
            kits.put(name, new BotKit(name, storage, armor, off, effects));
        }
    }

    private void save() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (BotKit kit : kits.values()) {
            String base = "kits." + kit.name();
            ItemStack[] st = kit.storage();
            for (int i = 0; i < st.length; i++) {
                if (st[i] != null && !st[i].getType().isAir()) {
                    cfg.set(base + ".storage_b64." + i, encodeItem(st[i]));
                }
            }
            ItemStack[] ar = kit.armor();
            for (int i = 0; i < ar.length; i++) {
                if (ar[i] != null && !ar[i].getType().isAir()) {
                    cfg.set(base + ".armor_b64." + i, encodeItem(ar[i]));
                }
            }
            if (kit.offhand() != null && !kit.offhand().getType().isAir()) {
                cfg.set(base + ".offhand_b64", encodeItem(kit.offhand()));
            }
            List<String> effList = new ArrayList<>();
            for (PotionEffect eff : kit.effects()) {
                if (eff != null) {
                    NamespacedKey k = eff.getType().getKey();
                    effList.add(k.getNamespace() + ":" + k.getKey() + ":" + eff.getDuration() + ":" + eff.getAmplifier());
                }
            }
            cfg.set(base + ".effects_str", effList);
        }
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            cfg.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("Failed to save kits.yml: " + ex.getMessage());
        }
    }

    private static String encodeItem(ItemStack item) {
        return Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }

    private static ItemStack decodeItem(String b64) {
        if (b64 == null || b64.isBlank()) return null;
        try {
            return ItemStack.deserializeBytes(Base64.getDecoder().decode(b64));
        } catch (Exception ex) {
            return null;
        }
    }

    private static ItemStack[] cloneArray(ItemStack[] src) {
        if (src == null) return new ItemStack[0];
        ItemStack[] out = new ItemStack[src.length];
        for (int i = 0; i < src.length; i++) out[i] = src[i] == null ? null : src[i].clone();
        return out;
    }

    private static ItemStack[] padArray(ItemStack[] src, int size) {
        ItemStack[] out = new ItemStack[size];
        if (src != null) System.arraycopy(src, 0, out, 0, Math.min(src.length, size));
        return out;
    }
}
