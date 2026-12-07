package dev.pvpai.model;

import java.util.Locale;

public enum Tier {
    LT5(0, "LT5"),
    HT5(1, "HT5"),
    LT4(2, "LT4"),
    HT4(3, "HT4"),
    LT3(4, "LT3"),
    HT3(5, "HT3"),
    LT2(6, "LT2"),
    HT2(7, "HT2"),
    LT1(8, "LT1"),
    HT1(9, "HT1");

    public final int rank;
    public final String label;

    Tier(int rank, String label) {
        this.rank = rank;
        this.label = label;
    }

    public Tier next() {
        Tier[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }

    public Tier previous() {
        Tier[] vals = values();
        return vals[(ordinal() - 1 + vals.length) % vals.length];
    }

    public static Tier fromName(String raw, Tier fallback) {
        if (raw == null) return fallback;
        try {
            return Tier.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }
}
