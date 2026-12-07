package dev.pvpai.bridge;

import com.destroystokyo.paper.profile.ProfileProperty;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

public interface BotEntityBridge {
    default void spawn(Location loc, String name) {
        spawn(loc, name, null);
    }

    void spawn(Location loc, String name, ProfileProperty skinTexture);
    void despawn();
    boolean isAlive();
    boolean isDead();
    UUID getUniqueId();
    void tickPhysics();
    void syncViewer(Player viewer);

    Location getLocation();
    Location getEyeLocation();
    Vector getVelocity();
    boolean isOnGround();
    double getHealth();
    double getMaxHealth();
    int getFoodLevel();
    float getFallDistance();
    float getAttackCooldownProgress();
    boolean isUsingItem();
    int getUseItemRemainingTicks();

    void setRotation(float yaw, float pitch);
    void setSneaking(boolean sneaking);

    default void applyMovementInput(double forward, double strafe, boolean sprint, boolean jump) {
        applyMovementInput(forward, strafe, sprint, jump, false);
    }

    void applyMovementInput(double forward, double strafe, boolean sprint, boolean jump, boolean sneak);

    boolean attackEntity(Entity target);
    void swingMainHand();
    void useMainHandOnce();
    void setUsingMainHand(boolean using);
    void releaseUsingMainHand();
    void setUsingOffhand(boolean using);

    boolean placeBlock(Block targetAirBlock, Material blockMaterial);
    boolean placeCrystalOn(Block baseBlock);
    boolean interactBlock(Block block);

    ItemStack getMainHandItem();
    ItemStack getOffhandItem();
    boolean hasMaterial(Material mat);
    boolean selectMaterial(Material mat);
    boolean selectFirstMatching(Predicate<Material> matcher);
    boolean selectNonMaterial(Material excluded);
    boolean hasOffhand(Material mat);
    boolean moveItemToOffhand(Material mat);
    void applyEquipment(ItemStack[] storage, ItemStack[] armor, ItemStack offhand, List<PotionEffect> effects);
}
