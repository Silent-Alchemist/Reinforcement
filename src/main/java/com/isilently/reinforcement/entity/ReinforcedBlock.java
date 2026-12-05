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
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Door;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import com.isilently.reinforcement.ReinforceMaterial;
import com.isilently.reinforcement.utils.ConfigurationYaml;
import com.isilently.reinforcement.utils.ForcefieldConfig;
import com.isilently.reinforcement.utils.PlayerSettings;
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
    private long decayLastAppliedAt;
    private long decayGroupLastActive;
    private long forcefieldUpkeepTimestamp;
    private double forcefieldUpkeepRemainder;

    private List<Hologram> hologramList = new ArrayList<>();

    public ReinforcedBlock(Location src, int breaksLeft, ReinforceMaterial materialUsed, UUID owner) {
        Location canonicalLocation = getCanonicalLocation(src);
        if (canonicalLocation == null || canonicalLocation.getWorld() == null
                || canonicalLocation.getBlock().getType() == Material.AIR) return;
        this.blockLocation = canonicalLocation;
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
        this.forcefieldUpkeepTimestamp = maturationReadyTime;

        formatHologramName(); 
    }

    public static ReinforcedBlock create(Location src, int breaksLeft, ReinforceMaterial materialUsed, UUID owner) {
        Location canonicalLocation = getCanonicalLocation(src);
        if (canonicalLocation == null || BlockList.containsKey(canonicalLocation)) return null;
        ReinforcedBlock block = new ReinforcedBlock(canonicalLocation, breaksLeft, materialUsed, owner);
        if (block.getLocation() == null) {
            return null;
        }
        BlockList.put(block.getLocation(), block);
        return block;
    }

    public static ReinforcedBlock getAtLocation(Location src) {
        Location canonicalLocation = getCanonicalLocation(src);
        return canonicalLocation == null ? null : BlockList.get(canonicalLocation);
    }

    public static Location getCanonicalLocation(Location location) {
        if (location == null || location.getWorld() == null) return location;
        Block block = location.getBlock();
        if (block.getBlockData() instanceof Door door && door.getHalf() == Bisected.Half.TOP) {
            block = block.getRelative(BlockFace.DOWN);
        }
        return block.getLocation();
    }

    public boolean canAccess(UUID playerUUID, String requiredRole) {
        Group.Permission permission = switch (requiredRole.toUpperCase()) {
            case "BYPASS" -> Group.Permission.BREAK_BYPASS;
            case "MEMBER", "REPAIR" -> Group.Permission.REPAIR;
            case "CONTAINER" -> Group.Permission.CONTAINERS;
            case "INTERACT" -> Group.Permission.DOORS_INTERACT;
            case "REDSTONE" -> Group.Permission.REDSTONE;
            default -> null;
        };
        return permission != null && canAccess(playerUUID, permission);
    }

    public boolean canAccess(UUID playerUUID, Group.Permission permission) {
        Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(this.groupName);
        if (group != null) return group.hasPermission(playerUUID, permission);
        return owner.equals(playerUUID);
    }

    public boolean canAccess(UUID playerUUID) {
        Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(this.groupName);
        if (group != null) {
            return group.getOwner().equals(playerUUID) || group.getMembers().containsKey(playerUUID);
        }
        return owner.equals(playerUUID);
    }

    public boolean isMatured() {
        return System.currentTimeMillis() >= maturationReadyTime;
    }

    public void checkDecay() {
        Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(this.groupName);
        if (group == null) {
            isDecaying = false;
            return;
        }

        int graceDays = Math.max(0,
                ConfigurationYaml.getInt("reinforcement_decay_grace_days", 30));
        int decayPercent = Math.max(0,
                Math.min(100, ConfigurationYaml.getInt("reinforcement_decay_percent_per_day", 10)));
        if (decayPercent == 0) {
            boolean changed = isDecaying || hasRepairPenalty;
            isDecaying = false;
            hasRepairPenalty = false;
            if (changed) {
                formatHologramName();
                saveToDatabase();
            }
            return;
        }

        long now = System.currentTimeMillis();
        long groupLastActive = group.getLastActive();
        boolean activityBaselineChanged = decayGroupLastActive != groupLastActive;
        if (activityBaselineChanged) {
            decayGroupLastActive = groupLastActive;
            decayLastAppliedAt = 0;
        }

        long dayMillis = 24L * 60 * 60 * 1000;
        long decayStartsAt = groupLastActive + (long) graceDays * dayMillis;
        boolean wasDecaying = isDecaying;
        if (now <= decayStartsAt) {
            isDecaying = false;
            if (activityBaselineChanged || wasDecaying) {
                formatHologramName();
                saveToDatabase();
            }
            return;
        }

        long lastAppliedAt = Math.max(decayLastAppliedAt, decayStartsAt);
        long daysDue = (now - lastAppliedAt) / dayMillis;
        if (daysDue <= 0) {
            if (activityBaselineChanged) {
                isDecaying = false;
                formatHologramName();
                saveToDatabase();
            }
            return;
        }

        isDecaying = true;
        hasRepairPenalty = true;
        int newHP = breaksLeft;
        for (long day = 0; day < daysDue && newHP > 1; day++) {
            int dailyLoss = Math.max(1, (int) ((long) newHP * decayPercent / 100));
            newHP = Math.max(1, newHP - dailyLoss);
        }
        breaksLeft = newHP;
        decayLastAppliedAt = lastAppliedAt + daysDue * dayMillis;
        formatHologramName();
        saveToDatabase();
    }

    public void processMaturation() {
        if (isMatured() && pendingHP > 0) {
            this.breaksLeft = (int) Utils.clamp(breaksLeft + pendingHP, 0, materialUsed.getMaxAllowedBreaks());
            this.pendingHP = 0;
            this.hasRepairPenalty = false;
            formatHologramName();
        }
    }

    public void processForcefieldUpkeep() {
        if (!isLodestone || !ForcefieldConfig.isEnabled() || destroyed || blockLocation == null) return;

        long now = System.currentTimeMillis();
        int intervalHours = Math.max(1,
                ConfigurationYaml.getInt("reinforcement_forcefield_upkeep_interval_hours", 6));
        int daysToZero = ConfigurationYaml.getInt("reinforcement_forcefield_upkeep_days_to_zero", 14);
        long intervalMillis = intervalHours * 60L * 60L * 1000L;
        if (daysToZero <= 0) {
            if (now - forcefieldUpkeepTimestamp >= intervalMillis) {
                forcefieldUpkeepTimestamp = now;
                forcefieldUpkeepRemainder = 0;
                saveToDatabase();
            }
            return;
        }

        if (!isMatured()) return;
        processMaturation();

        if (forcefieldUpkeepTimestamp <= 0) {
            forcefieldUpkeepTimestamp = maturationReadyTime > 0 ? maturationReadyTime : now;
        }
        if (forcefieldUpkeepTimestamp < maturationReadyTime) {
            forcefieldUpkeepTimestamp = maturationReadyTime;
            forcefieldUpkeepRemainder = 0;
        }

        long elapsed = now - forcefieldUpkeepTimestamp;
        if (elapsed < intervalMillis) return;

        long intervalsDue = elapsed / intervalMillis;
        int maxHP = materialUsed.getMaxAllowedBreaks();
        if (maxHP <= 0) return;

        forcefieldUpkeepTimestamp += intervalsDue * intervalMillis;
        double accruedDamage = forcefieldUpkeepRemainder
                + ((double) intervalsDue * intervalMillis * maxHP)
                        / (daysToZero * 24d * 60d * 60d * 1000d);
        if (accruedDamage >= breaksLeft) {
            forcefieldUpkeepRemainder = 0;
            setBreaksLeft(0);
            return;
        }

        int damage = (int) Math.floor(accruedDamage);
        forcefieldUpkeepRemainder = accruedDamage - damage;
        if (damage > 0) {
            breaksLeft -= damage;
        }
        formatHologramName();
        saveToDatabase();
    }

    public void damageBlock(Location source, Player viewer, int times) {
        processForcefieldUpkeep();
        if (destroyed) return;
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
        
        Location destroyedLocation = blockLocation;
        blockLocation = null;
        BlockList.values().remove(this);
        org.bukkit.plugin.java.JavaPlugin.getPlugin(com.isilently.reinforcement.ReinforcementPlugin.class).getSqlBridge().removeBlock(destroyedLocation);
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
        if (isLodestone) {
            this.forcefieldUpkeepTimestamp = maturationReadyTime;
            this.forcefieldUpkeepRemainder = 0;
        }
        formatHologramName();
        saveToDatabase();
    }

    public final void formatHologramName() {
        int displayHP = breaksLeft + pendingHP; 
        int max = materialUsed.getMaxAllowedBreaks();
        
        String groupDisplay = "";
        if (groupName != null && !groupName.isEmpty()) {
            groupDisplay = "§b[" + groupName + "] ";
        } else {
            String pName = org.bukkit.Bukkit.getOfflinePlayer(owner).getName();
            groupDisplay = "§b[@" + (pName != null ? pName : "Unknown") + "] ";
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

        Map<Integer, String> textVariants = new HashMap<>();
        if (breaksLeft > 0 || isMatured()) {
            int percent = max > 0 ? (displayHP * 100) / max : 0;
            for (int format = 0; format < 8; format++) {
                boolean showGroup = (format & PlayerSettings.GROUP_LABEL) != 0;
                boolean showPercentage = (format & PlayerSettings.PERCENTAGE) != 0;
                boolean showMaximumHp = (format & PlayerSettings.MAXIMUM_HP) != 0;

                String hpString;
                if (showPercentage) {
                    hpString = percent + "% " + (showMaximumHp
                            ? "(" + displayHP + "/" + max + ")"
                            : Integer.toString(displayHP));
                } else if (showMaximumHp) {
                    hpString = displayHP + "/" + max;
                } else {
                    hpString = Integer.toString(displayHP);
                }

                String groupPrefix = showGroup ? groupDisplay : "";
                textVariants.put(format,
                        groupPrefix + statusPrefix + Utils.greenToRed(hpString, displayHP, max));
            }
        } else {
            for (int format = 0; format < 8; format++) {
                textVariants.put(format,
                        ((format & PlayerSettings.GROUP_LABEL) != 0 ? groupDisplay : "") + statusPrefix);
            }
        }

        hologram.setText(textVariants);
    }

    public final void displayNearest(Location src, Player viewer, boolean hide) {
        displayNearest(src, viewer, hide, false);
    }

    public final void displayNearestDetailed(Location src, Player viewer, boolean hide) {
        displayNearest(src, viewer, hide, true);
    }

    private void displayNearest(Location src, Player viewer, boolean hide, boolean detailed) {
        checkDecay();
        processMaturation();

        formatHologramName();
        PlayerSettings settings = org.bukkit.plugin.java.JavaPlugin
                .getPlugin(com.isilently.reinforcement.ReinforcementPlugin.class)
                .getSqlBridge().getPlayerSettings(viewer.getUniqueId());
        hologram.showHologram(viewer, settings.hologramFormat(detailed));
        final Vector vec = Utils.getClosestBlockFaceToLocationVisible(src, getLocation());
        getHologram().setPositionRelative(vec);
        hologram.cancelHideDelayed(viewer);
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
        int r = ForcefieldConfig.getRadius();
        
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
    public void setLodestone(boolean b) {
        this.isLodestone = b;
        if (b && forcefieldUpkeepTimestamp <= 0) {
            forcefieldUpkeepTimestamp = maturationReadyTime;
        }
    }
    public long getForcefieldUpkeepTimestamp() { return forcefieldUpkeepTimestamp; }
    public double getForcefieldUpkeepRemainder() { return forcefieldUpkeepRemainder; }
    public void setForcefieldUpkeepState(long timestamp, double remainder) {
        this.forcefieldUpkeepTimestamp = timestamp;
        this.forcefieldUpkeepRemainder = Double.isFinite(remainder)
                ? Math.max(0, Math.min(remainder, 0.999999999))
                : 0;
    }
    public long getDecayLastAppliedAt() { return decayLastAppliedAt; }
    public long getDecayGroupLastActive() { return decayGroupLastActive; }
    public void setDecayState(long lastAppliedAt, long groupLastActive) {
        this.decayLastAppliedAt = lastAppliedAt;
        this.decayGroupLastActive = groupLastActive;
    }
    public String getGroupName() { return groupName; }
    public void setGroupName(String s) { this.groupName = s; }
    public boolean isDecaying() { return isDecaying; }
    public boolean hasRepairPenalty() { return hasRepairPenalty; }
    public void setPendingHP(int pendingHP) { this.pendingHP = pendingHP; }
    public void setHasRepairPenalty(boolean hasRepairPenalty) { this.hasRepairPenalty = hasRepairPenalty; }
}