package com.isilently.reinforcement.entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.UUID;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import com.isilently.reinforcement.ReinforceMaterial;
import com.isilently.reinforcement.utils.Utils;

public class ReinforcedBlock {

    public static Map<Material, Entry<Integer, Integer>> Materials = new HashMap<>();
    public static Map<Location, ReinforcedBlock> BlockList = new HashMap<>();

    private Location blockLocation;
    private int breaksLeft; // currentHP
    private ReinforceMaterial materialUsed;
    private Hologram hologram;
    private boolean destroyed = false;
    private UUID owner;
    private long maturationReadyTime;
    private boolean isLodestone;
    private String groupName;
    private int pendingHP;
    private boolean hasRepairPenalty;
    private boolean isDecaying;

    private List<Hologram> hologramList = new ArrayList<>();

    public ReinforcedBlock(Location src, int breaksLeft, ReinforceMaterial materialUsed, UUID owner) {
        if (src.getBlock().getType() == Material.AIR) return;
        this.blockLocation = src;
        this.breaksLeft = breaksLeft;
        this.materialUsed = materialUsed;
        this.hologram = new Hologram(blockLocation, materialUsed.getMaterial());
        this.owner = owner;

        this.isLodestone = false;
        this.groupName = "";
        this.pendingHP = 0;
        this.hasRepairPenalty = false;
        this.isDecaying = false;
        this.maturationReadyTime = System.currentTimeMillis() + (materialUsed.getMaturationTimeMinutes() * 60000L);

        // FIX: The block constructor doesn't inherently have a Player viewing it yet.
        // We just update the text and wait for a player to trigger /rv or /rvi to show it.
        formatHologramName(); 
    }

    public static ReinforcedBlock create(Location src, int breaksLeft, ReinforceMaterial materialUsed, UUID owner) {
        ReinforcedBlock block = new ReinforcedBlock(src, breaksLeft, materialUsed, owner);
        if (block.getLocation() == null) {
            return null;
        }
        BlockList.put(src, block);
        return block;
    }

    public static ReinforcedBlock getAtLocation(Location src) {
        return BlockList.get(src);
    }

    public boolean canAccess(UUID playerUUID, String requiredRole) {
        int playerWeight = 0;
        if (owner.equals(playerUUID)) {
            playerWeight = 5;
        } else {
            com.isilently.reinforcement.entity.Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(this.groupName);
            if (group != null) playerWeight = group.getRoleWeight(playerUUID);
        }

        int requiredWeight = switch (requiredRole.toUpperCase()) {
            case "PRIMARY_OWNER" -> 5;
            case "OWNER" -> 4;
            case "ADMIN" -> 3;
            case "MOD" -> 2;
            case "MEMBER" -> 1;
            default -> 0;
        };

        return playerWeight >= requiredWeight;
    }

    public boolean canAccess(UUID playerUUID) {
        if (owner.equals(playerUUID)) return true;
        Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(this.groupName);
        if (group != null) {
            return group.getMembers().containsKey(playerUUID);
        }
        return false;
    }

    public boolean isMatured() {
        return System.currentTimeMillis() >= maturationReadyTime;
    }

    public void checkDecay() {
        Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(this.groupName);
        if (group == null) return;

        long offlineTime = System.currentTimeMillis() - group.getLastActive();
        long thirtyDays = 30L * 24 * 60 * 60 * 1000;

        if (offlineTime > thirtyDays) {
            this.isDecaying = true;
            this.hasRepairPenalty = true;

            // Example exponential math: lose 10% per day past 30 days
            long daysPast30 = (offlineTime - thirtyDays) / (24 * 60 * 60 * 1000);
            if (daysPast30 > 0) {
                int newHp = this.breaksLeft;
                for (int i = 0; i < daysPast30; i++) {
                    newHp -= (int)(newHp * 0.10);
                }
                // Cap minimum at 1 HP so it doesn't vanish instantly
                this.breaksLeft = Math.max(1, newHp);
            }
        } else {
            // A Bypass member has logged in, stopping active decay.
            // (But hasRepairPenalty remains true until a repair matures)
            this.isDecaying = false;
        }
    }

