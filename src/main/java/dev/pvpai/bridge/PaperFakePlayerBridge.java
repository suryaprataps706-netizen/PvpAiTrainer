package dev.pvpai.bridge;

import com.destroystokyo.paper.profile.CraftPlayerProfile;
import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.mojang.authlib.GameProfile;
import com.mojang.datafixers.util.Pair;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.RespawnAnchor;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

public class PaperFakePlayerBridge implements BotEntityBridge {
    private static final EquipmentSlot[] SYNC_SLOTS = {
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };
    private static final BlockFace[] NEIGHBOR_FACES = {
            BlockFace.DOWN, BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
    };

    private final double viewerTrackDistanceSq;
    private BotServerPlayer nmsPlayer;
    private CraftPlayer bukkitPlayer;
    private EmbeddedChannel embeddedChannel;
    private UUID botUuid;
    private Location lastKnownLocation;

    private final Set<UUID> trackedViewers = new HashSet<>();
    private final Map<EquipmentSlot, net.minecraft.world.item.ItemStack> lastSyncedEquipment = new EnumMap<>(EquipmentSlot.class);

    private double pendingForward = 0.0;
    private double pendingStrafe = 0.0;
    private boolean pendingSprint = false;
    private boolean pendingJump = false;
    private boolean pendingSneak = false;
    private int lastHurtTime = 0;
    private int viewerRefreshCounter = 0;
    private boolean forceEquipmentSync = true;

    public PaperFakePlayerBridge() { this(96.0); }
    public PaperFakePlayerBridge(double viewerTrackDistance) {
        this.viewerTrackDistanceSq = viewerTrackDistance * viewerTrackDistance;
    }

    @Override
    public void spawn(Location loc, String name, ProfileProperty skinTexture) {
        if (loc == null || loc.getWorld() == null) {
            throw new IllegalArgumentException("Spawn location and world must be non-null.");
        }
        MinecraftServer server = ((CraftServer) Bukkit.getServer()).getServer();
        ServerLevel level = ((CraftWorld) loc.getWorld()).getHandle();
        this.botUuid = UUID.randomUUID();
        this.lastKnownLocation = loc.clone();

        String safeName = (name == null || name.isBlank()) ? "TrainerBot" : name;
        if (safeName.length() > 16) safeName = safeName.substring(0, 16);

        PlayerProfile paperProfile = Bukkit.createProfile(botUuid, safeName);
        if (skinTexture != null) {
            paperProfile.setProperty(new ProfileProperty(
                    skinTexture.getName(), skinTexture.getValue(), skinTexture.getSignature()));
        }
        GameProfile profile = CraftPlayerProfile.asAuthlib(paperProfile);

        this.nmsPlayer = new BotServerPlayer(server, level, profile, ClientInformation.createDefault());

        Connection fakeConn = new Connection(PacketFlow.SERVERBOUND);
        this.embeddedChannel = new EmbeddedChannel(new ChannelOutboundHandlerAdapter() {
            @Override
            public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
                promise.setSuccess();
            }
        });
        fakeConn.channel = this.embeddedChannel;

        this.nmsPlayer.connection = new ServerGamePacketListenerImpl(
                server, fakeConn, nmsPlayer, CommonListenerCookie.createInitial(profile, false));

        this.nmsPlayer.setPos(loc.getX(), loc.getY(), loc.getZ());
        this.nmsPlayer.setYRot(loc.getYaw());
        this.nmsPlayer.setYHeadRot(loc.getYaw());
        this.nmsPlayer.setYBodyRot(loc.getYaw());
        this.nmsPlayer.setXRot(loc.getPitch());
        this.bukkitPlayer = nmsPlayer.getBukkitEntity();

