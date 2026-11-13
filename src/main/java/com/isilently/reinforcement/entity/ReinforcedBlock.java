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

        displayNearest(src);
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
        if (owner.equals(playerUUID)) return true;
        Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(this.groupName);
        if (group != null) {
            return group.hasRole(playerUUID, requiredRole);
        }
        return false;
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

    public void damageBlock(Location source, int times) {
        checkDecay();
        processMaturation();

        // Normal damage applies to the current HP. 
        // If the block breaks completely before the timer finishes, it gets destroyed and the repair is lost.
        // If it survives the attack, the maturation timer continues ticking in the background uninterrupted.
        setBreaksLeft(getBreaksLeft() - times);
        
        if (destroyed) return;
        displayNearest(source);
    }

    public void destroyBlock(boolean tryDropItem) {
        destroyed = true;
        hologram.destroyHologram();

        if (tryDropItem) {}
        
        blockLocation = null;
        BlockList.values().remove(this);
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

        if (hasRepairPenalty) {
            // Penalty Math: HP doesn't stack. It just sets to the repair amount.
            // E.g., 54 HP + 300 HP Repair = 300 Pending.
            this.pendingHP = amountToReinforce;
            this.breaksLeft = 0; // Temporarily weak until maturation
        } else {
            // Normal repair math
            this.pendingHP = amountToReinforce;
        }

        blockLocation.getWorld().playSound(blockLocation, Sound.BLOCK_GLASS_PLACE, 0.8f, 2);
        this.maturationReadyTime = System.currentTimeMillis() + (materialUsed.getMaturationTimeMinutes() * 60000L);
        formatHologramName();
    }

    final void formatHologramName() {
        int displayHP = breaksLeft + pendingHP; // Show total expected HP
        if (!isMatured()) {
            hologram.setText("§e[Maturing] §r" + Utils.greenToRed(displayHP + "", displayHP, materialUsed.getMaxAllowedBreaks()));
        } else if (isDecaying) {
            hologram.setText("§4[Decaying] §r" + Utils.greenToRed(displayHP + "", displayHP, materialUsed.getMaxAllowedBreaks()));
        } else {
            hologram.setText(Utils.greenToRed(displayHP + "", displayHP, materialUsed.getMaxAllowedBreaks()));
        }
    }

    public final void displayNearest(Location src) {
        displayNearest(src, true);
    }

    public final void displayNearest(Location src, boolean hide) {
        hologram.showHologram();
        formatHologramName();
        final Vector vec = Utils.getClosestBlockFaceToLocationVisible(src, getLocation());
        getHologram().setPositionRelative(vec);
        hologram.cancelHideDelayed();
        if (hide) hologram.hideHologramDelayed();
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