    public void processMaturation() {
        if (isMatured() && pendingHP > 0) {
            this.breaksLeft = (int) Utils.clamp(breaksLeft + pendingHP, 0, materialUsed.getMaxAllowedBreaks());
            this.pendingHP = 0;
            this.hasRepairPenalty = false;
            formatHologramName();
        }
    }

    // FIX: Requires a Player (can be null for environmental damage)
    public void damageBlock(Location source, Player viewer, int times) {
        checkDecay();
        processMaturation();

        setBreaksLeft(getBreaksLeft() - times);
        if (destroyed) return;
        
        // If a player caused the damage, pop up the hologram dynamically for them
        if (viewer != null) {
            displayNearest(source, viewer, true);
        } else {
            // Environmental damage: just update the text in the background silently
            formatHologramName();
        }
        saveToDatabase();
    }

    public void destroyBlock(boolean tryDropItem) {
        destroyed = true;
        hologram.destroyHologram();

        if (tryDropItem) {}
        
        blockLocation = null;
        BlockList.values().remove(this);
        org.bukkit.plugin.java.JavaPlugin.getPlugin(com.isilently.reinforcement.ReinforcementPlugin.class).getSqlBridge().removeBlock(blockLocation);
    }

    public void setBreaksLeft(int breaks) {
        breaksLeft = breaks;
        if (breaksLeft <= 0) {
            getLocation().getWorld().playSound(getLocation(), Sound.BLOCK_ANVIL_BREAK, 1, 0.5f);
            destroyBlock(false);
        }
    }

    public void reinforceBlock(int amountToReinforce) {
        checkDecay();
        int max = materialUsed.getMaxAllowedBreaks();

        // Stacks the pending HP up to the absolute max, preventing infinite consumption
        if (hasRepairPenalty) {
            this.pendingHP = Math.min(this.pendingHP + amountToReinforce, max);
            this.breaksLeft = 0; 
        } else {
            this.pendingHP = Math.min(this.pendingHP + amountToReinforce, max - this.breaksLeft);
        }

        blockLocation.getWorld().playSound(blockLocation, Sound.BLOCK_GLASS_PLACE, 0.8f, 2);
        
        // Resets the timer to the full duration, penalizing consecutive reinforcements
        this.maturationReadyTime = System.currentTimeMillis() + (materialUsed.getMaturationTimeMinutes() * 60000L);
        formatHologramName();
        saveToDatabase();
    }

    public final void formatHologramName() {
        int displayHP = breaksLeft + pendingHP; 
        int max = materialUsed.getMaxAllowedBreaks();
        
        // 1. Owner / Group Name
        // FIX: Add the @ symbol to personal groups on the hologram
        String ownerDisplay = "";
        if (groupName != null && !groupName.isEmpty()) {
            ownerDisplay = "§b[" + groupName + "] ";
        } else {
            String pName = org.bukkit.Bukkit.getOfflinePlayer(owner).getName();
            ownerDisplay = "§b[@" + (pName != null ? pName : "Unknown") + "] ";
        }
        
        // 2. Maturation / Decay Status & Timer
        String statusPrefix = "";
        if (!isMatured()) {
            long millisLeft = maturationReadyTime - System.currentTimeMillis();
            long minsLeft = Math.max(1, millisLeft / 60000L);
            statusPrefix = "§e[Maturing (+" + pendingHP + ")] [" + minsLeft + "m] ";
        } else if (isDecaying) {
            statusPrefix = "§4[Decaying] ";
        }

        // 3. HP String (CivMC format: "68% (34/50)")
        String hpString = "";
        if (breaksLeft > 0 || isMatured()) {
            int percent = (displayHP * 100) / max;
            hpString = Utils.greenToRed(percent + "% (" + displayHP + "/" + max + ")", displayHP, max);
        }
        
        hologram.setText(ownerDisplay + statusPrefix + hpString);
    }

