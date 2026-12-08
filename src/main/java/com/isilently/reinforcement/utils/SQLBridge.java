package com.isilently.reinforcement.utils;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.plugin.java.JavaPlugin;

import com.isilently.reinforcement.ReinforceMaterial;
import com.isilently.reinforcement.entity.Group;
import com.isilently.reinforcement.entity.ReinforcedBlock;

public class SQLBridge {
    private Connection con;
    private final JavaPlugin plugin;
    private final Map<UUID, PlayerSettings> playerSettingsCache = new HashMap<>();

    public SQLBridge(JavaPlugin plugin) {
        this.plugin = plugin;
        connect();
        setupTables();
    }

    private void connect() {
        try {
            File dataFolder = plugin.getDataFolder();
            if (!dataFolder.exists()) {
                dataFolder.mkdirs();
            }
            File dbFile = new File(dataFolder, "reinforcements.db");
            String url = "jdbc:sqlite:" + dbFile.getAbsolutePath();
            con = DriverManager.getConnection(url);
            try (Statement st = con.createStatement()) {
                st.execute("PRAGMA foreign_keys = ON;");
            }
            
            plugin.getLogger().info("Successfully connected to Reinforcement SQLite database.");
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to connect to SQLite database!", e);
        }
    }

    private void setupTables() {
        try (java.sql.Statement stm = con.createStatement()) {
            stm.execute("CREATE TABLE IF NOT EXISTS groups (" +
                    "GroupName TEXT PRIMARY KEY, " +
                    "OwnerUUID TEXT NOT NULL, " +
                    "LastActive INTEGER NOT NULL, " +
                    "PublicInteract BOOLEAN NOT NULL DEFAULT 0, " +
                    "PublicContainer BOOLEAN NOT NULL DEFAULT 0, " +
                    "PublicRedstone BOOLEAN NOT NULL DEFAULT 0" +
                    ");");

            stm.execute("CREATE TABLE IF NOT EXISTS group_admin_ids (" +
                    "GroupID INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "GroupName TEXT NOT NULL UNIQUE, " +
                    "FOREIGN KEY (GroupName) REFERENCES groups(GroupName) ON DELETE CASCADE" +
                    ");");
            stm.execute("INSERT OR IGNORE INTO group_admin_ids (GroupName) " +
                    "SELECT GroupName FROM groups ORDER BY rowid;");
            stm.execute("CREATE TABLE IF NOT EXISTS player_activity (" +
                    "PlayerUUID TEXT PRIMARY KEY, " +
                    "LastLogin INTEGER NOT NULL" +
                    ");");
            stm.execute("CREATE TABLE IF NOT EXISTS player_settings (" +
                    "PlayerUUID TEXT PRIMARY KEY, " +
                    "ShowGroup BOOLEAN NOT NULL DEFAULT 0, " +
                    "ShowPercentage BOOLEAN NOT NULL DEFAULT 0, " +
                    "ShowMaximumHP BOOLEAN NOT NULL DEFAULT 0, " +
                    "ShowReinforcementMaterial BOOLEAN NOT NULL DEFAULT 1, " +
                    "FilterByHeldTier BOOLEAN NOT NULL DEFAULT 0, " +
                    "GroupFilterID INTEGER NOT NULL DEFAULT 0" +
                    ");");

            stm.execute("CREATE TABLE IF NOT EXISTS group_members (" +
                    "GroupName TEXT NOT NULL, " +
                    "PlayerUUID TEXT NOT NULL, " +
                    "Role TEXT NOT NULL, " +
                    "PRIMARY KEY (GroupName, PlayerUUID), " +
                    "FOREIGN KEY (GroupName) REFERENCES groups(GroupName) ON DELETE CASCADE" +
                    ");");

            stm.execute("CREATE TABLE IF NOT EXISTS group_permissions (" +
                    "GroupName TEXT NOT NULL, " +
                    "Role TEXT NOT NULL, " +
                    "Permission TEXT NOT NULL, " +
                    "Allowed BOOLEAN NOT NULL, " +
                    "PRIMARY KEY (GroupName, Role, Permission), " +
                    "FOREIGN KEY (GroupName) REFERENCES groups(GroupName) ON DELETE CASCADE" +
                    ");");

            stm.execute("CREATE TABLE IF NOT EXISTS reinforced_blocks (" +
                    "World TEXT NOT NULL, " +
                    "X INTEGER NOT NULL, " +
                    "Y INTEGER NOT NULL, " +
                    "Z INTEGER NOT NULL, " +
                    "GroupName TEXT NOT NULL, " +
                    "MaterialType TEXT NOT NULL, " +
                    "OwnerUUID TEXT NOT NULL, " +
                    "CurrentHP INTEGER NOT NULL, " +
                    "PendingHP INTEGER NOT NULL DEFAULT 0, " +
                    "PendingMaterials INTEGER NOT NULL DEFAULT 0, " +
                    "InvestedMaterials INTEGER NOT NULL DEFAULT -1, " +
                    "MaturityTimestamp INTEGER NOT NULL DEFAULT 0, " +
                    "HasRepairPenalty BOOLEAN NOT NULL DEFAULT 0, " +
                    "DecayLastAppliedAt INTEGER NOT NULL DEFAULT 0, " +
                    "DecayGroupLastActive INTEGER NOT NULL DEFAULT 0, " +
                    "IsLodestone BOOLEAN NOT NULL DEFAULT 0, " +
                    "ForcefieldUpkeepTimestamp INTEGER NOT NULL DEFAULT 0, " +
                    "ForcefieldUpkeepRemainder REAL NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY (World, X, Y, Z)" +
                    ");");

        } catch (java.sql.SQLException e) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Could not create Reinforcement tables!", e);
        }

