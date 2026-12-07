package dev.pvpai.bridge;

import com.mojang.authlib.GameProfile;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;

public class BotServerPlayer extends ServerPlayer {
    private int jumpCooldownTicks = 0;

    public BotServerPlayer(MinecraftServer server, ServerLevel level, GameProfile profile, ClientInformation clientInfo) {
        super(server, level, profile, clientInfo);
        this.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        this.setHealth(this.getMaxHealth());
        this.getFoodData().setFoodLevel(20);
        this.getFoodData().setSaturation(5.0f);
        enableAllSkinLayers();
        clearSpawnInvulnerability();
    }

    private void enableAllSkinLayers() {
        try {
            this.getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION, (byte) 0x7F);
        } catch (Throwable ignored) {
        }
    }

    private void clearSpawnInvulnerability() {
        try {
            Field f = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            f.setAccessible(true);
            f.setInt(this, 0);
        } catch (Throwable ignored) {
        }
    }

    public void tickBotPhysics(double forward, double strafe, boolean sprint, boolean jump, boolean sneak) {
        if (this.isRemoved()) return;

        if (!this.isAlive()) {
            super.doTick();
            return;
        }

        if (jumpCooldownTicks > 0) jumpCooldownTicks--;

        this.setShiftKeyDown(sneak);
        boolean canSprint = sprint
                && !sneak
                && !this.isUsingItem()
                && forward > 0.2
                && this.getFoodData().getFoodLevel() > 6;
        this.setSprinting(canSprint);

        double movementAttr = this.getAttributeValue(Attributes.MOVEMENT_SPEED);
        this.setSpeed((float) movementAttr);

        double fwd = Mth.clamp(forward, -1.0, 1.0);
        double str = Mth.clamp(strafe, -1.0, 1.0);
        double lenSq = fwd * fwd + str * str;
        if (lenSq > 1.0) {
            double invLen = 1.0 / Math.sqrt(lenSq);
            fwd *= invLen;
            str *= invLen;
        }

        if (sneak) {
            fwd *= 0.3;
            str *= 0.3;
        }
        if (this.isUsingItem()) {
            fwd *= 0.2;
            str *= 0.2;
        }

        if (jump) {
            if (this.isInWater() || this.isInLava()) {
                this.setDeltaMovement(this.getDeltaMovement().add(0.0, 0.04, 0.0));
            } else if (this.onGround() && jumpCooldownTicks == 0) {
                this.jumpFromGround();
                jumpCooldownTicks = 10;
            }
        }

        this.xxa = (float) str;
        this.zza = (float) fwd;
        this.travel(new Vec3(str, 0.0, fwd));
        super.doTick();

        float headYaw = this.getYHeadRot();
        float bodyDiff = Mth.wrapDegrees(headYaw - this.yBodyRot);
        if (bodyDiff < -45.0f) bodyDiff = -45.0f;
        if (bodyDiff > 45.0f) bodyDiff = 45.0f;
        this.yBodyRot = Mth.wrapDegrees(headYaw - bodyDiff * 0.65f);
    }
}