    public final void displayNearest(Location src, Player viewer, boolean hide) {
        // FIX: Force the block to update its math before spawning the hologram
        checkDecay();
        processMaturation();

        hologram.showHologram(viewer);
        formatHologramName();
        final Vector vec = Utils.getClosestBlockFaceToLocationVisible(src, getLocation());
        getHologram().setPositionRelative(vec);
        hologram.cancelHideDelayed();
        if (hide) hologram.hideHologramDelayed(viewer); // Passes the player to the delayed hider
    }

    private void saveToDatabase() {
        org.bukkit.plugin.java.JavaPlugin.getPlugin(com.isilently.reinforcement.ReinforcementPlugin.class).getSqlBridge().saveBlock(this);
    }

    public void drawTracer(Player target) {
        Location start = this.blockLocation.clone().add(0.5, 0.5, 0.5);
        Location end = target.getLocation().clone().add(0, 1, 0); // Aim for chest height
        org.bukkit.util.Vector dir = end.toVector().subtract(start.toVector());
        double dist = dir.length();
        dir.normalize().multiply(0.5); // 0.5 block spacing for the beam
        
        for (double d = 0; d < dist; d += 0.5) {
            start.add(dir);
            // Spawns a cyan magic crit particle along the line strictly for the target player
            target.spawnParticle(org.bukkit.Particle.ENCHANTED_HIT, start, 1, 0, 0, 0, 0);
        }
    }

    public void drawOutline(Player viewer) {
        boolean isAlly = this.canAccess(viewer.getUniqueId());
        // Green for allies, Red for enemies
        org.bukkit.Particle.DustOptions dust = new org.bukkit.Particle.DustOptions(
                isAlly ? org.bukkit.Color.LIME : org.bukkit.Color.RED, 1.5f);
        
        // Draw the square at the player's current eye-level so they can actually see it
        double y = viewer.getLocation().getY() + 1; 
        double cx = this.blockLocation.getBlockX() + 0.5;
        double cz = this.blockLocation.getBlockZ() + 0.5;
        int r = 50; // The forcefield radius
        
        for (double x = cx - r; x <= cx + r; x += 2) {
            viewer.spawnParticle(org.bukkit.Particle.DUST, x, y, cz - r, 1, dust);
            viewer.spawnParticle(org.bukkit.Particle.DUST, x, y, cz + r, 1, dust);
        }
        for (double z = cz - r; z <= cz + r; z += 2) {
            viewer.spawnParticle(org.bukkit.Particle.DUST, cx - r, y, z, 1, dust);
            viewer.spawnParticle(org.bukkit.Particle.DUST, cx + r, y, z, 1, dust);
        }
    }

    // --- GETTERS AND SETTERS ---
    public int getBreaksLeft() { return breaksLeft; }
    public int getPendingHP() { return pendingHP; }
    public ReinforceMaterial getMaterialUsed() { return materialUsed; }
    public Location getLocation() { return blockLocation; }
    public Hologram getHologram() { return hologram; }
    public List<Hologram> getHologramList() { return hologramList; }
    public UUID getOwner() { return owner; }
    public void setOwner(UUID owner) { this.owner = owner; }
    public long getMaturationReadyTime() { return maturationReadyTime; }
    public void setMaturationReadyTime(long t) { this.maturationReadyTime = t; }
    public boolean isLodestone() { return isLodestone; }
    public void setLodestone(boolean b) { this.isLodestone = b; }
    public String getGroupName() { return groupName; }
    public void setGroupName(String s) { this.groupName = s; }
    public boolean isDecaying() { return isDecaying; }
    public boolean hasRepairPenalty() { return hasRepairPenalty; }
    public void setPendingHP(int pendingHP) { this.pendingHP = pendingHP; }
    public void setHasRepairPenalty(boolean hasRepairPenalty) { this.hasRepairPenalty = hasRepairPenalty; }
}