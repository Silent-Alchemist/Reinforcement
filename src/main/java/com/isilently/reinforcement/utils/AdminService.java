package com.isilently.reinforcement.utils;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.sql.SQLException;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import com.isilently.reinforcement.ReinforcementPlugin;
import com.isilently.reinforcement.entity.Group;
import com.isilently.reinforcement.entity.ReinforcedBlock;

public final class AdminService {
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private AdminService() {}

    public static Group resolveGroup(String identifier) {
        if (identifier == null || identifier.isBlank()) return null;
        String value = identifier.trim();
        if (value.regionMatches(true, 0, "ID:", 0, 3)) {
            return resolveGroupId(value.substring(3));
        }

        Group group = GroupManager.getGroup(value);
        if (group != null) return group;
        return resolveGroupId(value);
    }

    private static Group resolveGroupId(String value) {
        try {
            return GroupManager.getGroupById(Long.parseLong(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static int countGroupReinforcements(Group group) {
        int count = 0;
        for (ReinforcedBlock block : ReinforcedBlock.BlockList.values()) {
            if (group.getName().equalsIgnoreCase(block.getGroupName())) count++;
        }
        return count;
    }

    public static int countGroupForcefields(Group group) {
        int count = 0;
        for (ReinforcedBlock block : ReinforcedBlock.BlockList.values()) {
            if (ForcefieldConfig.isEnabled() && block.isLodestone()
                    && group.getName().equalsIgnoreCase(block.getGroupName())) count++;
        }
        return count;
    }

    public static boolean isPersonalGroup(Group group) {
        return group.getName().startsWith("@");
    }

    public static boolean setMemberRole(Group group, UUID memberId, String role, String actor) {
        String oldRole = group.getMembers().get(memberId);
        String normalizedRole = role.toUpperCase(java.util.Locale.ROOT);
        if (oldRole == null || group.getOwner().equals(memberId)
                || !List.of("OWNER", "ADMIN", "MOD", "MEMBER").contains(normalizedRole)) {
            return false;
        }

        group.addMember(memberId, normalizedRole);
        if (!getPlugin().getSqlBridge().saveGroup(group)) {
            group.addMember(memberId, oldRole);
            return false;
        }
        getPlugin().getLogger().info("Admin " + actor + " set " + getPlayerName(memberId)
                + " to " + normalizedRole + " in group ID:" + group.getId() + " (" + group.getName() + ").");
        return true;
    }

    public static boolean removeGroupMember(Group group, UUID memberId, String actor) {
        String oldRole = group.getMembers().get(memberId);
        if (oldRole == null || group.getOwner().equals(memberId)) return false;

        group.removeMember(memberId);
        if (!getPlugin().getSqlBridge().saveGroup(group)) {
            group.addMember(memberId, oldRole);
            return false;
        }
        getPlugin().getLogger().info("Admin " + actor + " removed " + getPlayerName(memberId)
                + " from group ID:" + group.getId() + " (" + group.getName() + ").");
        return true;
    }

    public static boolean transferPrimaryOwner(Group group, UUID newOwnerId, String actor) {
        UUID oldOwnerId = group.getOwner();
        if (oldOwnerId.equals(newOwnerId) || !group.getMembers().containsKey(newOwnerId)) return false;

        String oldOwnerRole = group.getMembers().get(oldOwnerId);
        String newOwnerRole = group.getMembers().get(newOwnerId);
        String oldName = group.getName();
        String newName = oldName;
        if (isPersonalGroup(group)) {
            String newOwnerName = Bukkit.getOfflinePlayer(newOwnerId).getName();
            if (newOwnerName == null) return false;
            newName = "@" + newOwnerName;
            Group nameCollision = GroupManager.getGroup(newName);
            if (nameCollision != null && nameCollision != group) return false;
            if (!renameGroupReferences(group, oldName, newName)) return false;
        }

        group.setOwner(newOwnerId);
        group.addMember(newOwnerId, "OWNER");
        group.addMember(oldOwnerId, "ADMIN");
        if (!getPlugin().getSqlBridge().saveGroup(group)) {
            group.setOwner(oldOwnerId);
            restoreRole(group, oldOwnerId, oldOwnerRole);
            restoreRole(group, newOwnerId, newOwnerRole);
            if (!oldName.equals(newName)) renameGroupReferences(group, newName, oldName);
            return false;
        }

        getPlugin().getLogger().info("Admin " + actor + " transferred primary ownership of group ID:"
                + group.getId() + " (" + group.getName() + ") to " + getPlayerName(newOwnerId) + ".");
        return true;
    }

    private static void restoreRole(Group group, UUID memberId, String role) {
        if (role == null) {
            group.removeMember(memberId);
        } else {
            group.addMember(memberId, role);
        }
    }

    private static boolean renameGroupReferences(Group group, String oldName, String newName) {
        if (!getPlugin().getSqlBridge().renameGroup(oldName, newName)) return false;
        GroupManager.renameGroupInMemory(oldName, newName);
        for (ReinforcedBlock block : ReinforcedBlock.BlockList.values()) {
            if (oldName.equalsIgnoreCase(block.getGroupName())) {
                block.setGroupName(newName);
                block.formatHologramName();
            }
        }
        return true;
    }

    public static long getLastLogin(UUID playerId) {
        long recordedLogin = getPlugin().getSqlBridge().getPlayerLastLogin(playerId);
        if (recordedLogin > 0) return recordedLogin;
        return Bukkit.getOfflinePlayer(playerId).getLastPlayed();
    }

    public static String formatLastLogin(long timestamp) {
        return timestamp <= 0 ? "Never recorded" : DATE_FORMAT.format(Instant.ofEpochMilli(timestamp));
    }

    public static boolean deleteGroup(Group group, String actor) {
        if (isPersonalGroup(group)) return false;
        if (!getPlugin().getSqlBridge().deleteGroupAndReinforcements(group.getName())) {
            return false;
        }

        int removed = 0;
        for (ReinforcedBlock block : new ArrayList<>(ReinforcedBlock.BlockList.values())) {
            if (group.getName().equalsIgnoreCase(block.getGroupName())) {
                block.destroyBlock(false);
                removed++;
            }
        }
        GroupManager.deleteGroup(group.getName());
        getPlugin().getLogger().info("Admin " + actor + " deleted group ID:" + group.getId()
                + " (" + group.getName() + ") and " + removed + " loaded reinforcement(s).");
        return true;
    }

    public static int clearGroupReinforcements(Group group, String actor) {
        int removed = getPlugin().getSqlBridge().deleteReinforcementsForGroup(group.getName());
        if (removed < 0) return -1;
        for (ReinforcedBlock block : new ArrayList<>(ReinforcedBlock.BlockList.values())) {
            if (group.getName().equalsIgnoreCase(block.getGroupName())) {
                block.destroyBlock(false);
            }
        }
        getPlugin().getLogger().info("Admin " + actor + " cleared " + removed
                + " reinforcement record(s) from group ID:" + group.getId() + " (" + group.getName() + ").");
        return removed;
    }

    public static boolean removeReinforcement(Location location, String actor) {
        ReinforcedBlock block = ReinforcedBlock.getAtLocation(location);
        if (block == null) return false;
        Location reinforcementLocation = block.getLocation().clone();
        block.destroyBlock(false);
        getPlugin().getLogger().info("Admin " + actor + " removed reinforcement at " + formatLocation(reinforcementLocation));
        return true;
    }

    public static int purgeAir(Location center, int radius, String actor) {
        int removed = 0;
        List<Location> orphanedLocations;
        try {
            orphanedLocations = getPlugin().getSqlBridge().findAirReinforcements(center, radius);
        } catch (SQLException e) {
            getPlugin().getLogger().log(Level.SEVERE, "Failed to scan for air-block reinforcements.", e);
            return -1;
        }

        for (Location location : orphanedLocations) {
            ReinforcedBlock block = ReinforcedBlock.getAtLocation(location);
            if (block != null) {
                block.destroyBlock(false);
            } else {
                getPlugin().getSqlBridge().removeBlock(location);
            }
            removed++;
        }

        getPlugin().getLogger().log(Level.INFO, "Admin {0} purged {1} orphaned reinforcement(s) within {2} blocks of {3}.",
                new Object[] {actor, removed, radius, formatLocation(center)});
        return removed;
    }

    public static int countAirReinforcements(Location center, int radius) {
        try {
            return getPlugin().getSqlBridge().findAirReinforcements(center, radius).size();
        } catch (SQLException e) {
            getPlugin().getLogger().log(Level.SEVERE, "Failed to scan for air-block reinforcements.", e);
            return -1;
        }
    }

    public static String formatLocation(Location location) {
        return location.getWorld().getName() + " " + location.getBlockX() + " "
                + location.getBlockY() + " " + location.getBlockZ();
    }

    public static String getPlayerName(UUID playerId) {
        Player player = Bukkit.getPlayer(playerId);
        if (player != null) return player.getName();
        String name = Bukkit.getOfflinePlayer(playerId).getName();
        return name == null ? playerId.toString() : name;
    }

    private static ReinforcementPlugin getPlugin() {
        return JavaPlugin.getPlugin(ReinforcementPlugin.class);
    }
}