        ClientboundPlayerInfoUpdatePacket infoPacket =
                ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(nmsPlayer));
        for (Player viewer : loc.getWorld().getPlayers()) {
            if (!viewer.getUniqueId().equals(botUuid)) sendPacket(viewer, infoPacket);
        }

        level.addFreshEntity(nmsPlayer);
        refreshTrackedViewers(true);
    }

    @Override
    public void despawn() {
        if (nmsPlayer == null) return;
        ClientboundRemoveEntitiesPacket removeEntity = new ClientboundRemoveEntitiesPacket(nmsPlayer.getId());
        ClientboundPlayerInfoRemovePacket removeInfo = new ClientboundPlayerInfoRemovePacket(List.of(nmsPlayer.getUUID()));
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (viewer.getUniqueId().equals(botUuid)) continue;
            sendPacket(viewer, removeEntity);
            sendPacket(viewer, removeInfo);
        }
        trackedViewers.clear();
        lastSyncedEquipment.clear();
        nmsPlayer.discard();
        if (embeddedChannel != null) {
            try { embeddedChannel.close(); } catch (Throwable ignored) {}
            embeddedChannel = null;
        }
        nmsPlayer = null;
        bukkitPlayer = null;
    }

    @Override public boolean isAlive() { return nmsPlayer != null && nmsPlayer.isAlive() && !nmsPlayer.isRemoved(); }
    @Override public boolean isDead() { return nmsPlayer == null || !nmsPlayer.isAlive() || nmsPlayer.isRemoved(); }
    @Override public UUID getUniqueId() { return botUuid; }

    @Override
    public void syncViewer(Player viewer) {
        if (nmsPlayer == null || viewer == null || !viewer.isOnline() || viewer.getUniqueId().equals(botUuid)) return;
        Location loc = getLocation();
        if (loc.getWorld() == null || !loc.getWorld().equals(viewer.getWorld())) return;
        if (loc.distanceSquared(viewer.getLocation()) > viewerTrackDistanceSq) return;
        trackedViewers.add(viewer.getUniqueId());
        sendFullSpawnBundle(viewer);
    }

    @Override
    public void tickPhysics() {
        if (nmsPlayer == null) return;
        nmsPlayer.tickBotPhysics(pendingForward, pendingStrafe, pendingSprint, pendingJump, pendingSneak);
        pendingForward = 0.0;
        pendingStrafe = 0.0;
        pendingJump = false;

        if (bukkitPlayer != null) lastKnownLocation = bukkitPlayer.getLocation();
        if (++viewerRefreshCounter >= 20) {
            viewerRefreshCounter = 0;
            refreshTrackedViewers(false);
        }
        broadcastTickPackets();
    }

    private void refreshTrackedViewers(boolean forceAll) {
        if (nmsPlayer == null || bukkitPlayer == null) return;
        Location botLoc = bukkitPlayer.getLocation();
        World world = botLoc.getWorld();
        if (world == null) return;

        Set<UUID> inRange = new HashSet<>();
        for (Player viewer : world.getPlayers()) {
            if (viewer.getUniqueId().equals(botUuid)) continue;
            if (viewer.getLocation().distanceSquared(botLoc) <= viewerTrackDistanceSq) {
                inRange.add(viewer.getUniqueId());
                if (forceAll || trackedViewers.add(viewer.getUniqueId())) {
                    sendFullSpawnBundle(viewer);
                }
            }
        }
        trackedViewers.removeIf(oldId -> {
            if (inRange.contains(oldId)) return false;
            Player p = Bukkit.getPlayer(oldId);
            if (p != null && p.isOnline()) sendPacket(p, new ClientboundRemoveEntitiesPacket(nmsPlayer.getId()));
            return true;
        });
    }

    private void sendFullSpawnBundle(Player viewer) {
        if (nmsPlayer == null) return;
        sendPacket(viewer, ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(nmsPlayer)));
        sendPacket(viewer, new ClientboundAddEntityPacket(
                nmsPlayer.getId(), nmsPlayer.getUUID(),
                nmsPlayer.getX(), nmsPlayer.getY(), nmsPlayer.getZ(),
                nmsPlayer.getXRot(), nmsPlayer.getYRot(),
                EntityType.PLAYER, 0, nmsPlayer.getDeltaMovement(), nmsPlayer.getYHeadRot()
        ));
        List<SynchedEntityData.DataValue<?>> allData = nmsPlayer.getEntityData().getNonDefaultValues();
        if (allData != null && !allData.isEmpty()) {
            sendPacket(viewer, new ClientboundSetEntityDataPacket(nmsPlayer.getId(), allData));
        }
        byte headByte = (byte) Mth.floor(nmsPlayer.getYHeadRot() * 256.0f / 360.0f);
        sendPacket(viewer, new ClientboundRotateHeadPacket(nmsPlayer, headByte));

        List<Pair<EquipmentSlot, net.minecraft.world.item.ItemStack>> allEquip = new ArrayList<>(SYNC_SLOTS.length);
        for (EquipmentSlot slot : SYNC_SLOTS) allEquip.add(Pair.of(slot, nmsPlayer.getItemBySlot(slot).copy()));
        sendPacket(viewer, new ClientboundSetEquipmentPacket(nmsPlayer.getId(), allEquip));
    }

    private void broadcastTickPackets() {
        if (nmsPlayer == null || trackedViewers.isEmpty()) return;
        List<Packet<?>> batch = new ArrayList<>(5);
        batch.add(ClientboundEntityPositionSyncPacket.of(nmsPlayer));
        batch.add(new ClientboundRotateHeadPacket(nmsPlayer, (byte) Mth.floor(nmsPlayer.getYHeadRot() * 256.0f / 360.0f)));

        if (nmsPlayer.hurtMarked) {
            batch.add(new ClientboundSetEntityMotionPacket(nmsPlayer));
            nmsPlayer.hurtMarked = false;
        }
        int curHurt = nmsPlayer.hurtTime;
        if (curHurt > 0 && lastHurtTime == 0) batch.add(new ClientboundHurtAnimationPacket(nmsPlayer));
        lastHurtTime = curHurt;

        List<SynchedEntityData.DataValue<?>> dirty = nmsPlayer.getEntityData().packDirty();
        if (dirty != null && !dirty.isEmpty()) batch.add(new ClientboundSetEntityDataPacket(nmsPlayer.getId(), dirty));

        List<Pair<EquipmentSlot, net.minecraft.world.item.ItemStack>> equipChanges = null;
        for (EquipmentSlot slot : SYNC_SLOTS) {
            net.minecraft.world.item.ItemStack cur = nmsPlayer.getItemBySlot(slot);
            net.minecraft.world.item.ItemStack prev = lastSyncedEquipment.get(slot);
            if (forceEquipmentSync || prev == null || !net.minecraft.world.item.ItemStack.matches(cur, prev)) {
                if (equipChanges == null) equipChanges = new ArrayList<>();
                net.minecraft.world.item.ItemStack copy = cur.copy();
                lastSyncedEquipment.put(slot, copy);
                equipChanges.add(Pair.of(slot, copy));
            }
        }
        forceEquipmentSync = false;
        if (equipChanges != null && !equipChanges.isEmpty()) {
            batch.add(new ClientboundSetEquipmentPacket(nmsPlayer.getId(), equipChanges));
        }

        for (UUID viewerId : trackedViewers) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer == null || !viewer.isOnline()) continue;
            ServerPlayer sp = ((CraftPlayer) viewer).getHandle();
            for (Packet<?> pkt : batch) sp.connection.send(pkt);
        }
    }

    private void sendPacket(Player viewer, Packet<?> packet) {
        if (viewer == null || !viewer.isOnline() || packet == null) return;
        ((CraftPlayer) viewer).getHandle().connection.send(packet);
    }

    @Override public Location getLocation() { return bukkitPlayer != null ? bukkitPlayer.getLocation() : (lastKnownLocation != null ? lastKnownLocation.clone() : new Location(Bukkit.getWorlds().get(0), 0, 64, 0)); }
    @Override public Location getEyeLocation() { return bukkitPlayer != null ? bukkitPlayer.getEyeLocation() : getLocation().add(0, 1.62, 0); }
    @Override public Vector getVelocity() { return bukkitPlayer != null ? bukkitPlayer.getVelocity() : new Vector(); }
    @Override public boolean isOnGround() { return nmsPlayer != null && nmsPlayer.onGround(); }
    @Override public double getHealth() { return bukkitPlayer != null ? bukkitPlayer.getHealth() : 0.0; }
    @Override public double getMaxHealth() {
        if (bukkitPlayer == null) return 20.0;
        AttributeInstance attr = bukkitPlayer.getAttribute(Attribute.MAX_HEALTH);
        return attr != null ? attr.getValue() : 20.0;
    }
    @Override public int getFoodLevel() { return bukkitPlayer != null ? bukkitPlayer.getFoodLevel() : 0; }
    @Override public float getFallDistance() { return nmsPlayer != null ? (float) nmsPlayer.fallDistance : 0.0f; }
    @Override public float getAttackCooldownProgress() { return nmsPlayer != null ? nmsPlayer.getAttackStrengthScale(0.5f) : 0.0f; }
    @Override public boolean isUsingItem() { return nmsPlayer != null && nmsPlayer.isUsingItem(); }
    @Override public int getUseItemRemainingTicks() { return nmsPlayer != null ? nmsPlayer.getUseItemRemainingTicks() : 0; }

    @Override
    public void setRotation(float yaw, float pitch) {
        if (nmsPlayer == null) return;
        nmsPlayer.setYRot(yaw);
        nmsPlayer.setYHeadRot(yaw);
        nmsPlayer.setXRot(Mth.clamp(pitch, -89.5f, 89.5f));
    }

    @Override
    public void setSneaking(boolean sneaking) {
        this.pendingSneak = sneaking;
        if (nmsPlayer != null) nmsPlayer.setShiftKeyDown(sneaking);
    }

    @Override
    public void applyMovementInput(double forward, double strafe, boolean sprint, boolean jump, boolean sneak) {
        this.pendingForward = forward;
        this.pendingStrafe = strafe;
        this.pendingSprint = sprint;
        this.pendingJump = jump;
        this.pendingSneak = sneak;
    }

    @Override
    public boolean attackEntity(Entity target) {
        if (!isAlive() || target == null) return false;
        nmsPlayer.swing(InteractionHand.MAIN_HAND, true);
        nmsPlayer.attack(((CraftEntity) target).getHandle());
        return true;
    }

    @Override public void swingMainHand() { if (isAlive()) nmsPlayer.swing(InteractionHand.MAIN_HAND, true); }

    @Override
    public void useMainHandOnce() {
        if (!isAlive()) return;
        if (nmsPlayer.level() instanceof ServerLevel sl) {
            nmsPlayer.gameMode.useItem(nmsPlayer, sl, nmsPlayer.getMainHandItem(), InteractionHand.MAIN_HAND);
            nmsPlayer.swing(InteractionHand.MAIN_HAND, true);
            forceEquipmentSync = true;
        }
    }

    @Override
    public void setUsingMainHand(boolean using) {
        if (!isAlive()) return;
        if (using && !nmsPlayer.isUsingItem()) {
            if (nmsPlayer.level() instanceof ServerLevel sl) {
                nmsPlayer.gameMode.useItem(nmsPlayer, sl, nmsPlayer.getMainHandItem(), InteractionHand.MAIN_HAND);
            }
            if (!nmsPlayer.isUsingItem()) nmsPlayer.startUsingItem(InteractionHand.MAIN_HAND);
        } else if (!using && nmsPlayer.isUsingItem() && nmsPlayer.getUsedItemHand() == InteractionHand.MAIN_HAND) {
            nmsPlayer.stopUsingItem();
        }
    }

    @Override
    public void releaseUsingMainHand() {
        if (isAlive() && nmsPlayer.isUsingItem() && nmsPlayer.getUsedItemHand() == InteractionHand.MAIN_HAND) {
            nmsPlayer.releaseUsingItem();
        }
    }

    @Override
    public void setUsingOffhand(boolean using) {
        if (!isAlive()) return;
        if (using && !nmsPlayer.isUsingItem()) {
            if (nmsPlayer.level() instanceof ServerLevel sl) {
                nmsPlayer.gameMode.useItem(nmsPlayer, sl, nmsPlayer.getOffhandItem(), InteractionHand.OFF_HAND);
            }
            if (!nmsPlayer.isUsingItem()) nmsPlayer.startUsingItem(InteractionHand.OFF_HAND);
        } else if (!using && nmsPlayer.isUsingItem() && nmsPlayer.getUsedItemHand() == InteractionHand.OFF_HAND) {
            nmsPlayer.stopUsingItem();
        }
    }

    @Override
    public boolean placeBlock(Block targetAirBlock, Material blockMaterial) {
        if (!isAlive() || targetAirBlock == null || !targetAirBlock.getType().isAir()) return false;
        ItemStack hand = getMainHandItem();
        if (hand.getType() != blockMaterial || hand.getAmount() <= 0) return false;
        boolean hasSupport = false;
        for (BlockFace face : NEIGHBOR_FACES) {
            if (!targetAirBlock.getRelative(face).getType().isAir()) { hasSupport = true; break; }
        }
        if (!hasSupport) return false;
        BoundingBox blockBox = BoundingBox.of(targetAirBlock);
        for (Entity nearby : targetAirBlock.getWorld().getNearbyEntities(blockBox)) {
            if (nearby.getBoundingBox().overlaps(blockBox)) return false;
        }
        targetAirBlock.setType(blockMaterial, true);
        consumeOneFromMainHand();
        swingMainHand();
        return true;
    }

    @Override
    public boolean placeCrystalOn(Block baseBlock) {
        if (!isAlive() || baseBlock == null) return false;
        Material baseType = baseBlock.getType();
        if (baseType != Material.OBSIDIAN && baseType != Material.BEDROCK) return false;
        if (!baseBlock.getRelative(BlockFace.UP).getType().isAir()) return false;
        ItemStack hand = getMainHandItem();
        if (hand.getType() != Material.END_CRYSTAL || hand.getAmount() <= 0) return false;
        Location spawn = baseBlock.getLocation().add(0.5, 1.0, 0.5);
        if (spawn.getWorld() == null) return false;
        BoundingBox crystalBox = new BoundingBox(
                baseBlock.getX(), baseBlock.getY() + 1.0, baseBlock.getZ(),
                baseBlock.getX() + 1.0, baseBlock.getY() + 3.0, baseBlock.getZ() + 1.0);
        if (!spawn.getWorld().getNearbyEntities(crystalBox).isEmpty()) return false;
        spawn.getWorld().spawn(spawn, EnderCrystal.class, c -> c.setShowingBottom(false));
        consumeOneFromMainHand();
        swingMainHand();
        return true;
    }

    @Override
    public boolean interactBlock(Block block) {
        if (!isAlive() || block == null) return false;
        if (block.getBlockData() instanceof RespawnAnchor anchor) {
            ItemStack hand = getMainHandItem();
            if (hand.getType() == Material.GLOWSTONE && anchor.getCharges() < 4) {
                anchor.setCharges(anchor.getCharges() + 1);
                block.setBlockData(anchor, true);
                consumeOneFromMainHand();
                swingMainHand();
                return true;
            } else if (anchor.getCharges() > 0 && hand.getType() != Material.GLOWSTONE) {
                block.setType(Material.AIR, true);
                block.getWorld().createExplosion(
                        block.getLocation().add(0.5, 0.5, 0.5), 5.0f, true, true, bukkitPlayer);
                swingMainHand();
                return true;
            }
        }
        return false;
    }

    private void consumeOneFromMainHand() {
        if (bukkitPlayer == null) return;
        ItemStack hand = bukkitPlayer.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) return;
        if (hand.getAmount() > 1) {
            ItemStack updated = hand.clone();
            updated.setAmount(hand.getAmount() - 1);
            bukkitPlayer.getInventory().setItemInMainHand(updated);
        } else {
            bukkitPlayer.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
        }
        forceEquipmentSync = true;
    }

    @Override public ItemStack getMainHandItem() { return bukkitPlayer != null ? bukkitPlayer.getInventory().getItemInMainHand() : new ItemStack(Material.AIR); }
    @Override public ItemStack getOffhandItem() { return bukkitPlayer != null ? bukkitPlayer.getInventory().getItemInOffHand() : new ItemStack(Material.AIR); }
    @Override public boolean hasMaterial(Material mat) { return bukkitPlayer != null && bukkitPlayer.getInventory().contains(mat); }
    @Override public boolean selectMaterial(Material mat) { return selectFirstMatching(m -> m == mat); }

    @Override
    public boolean selectFirstMatching(Predicate<Material> matcher) {
        if (bukkitPlayer == null) return false;
        PlayerInventory inv = bukkitPlayer.getInventory();
        for (int i = 0; i < 9; i++) {
            ItemStack item = inv.getItem(i);
            if (item != null && !item.getType().isAir() && matcher.test(item.getType())) {
                if (inv.getHeldItemSlot() != i) { inv.setHeldItemSlot(i); forceEquipmentSync = true; }
                return true;
            }
        }
        for (int i = 9; i < 36; i++) {
            ItemStack item = inv.getItem(i);
            if (item != null && !item.getType().isAir() && matcher.test(item.getType())) {
                ItemStack prev = inv.getItem(8);
                inv.setItem(8, item.clone());
                inv.setItem(i, prev);
                inv.setHeldItemSlot(8);
                forceEquipmentSync = true;
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean selectNonMaterial(Material excluded) {
        if (bukkitPlayer == null) return false;
        PlayerInventory inv = bukkitPlayer.getInventory();
        for (int i = 0; i < 9; i++) {
            ItemStack item = inv.getItem(i);
            if (item == null || item.getType() != excluded) {
                if (inv.getHeldItemSlot() != i) { inv.setHeldItemSlot(i); forceEquipmentSync = true; }
                return true;
            }
        }
        return false;
    }

    @Override public boolean hasOffhand(Material mat) { return bukkitPlayer != null && bukkitPlayer.getInventory().getItemInOffHand().getType() == mat; }

    @Override
    public boolean moveItemToOffhand(Material mat) {
        if (bukkitPlayer == null) return false;
        PlayerInventory inv = bukkitPlayer.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack item = inv.getItem(i);
            if (item != null && item.getType() == mat) {
                ItemStack prevOff = inv.getItemInOffHand();
                inv.setItemInOffHand(item.clone());
                inv.setItem(i, prevOff == null || prevOff.getType().isAir() ? null : prevOff.clone());
                forceEquipmentSync = true;
                return true;
            }
        }
        return false;
    }

    @Override
    public void applyEquipment(ItemStack[] storage, ItemStack[] armor, ItemStack offhand, List<PotionEffect> effects) {
        if (bukkitPlayer == null) return;
        PlayerInventory inv = bukkitPlayer.getInventory();
        inv.clear();
        if (storage != null) {
            ItemStack[] sized = new ItemStack[36];
            System.arraycopy(storage, 0, sized, 0, Math.min(storage.length, 36));
            inv.setStorageContents(sized);
        }
        if (armor != null) {
            ItemStack[] sizedArmor = new ItemStack[4];
            System.arraycopy(armor, 0, sizedArmor, 0, Math.min(armor.length, 4));
            inv.setArmorContents(sizedArmor);
        }
        inv.setItemInOffHand(offhand != null ? offhand : new ItemStack(Material.AIR));
        inv.setHeldItemSlot(0);
        for (PotionEffect active : new ArrayList<>(bukkitPlayer.getActivePotionEffects())) {
            bukkitPlayer.removePotionEffect(active.getType());
        }
        if (effects != null) {
            for (PotionEffect effect : effects) {
                if (effect != null) bukkitPlayer.addPotionEffect(effect);
            }
        }
        forceEquipmentSync = true;
    }
}
