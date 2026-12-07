package dev.pvpai.bridge;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Asynchronous Mojang skin texture cache using Paper's PlayerProfile API.
 * Strictly resolves public skin textures only — never claims to fetch private gameplay data.
 */
public class SkinCache {
    private final Map<String, ProfileProperty> cache = new ConcurrentHashMap<>();
    private final boolean fetchMojangEnabled;
    private final long timeoutMs;

    public SkinCache(boolean fetchMojangEnabled, long timeoutMs) {
        this.fetchMojangEnabled = fetchMojangEnabled;
        this.timeoutMs = Math.max(300L, timeoutMs);
    }

    public void prewarmAsync(String playerName) {
        if (!fetchMojangEnabled || playerName == null || playerName.isBlank()) return;
        String key = playerName.toLowerCase(Locale.ROOT);
        if (cache.containsKey(key)) return;
        resolveTextureAsync(playerName, null);
    }

    public CompletableFuture<ProfileProperty> resolveTextureAsync(String playerName, Player fallbackSkinSource) {
        if (playerName == null || playerName.isBlank()) {
            return CompletableFuture.completedFuture(extractTexture(fallbackSkinSource));
        }

        // 1. Online exact match (instant, zero network calls)
        Player onlineExact = Bukkit.getPlayerExact(playerName);
        if (onlineExact != null) {
            ProfileProperty prop = extractTexture(onlineExact);
            if (prop != null) {
                cache.put(playerName.toLowerCase(Locale.ROOT), prop);
                return CompletableFuture.completedFuture(prop);
            }
        }

        // 2. Local memory cache
        String key = playerName.toLowerCase(Locale.ROOT);
        ProfileProperty cached = cache.get(key);
        if (cached != null) {
            return CompletableFuture.completedFuture(cached);
        }

        ProfileProperty fallback = extractTexture(fallbackSkinSource);
        if (!fetchMojangEnabled) {
            return CompletableFuture.completedFuture(fallback);
        }

        // 3. Async Paper PlayerProfile Mojang lookup with safe timeout fallback
        try {
            PlayerProfile lookup = Bukkit.createProfile(null, playerName);
            return lookup.update()
                    .orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .handle((updated, err) -> {
                        if (err == null && updated != null) {
                            for (ProfileProperty p : updated.getProperties()) {
                                if ("textures".equals(p.getName())) {
                                    ProfileProperty copy = new ProfileProperty(p.getName(), p.getValue(), p.getSignature());
                                    cache.put(key, copy);
                                    return copy;
                                }
                            }
                        }
                        return fallback;
                    });
        } catch (Throwable ignored) {
            return CompletableFuture.completedFuture(fallback);
        }
    }

    private ProfileProperty extractTexture(Player player) {
        if (player == null) return null;
        for (ProfileProperty p : player.getPlayerProfile().getProperties()) {
            if ("textures".equals(p.getName())) {
                return new ProfileProperty(p.getName(), p.getValue(), p.getSignature());
            }
        }
        return null;
    }

    public void clear() {
        cache.clear();
    }
}
