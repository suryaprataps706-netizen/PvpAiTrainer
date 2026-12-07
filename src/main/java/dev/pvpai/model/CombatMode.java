package dev.pvpai.model;

import java.util.Locale;

public enum CombatMode {
    CRYSTAL_UHC("Crystal UHC"),
    SWORD("Sword PvP"),
    SPEAR("Spear PvP"),
    MACE("Mace PvP");

    public final String displayName;

    CombatMode(String displayName) {
        this.displayName = displayName;
    }

    public CombatMode next() {
        CombatMode[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }

    public CombatMode previous() {
        CombatMode[] vals = values();
        return vals[(ordinal() - 1 + vals.length) % vals.length];
    }

    public static CombatMode fromName(String raw, CombatMode fallback) {
        if (raw == null) return fallback;
        try {
            return CombatMode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }
}
