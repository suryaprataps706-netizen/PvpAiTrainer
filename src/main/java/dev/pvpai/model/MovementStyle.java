package dev.pvpai.model;

import java.util.Locale;

public enum MovementStyle {
    BALANCED("Balanced"),
    AGGRESSIVE("Aggressive"),
    PASSIVE("Defensive"),
    STRAFE_HEAVY("Strafe-Heavy"),
    COMBO_FOCUSED("Combo-Focused");

    public final String displayName;

    MovementStyle(String displayName) {
        this.displayName = displayName;
    }

    public MovementStyle next() {
        MovementStyle[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }

    public MovementStyle previous() {
        MovementStyle[] vals = values();
        return vals[(ordinal() - 1 + vals.length) % vals.length];
    }

    public static MovementStyle fromName(String raw, MovementStyle fallback) {
        if (raw == null) return fallback;
        try {
            return MovementStyle.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }
}
