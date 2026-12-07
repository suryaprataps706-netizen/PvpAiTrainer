package dev.pvpai.model;

public class BotStats {
    public int swings;
    public int hitsLanded;
    public int critsLanded;
    public int hitsTaken;
    public int currentCombo;
    public int maxCombo;
    public int crystalsPlaced;
    public int crystalsDetonated;
    public int anchorsDetonated;
    public int totemsSwapped;
    public int spearLunges;
    public int spearCharges;
    public int maceSmashes;
    public int wins;
    public int losses;

    public double accuracyPercent() {
        return swings == 0 ? 0.0 : (hitsLanded * 100.0) / swings;
    }

    public void recordHit(boolean crit) {
        hitsLanded++;
        if (crit) critsLanded++;
        currentCombo++;
        if (currentCombo > maxCombo) maxCombo = currentCombo;
    }

    public void recordHitTaken() {
        hitsTaken++;
        currentCombo = 0;
    }

    public void resetCombo() {
        currentCombo = 0;
    }

    public void resetAll() {
        swings = 0;
        hitsLanded = 0;
        critsLanded = 0;
        hitsTaken = 0;
        currentCombo = 0;
        maxCombo = 0;
        crystalsPlaced = 0;
        crystalsDetonated = 0;
        anchorsDetonated = 0;
        totemsSwapped = 0;
        spearLunges = 0;
        spearCharges = 0;
        maceSmashes = 0;
        wins = 0;
        losses = 0;
    }
}