        ensureBlockColumn("IsLodestone", "BOOLEAN NOT NULL DEFAULT 0");
        ensureBlockColumn("PendingMaterials", "INTEGER NOT NULL DEFAULT 0");
        ensureBlockColumn("InvestedMaterials", "INTEGER NOT NULL DEFAULT -1");
        ensureBlockColumn("DecayLastAppliedAt", "INTEGER NOT NULL DEFAULT 0");
        ensureBlockColumn("DecayGroupLastActive", "INTEGER NOT NULL DEFAULT 0");
        ensureBlockColumn("ForcefieldUpkeepTimestamp", "INTEGER NOT NULL DEFAULT 0");
        ensureBlockColumn("ForcefieldUpkeepRemainder", "REAL NOT NULL DEFAULT 0");
        ensurePlayerSettingsMaterialColumn();
    }

    private void ensurePlayerSettingsMaterialColumn() {
        try (Statement stmt = con.createStatement();
             ResultSet columns = stmt.executeQuery("PRAGMA table_info(player_settings)")) {
            while (columns.next()) {
                if ("ShowReinforcementMaterial".equalsIgnoreCase(columns.getString("name"))) {
                    return;
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to inspect player_settings schema.", e);
            return;
        }

        try (Statement stmt = con.createStatement()) {
            stmt.execute("ALTER TABLE player_settings ADD COLUMN "
                    + "ShowReinforcementMaterial BOOLEAN NOT NULL DEFAULT 1");
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE,
                    "Failed to add ShowReinforcementMaterial to player_settings.", e);
        }
    }

    private void ensureBlockColumn(String column, String definition) {
        try (Statement stmt = con.createStatement();
             ResultSet columns = stmt.executeQuery("PRAGMA table_info(reinforced_blocks)")) {
            while (columns.next()) {
                if (column.equalsIgnoreCase(columns.getString("name"))) {
                    return;
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to inspect reinforced_blocks schema.", e);
            return;
        }

        try (Statement stmt = con.createStatement()) {
            stmt.execute("ALTER TABLE reinforced_blocks ADD COLUMN " + column + " " + definition);
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to add " + column + " to reinforced_blocks.", e);
        }
    }

    public Connection getConnection() {
        return con;
    }

    // --- GROUP QUERIES ---

    public boolean saveGroup(Group group) {
        String sql = "INSERT INTO groups (GroupName, OwnerUUID, LastActive, PublicInteract, PublicContainer, PublicRedstone) " +
                "VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT(GroupName) DO UPDATE SET " +
                "OwnerUUID = excluded.OwnerUUID, LastActive = excluded.LastActive, " +
                "PublicInteract = excluded.PublicInteract, PublicContainer = excluded.PublicContainer, " +
                "PublicRedstone = excluded.PublicRedstone";
        boolean previousAutoCommit = true;
        try {
            previousAutoCommit = con.getAutoCommit();
            con.setAutoCommit(false);
            long groupId;
            try (PreparedStatement pstmt = con.prepareStatement(sql)) {
                pstmt.setString(1, group.getName());
                pstmt.setString(2, group.getOwner().toString());
                pstmt.setLong(3, group.getLastActive());
                pstmt.setBoolean(4, group.isPublicInteract());
                pstmt.setBoolean(5, group.isPublicContainer());
                pstmt.setBoolean(6, group.isPublicRedstone());
                pstmt.executeUpdate();
                groupId = ensureGroupId(group.getName());
            }

            try (PreparedStatement del = con.prepareStatement("DELETE FROM group_members WHERE GroupName = ?")) {
                del.setString(1, group.getName());
                del.executeUpdate();
            }

            String memSql = "INSERT INTO group_members (GroupName, PlayerUUID, Role) VALUES (?, ?, ?)";
            try (PreparedStatement memStmt = con.prepareStatement(memSql)) {
                for (java.util.Map.Entry<UUID, String> entry : group.getMembers().entrySet()) {
                    memStmt.setString(1, group.getName());
                    memStmt.setString(2, entry.getKey().toString());
                    memStmt.setString(3, entry.getValue());
                    memStmt.addBatch();
                }
                memStmt.executeBatch();
            }

            try (PreparedStatement del = con.prepareStatement("DELETE FROM group_permissions WHERE GroupName = ?")) {
                del.setString(1, group.getName());
                del.executeUpdate();
            }

            String permissionSql = "INSERT INTO group_permissions (GroupName, Role, Permission, Allowed) VALUES (?, ?, ?, ?)";
            try (PreparedStatement permissionStmt = con.prepareStatement(permissionSql)) {
                for (java.util.Map.Entry<String, java.util.Map<Group.Permission, Boolean>> roleEntry
                        : group.getPermissionOverrides().entrySet()) {
                    for (java.util.Map.Entry<Group.Permission, Boolean> permissionEntry
                            : roleEntry.getValue().entrySet()) {
                        permissionStmt.setString(1, group.getName());
                        permissionStmt.setString(2, roleEntry.getKey());
                        permissionStmt.setString(3, permissionEntry.getKey().name());
                        permissionStmt.setBoolean(4, permissionEntry.getValue());
                        permissionStmt.addBatch();
                    }
                }
                permissionStmt.executeBatch();
            }

            con.commit();
            group.setId(groupId);
            return true;
        } catch (SQLException e) {
            try {
                con.rollback();
            } catch (SQLException rollbackError) {
                e.addSuppressed(rollbackError);
            }
            plugin.getLogger().log(Level.SEVERE, "Failed to save group: " + group.getName(), e);
            return false;
        } finally {
            try {
                con.setAutoCommit(previousAutoCommit);
            } catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to restore SQLite state after saving group.", e);
            }
        }
    }

    private long ensureGroupId(String groupName) throws SQLException {
        try (PreparedStatement insert = con.prepareStatement(
                "INSERT OR IGNORE INTO group_admin_ids (GroupName) VALUES (?)")) {
            insert.setString(1, groupName);
            insert.executeUpdate();
        }
        try (PreparedStatement select = con.prepareStatement(
                "SELECT GroupID FROM group_admin_ids WHERE GroupName = ?")) {
            select.setString(1, groupName);
            try (ResultSet rs = select.executeQuery()) {
                return rs.next() ? rs.getLong("GroupID") : 0;
            }
        }
    }

    public long getGroupId(String groupName) {
        try (PreparedStatement select = con.prepareStatement(
                "SELECT GroupID FROM group_admin_ids WHERE GroupName = ?")) {
            select.setString(1, groupName);
            try (ResultSet rs = select.executeQuery()) {
                return rs.next() ? rs.getLong("GroupID") : 0;
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to get ID for group: " + groupName, e);
            return 0;
        }
    }

    public void recordPlayerLogin(UUID playerId, long loginTime) {
        String sql = "INSERT INTO player_activity (PlayerUUID, LastLogin) VALUES (?, ?) " +
                "ON CONFLICT(PlayerUUID) DO UPDATE SET LastLogin = excluded.LastLogin";
        try (PreparedStatement pstmt = con.prepareStatement(sql)) {
            pstmt.setString(1, playerId.toString());
            pstmt.setLong(2, loginTime);
            pstmt.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to record player login: " + playerId, e);
        }
    }

    public long getPlayerLastLogin(UUID playerId) {
        try (PreparedStatement pstmt = con.prepareStatement(
                "SELECT LastLogin FROM player_activity WHERE PlayerUUID = ?")) {
            pstmt.setString(1, playerId.toString());
            try (ResultSet rs = pstmt.executeQuery()) {
                return rs.next() ? rs.getLong("LastLogin") : 0;
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to get last login for player: " + playerId, e);
            return 0;
        }
    }

    public PlayerSettings getPlayerSettings(UUID playerId) {
        PlayerSettings cached = playerSettingsCache.get(playerId);
        if (cached != null) {
            return cached;
        }

        String sql = "SELECT ShowGroup, ShowPercentage, ShowMaximumHP, ShowReinforcementMaterial, " +
                "FilterByHeldTier, GroupFilterID " +
                "FROM player_settings WHERE PlayerUUID = ?";
        try (PreparedStatement pstmt = con.prepareStatement(sql)) {
            pstmt.setString(1, playerId.toString());
            try (ResultSet rs = pstmt.executeQuery()) {
                PlayerSettings settings = rs.next()
                        ? new PlayerSettings(
                                rs.getBoolean("ShowGroup"),
                                rs.getBoolean("ShowPercentage"),
                                rs.getBoolean("ShowMaximumHP"),
                                rs.getBoolean("ShowReinforcementMaterial"),
                                rs.getBoolean("FilterByHeldTier"),
                                rs.getLong("GroupFilterID"))
                        : PlayerSettings.defaults();
                playerSettingsCache.put(playerId, settings);
                return settings;
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to load settings for player: " + playerId, e);
            return PlayerSettings.defaults();
        }
    }

    public boolean savePlayerSettings(UUID playerId, PlayerSettings settings) {
        String sql = "INSERT INTO player_settings " +
                "(PlayerUUID, ShowGroup, ShowPercentage, ShowMaximumHP, ShowReinforcementMaterial, " +
                "FilterByHeldTier, GroupFilterID) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT(PlayerUUID) DO UPDATE SET " +
                "ShowGroup = excluded.ShowGroup, ShowPercentage = excluded.ShowPercentage, " +
                "ShowMaximumHP = excluded.ShowMaximumHP, " +
                "ShowReinforcementMaterial = excluded.ShowReinforcementMaterial, " +
                "FilterByHeldTier = excluded.FilterByHeldTier, " +
                "GroupFilterID = excluded.GroupFilterID";
        try (PreparedStatement pstmt = con.prepareStatement(sql)) {
            pstmt.setString(1, playerId.toString());
            pstmt.setBoolean(2, settings.showGroup());
            pstmt.setBoolean(3, settings.showPercentage());
            pstmt.setBoolean(4, settings.showMaximumHp());
            pstmt.setBoolean(5, settings.showReinforcementMaterial());
            pstmt.setBoolean(6, settings.filterByHeldTier());
            pstmt.setLong(7, settings.groupFilterId());
            pstmt.executeUpdate();
            playerSettingsCache.put(playerId, settings);
            return true;
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to save settings for player: " + playerId, e);
            return false;
        }
    }

    public void updateGroupLastActive(String groupName, long lastActive) {
        try (PreparedStatement pstmt = con.prepareStatement(
                "UPDATE groups SET LastActive = ? WHERE GroupName = ?")) {
            pstmt.setLong(1, lastActive);
            pstmt.setString(2, groupName);
            pstmt.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to update activity for group: " + groupName, e);
        }
    }

    public boolean renameGroup(String oldName, String newName) {
        boolean previousAutoCommit = true;
        try {
            previousAutoCommit = con.getAutoCommit();
            try (Statement st = con.createStatement()) {
                st.execute("PRAGMA foreign_keys = OFF;");
            }
            con.setAutoCommit(false);
            try (PreparedStatement p1 = con.prepareStatement("UPDATE groups SET GroupName = ? WHERE GroupName = ?");
                 PreparedStatement p2 = con.prepareStatement("UPDATE group_members SET GroupName = ? WHERE GroupName = ?");
                 PreparedStatement p3 = con.prepareStatement("UPDATE reinforced_blocks SET GroupName = ? WHERE GroupName = ?");
                 PreparedStatement p4 = con.prepareStatement("UPDATE group_permissions SET GroupName = ? WHERE GroupName = ?");
                 PreparedStatement p5 = con.prepareStatement("UPDATE group_admin_ids SET GroupName = ? WHERE GroupName = ?")) {
                
                p1.setString(1, newName); p1.setString(2, oldName);
                if (p1.executeUpdate() != 1) {
                    throw new SQLException("No group matched the old name.");
                }
                p2.setString(1, newName); p2.setString(2, oldName); p2.executeUpdate();
                p3.setString(1, newName); p3.setString(2, oldName); p3.executeUpdate();
                p4.setString(1, newName); p4.setString(2, oldName); p4.executeUpdate();
                p5.setString(1, newName); p5.setString(2, oldName); p5.executeUpdate();
            }
            con.commit();
            return true;
        } catch (SQLException e) {
            try {
                con.rollback();
            } catch (SQLException rollbackError) {
                e.addSuppressed(rollbackError);
            }
            plugin.getLogger().log(Level.SEVERE, "Failed to rename group in database!", e);
            return false;
        } finally {
            try {
                con.setAutoCommit(previousAutoCommit);
                try (Statement st = con.createStatement()) {
                    st.execute("PRAGMA foreign_keys = ON;");
                }
            } catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to restore SQLite state after group rename.", e);
            }
        }
    }

    public void deleteGroup(String groupName) {
        deleteGroupAndReinforcements(groupName);
    }

    public boolean deleteGroupAndReinforcements(String groupName) {
        if (groupName == null || groupName.startsWith("@")) {
            plugin.getLogger().warning("Refused to delete a personal reinforcement group.");
            return false;
        }
        boolean previousAutoCommit = true;
        try {
            previousAutoCommit = con.getAutoCommit();
            con.setAutoCommit(false);
            try (PreparedStatement blocks = con.prepareStatement(
                         "DELETE FROM reinforced_blocks WHERE lower(GroupName) = lower(?)");
                 PreparedStatement permissions = con.prepareStatement(
                         "DELETE FROM group_permissions WHERE GroupName = ?");
                 PreparedStatement members = con.prepareStatement(
                         "DELETE FROM group_members WHERE GroupName = ?");
                 PreparedStatement ids = con.prepareStatement(
                         "DELETE FROM group_admin_ids WHERE GroupName = ?");
                 PreparedStatement group = con.prepareStatement(
                         "DELETE FROM groups WHERE GroupName = ?")) {
                blocks.setString(1, groupName);
                blocks.executeUpdate();
                permissions.setString(1, groupName);
                permissions.executeUpdate();
                members.setString(1, groupName);
                members.executeUpdate();
                ids.setString(1, groupName);
                ids.executeUpdate();
                group.setString(1, groupName);
                group.executeUpdate();
            }
            con.commit();
            return true;
        } catch (SQLException e) {
            try {
                con.rollback();
            } catch (SQLException rollbackError) {
                e.addSuppressed(rollbackError);
            }
            plugin.getLogger().log(Level.SEVERE, "Failed to delete group and reinforcements: " + groupName, e);
            return false;
        } finally {
            try {
                con.setAutoCommit(previousAutoCommit);
            } catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to restore SQLite autocommit after group deletion.", e);
            }
        }
    }

    public int deleteReinforcementsForGroup(String groupName) {
        try (PreparedStatement pstmt = con.prepareStatement(
                "DELETE FROM reinforced_blocks WHERE lower(GroupName) = lower(?)")) {
            pstmt.setString(1, groupName);
            return pstmt.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to clear reinforcements for group: " + groupName, e);
            return -1;
        }
    }

    public void loadAllGroups() {
        String sql = "SELECT * FROM groups";
        int loaded = 0;
        try (Statement stmt = con.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                String name = rs.getString("GroupName");
                UUID owner = UUID.fromString(rs.getString("OwnerUUID"));
                Group group = GroupManager.createGroup(name, owner);
                
                if (group != null) {
                    group.setId(getGroupId(name));
                    group.setLastActive(rs.getLong("LastActive"));
                    group.setPublicInteract(rs.getBoolean("PublicInteract"));
                    group.setPublicContainer(rs.getBoolean("PublicContainer"));
                    group.setPublicRedstone(rs.getBoolean("PublicRedstone"));
                    try (PreparedStatement memStmt = con.prepareStatement("SELECT * FROM group_members WHERE GroupName = ?")) {
                        memStmt.setString(1, name);
                        try (ResultSet mrs = memStmt.executeQuery()) {
                            while (mrs.next()) {
                                group.getMembers().put(UUID.fromString(mrs.getString("PlayerUUID")), mrs.getString("Role"));
                            }
                        }
                    }
                    try (PreparedStatement permissionStmt =
                            con.prepareStatement("SELECT Role, Permission, Allowed FROM group_permissions WHERE GroupName = ?")) {
                        permissionStmt.setString(1, name);
                        try (ResultSet permissionRows = permissionStmt.executeQuery()) {
                            while (permissionRows.next()) {
                                try {
                                    Group.Permission permission = Group.Permission.valueOf(
                                            permissionRows.getString("Permission"));
                                    group.setRolePermission(
                                            permissionRows.getString("Role"),
                                            permission,
                                            permissionRows.getBoolean("Allowed"));
                                } catch (IllegalArgumentException e) {
                                    plugin.getLogger().warning("Ignoring invalid permission in group " + name + ".");
                                }
                            }
                        }
                    }
                    loaded++;
                }
            }
            plugin.getLogger().info("Loaded " + loaded + " reinforcement groups.");
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to load groups!", e);
        }
    }
    
    // --- BLOCK QUERIES ---

    public void saveBlock(ReinforcedBlock block) {
        String sql = "INSERT OR REPLACE INTO reinforced_blocks " +
                "(World, X, Y, Z, GroupName, MaterialType, OwnerUUID, CurrentHP, PendingHP, PendingMaterials, InvestedMaterials, MaturityTimestamp, " +
                "HasRepairPenalty, DecayLastAppliedAt, DecayGroupLastActive, IsLodestone, "
                + "ForcefieldUpkeepTimestamp, ForcefieldUpkeepRemainder) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        
        try (PreparedStatement pstmt = con.prepareStatement(sql)) {
            pstmt.setString(1, block.getLocation().getWorld().getName());
            pstmt.setInt(2, block.getLocation().getBlockX());
            pstmt.setInt(3, block.getLocation().getBlockY());
            pstmt.setInt(4, block.getLocation().getBlockZ());
            pstmt.setString(5, block.getGroupName() == null ? "" : block.getGroupName());
            pstmt.setString(6, block.getMaterialUsed().getMaterial().name());
            pstmt.setString(7, block.getOwner().toString());
            pstmt.setInt(8, block.getBreaksLeft());
            pstmt.setInt(9, block.getPendingHP());
            pstmt.setInt(10, block.getPendingMaterialCount());
            pstmt.setInt(11, block.getInvestedMaterialCount());
            pstmt.setLong(12, block.getMaturationReadyTime());
            pstmt.setBoolean(13, block.hasRepairPenalty());
            pstmt.setLong(14, block.getDecayLastAppliedAt());
            pstmt.setLong(15, block.getDecayGroupLastActive());
            pstmt.setBoolean(16, block.isLodestone());
            pstmt.setLong(17, block.getForcefieldUpkeepTimestamp());
            pstmt.setDouble(18, block.getForcefieldUpkeepRemainder());
            pstmt.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to save block at " + block.getLocation(), e);
        }
    }

    public void removeBlock(Location loc) {
        if (loc == null || loc.getWorld() == null) return;
        String sql = "DELETE FROM reinforced_blocks WHERE World = ? AND X = ? AND Y = ? AND Z = ?";
        try (PreparedStatement pstmt = con.prepareStatement(sql)) {
            pstmt.setString(1, loc.getWorld().getName());
            pstmt.setInt(2, loc.getBlockX());
            pstmt.setInt(3, loc.getBlockY());
            pstmt.setInt(4, loc.getBlockZ());
            pstmt.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to delete block at " + loc, e);
        }
    }

    public List<Location> findAirReinforcements(Location center, int radius) throws SQLException {
        List<Location> locations = new ArrayList<>();
        if (center == null || center.getWorld() == null) return locations;
        try (PreparedStatement pstmt = con.prepareStatement(
                "SELECT X, Y, Z FROM reinforced_blocks WHERE World = ?")) {
            pstmt.setString(1, center.getWorld().getName());
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    locations.add(new Location(center.getWorld(), rs.getInt("X"), rs.getInt("Y"), rs.getInt("Z")));
                }
            }
        }

        double radiusSquared = (double) radius * radius;
        locations.removeIf(location -> location.distanceSquared(center) > radiusSquared
                || !center.getWorld().isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)
                || !location.getBlock().getType().isAir());
        return locations;
    }

    public void loadAllBlocks() {
        String sql = "SELECT * FROM reinforced_blocks ORDER BY World, X, Z, Y ASC";
        int loaded = 0;
        List<ReinforcedBlock> restoredBlocks = new ArrayList<>();
        List<ReinforcedBlock> blocksNeedingUpkeepSave = new ArrayList<>();
        List<ReinforcedBlock> blocksNeedingInvestmentCountSave = new ArrayList<>();
        List<Location> legacyDoorLocationsToRemove = new ArrayList<>();
        List<ReinforcedBlock> legacyDoorBlocksToSave = new ArrayList<>();
        
        try (Statement stmt = con.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            
            while (rs.next()) {
                org.bukkit.World world = Bukkit.getWorld(rs.getString("World"));
                if (world == null) continue;

                Location loc = new Location(world, rs.getInt("X"), rs.getInt("Y"), rs.getInt("Z"));
                Location canonicalLocation = ReinforcedBlock.getCanonicalLocation(loc);
                org.bukkit.Material mat = org.bukkit.Material.valueOf(rs.getString("MaterialType"));
                ReinforceMaterial rMat = com.isilently.reinforcement.Events.canReinforceWithMaterial(mat);
                
                if (rMat == null) continue;

                if (ReinforcedBlock.getAtLocation(canonicalLocation) != null) {
                    if (!loc.equals(canonicalLocation)) {
                        legacyDoorLocationsToRemove.add(loc);
                        plugin.getLogger().warning("Removed duplicate legacy door reinforcement at " + loc
                                + "; the lower half already has a reinforcement.");
                    }
                    continue;
                }

                UUID owner = UUID.fromString(rs.getString("OwnerUUID"));
                int currentHP = rs.getInt("CurrentHP");
                
                ReinforcedBlock rb = ReinforcedBlock.create(canonicalLocation, currentHP, rMat, owner);
                if (rb != null) {
                    rb.setGroupName(rs.getString("GroupName"));
                    rb.setMaturationReadyTime(rs.getLong("MaturityTimestamp"));
                    rb.setPendingHP(rs.getInt("PendingHP"));
                    rb.setPendingMaterialCount(rs.getInt("PendingMaterials"));
                    int investedMaterials = rs.getInt("InvestedMaterials");
                    if (investedMaterials < 0) {
                        rb.setInvestedMaterialCount(-1);
                        blocksNeedingInvestmentCountSave.add(rb);
                    } else {
                        rb.setInvestedMaterialCount(investedMaterials);
                    }
                    rb.setHasRepairPenalty(rs.getBoolean("HasRepairPenalty"));
                    rb.setDecayState(
                            rs.getLong("DecayLastAppliedAt"), rs.getLong("DecayGroupLastActive"));
                    boolean isLodestone = rs.getBoolean("IsLodestone");
                    boolean legacyLodestone = !isLodestone
                            && ForcefieldConfig.matches(loc.getBlock().getType(), rMat);
                    if (legacyLodestone) {
                        isLodestone = true;
                    }
                    rb.setLodestone(isLodestone);
                    long upkeepTimestamp = rs.getLong("ForcefieldUpkeepTimestamp");
                    boolean missingUpkeepTimestamp = upkeepTimestamp <= 0;
                    if (upkeepTimestamp <= 0) {
                        upkeepTimestamp = Math.max(
                                rb.getMaturationReadyTime(), System.currentTimeMillis());
                    }
                    rb.setForcefieldUpkeepState(upkeepTimestamp, rs.getDouble("ForcefieldUpkeepRemainder"));
                    rb.formatHologramName();
                    rb.getHologram().refreshOnNextShow();
                    if (isLodestone && (legacyLodestone || missingUpkeepTimestamp)) {
                        blocksNeedingUpkeepSave.add(rb);
                    }
                    if (!loc.equals(canonicalLocation)) {
                        legacyDoorLocationsToRemove.add(loc);
                        legacyDoorBlocksToSave.add(rb);
                        plugin.getLogger().info("Moved legacy door reinforcement from " + loc
                                + " to its lower half at " + canonicalLocation + ".");
                    }
                    restoredBlocks.add(rb);
                    loaded++;
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to load blocks!", e);
        }

        for (Location location : legacyDoorLocationsToRemove) {
            removeBlock(location);
        }
        for (ReinforcedBlock block : legacyDoorBlocksToSave) {
            saveBlock(block);
        }
        for (ReinforcedBlock block : blocksNeedingUpkeepSave) {
            saveBlock(block);
        }
        for (ReinforcedBlock block : blocksNeedingInvestmentCountSave) {
            saveBlock(block);
        }
        for (ReinforcedBlock block : restoredBlocks) {
            block.processForcefieldUpkeep();
        }
        plugin.getLogger().info("Loaded " + loaded + " reinforced blocks from database.");
    }
}