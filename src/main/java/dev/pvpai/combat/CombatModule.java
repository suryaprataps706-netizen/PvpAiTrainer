package dev.pvpai.combat;

import dev.pvpai.core.PvpBot;
import org.bukkit.entity.Player;

public interface CombatModule {
    void tick(PvpBot bot, Player target, long serverTick);

    default void reset() {
    }
}
