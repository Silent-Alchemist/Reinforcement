package com.isilently.reinforcement.utils;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.plugin.java.JavaPlugin;

import com.isilently.reinforcement.ReinforceMaterial;
import com.isilently.reinforcement.entity.ReinforcedBlock;

public class SQLBridge {
    private Connection con;
    private final JavaPlugin plugin;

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
            plugin.getLogger().info("Successfully connected to Reinforcement SQLite database.");
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to connect to SQLite database!", e);
        }
    }

    private void setupTables() {
        try (Statement stm = con.createStatement()) {
            stm.execute("CREATE TABLE IF NOT EXISTS groups (" +
                    "GroupID INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "Name TEXT UNIQUE NOT NULL, " +
                    "OwnerUUID TEXT NOT NULL, " +
                    "LastActive INTEGER NOT NULL, " +
                    "PublicInteract BOOLEAN NOT NULL DEFAULT 0, " +
                    "PublicContainer BOOLEAN NOT NULL DEFAULT 0, " +
                    "PublicRedstone BOOLEAN NOT NULL DEFAULT 0" +
                    ");");

            stm.execute("CREATE TABLE IF NOT EXISTS group_members (" +
                    "GroupID INTEGER NOT NULL, " +
                    "PlayerUUID TEXT NOT NULL, " +
                    "Role TEXT NOT NULL, " +
                    "PRIMARY KEY (GroupID, PlayerUUID), " +
                    "FOREIGN KEY (GroupID) REFERENCES groups(GroupID) ON DELETE CASCADE" +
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
                    "MaturityTimestamp INTEGER NOT NULL DEFAULT 0, " +
                    "HasRepairPenalty BOOLEAN NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY (World, X, Y, Z)" +
                    ");");

        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Could not create Reinforcement tables!", e);
        }
    }

    public Connection getConnection() {
        return con;
    }

    // --- REINFORCED BLOCKS QUERIES ---

    public void saveBlock(ReinforcedBlock block) {
        String sql = "INSERT OR REPLACE INTO reinforced_blocks " +
                "(World, X, Y, Z, GroupName, MaterialType, OwnerUUID, CurrentHP, PendingHP, MaturityTimestamp, HasRepairPenalty) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        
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
            pstmt.setLong(10, block.getMaturationReadyTime());
            pstmt.setBoolean(11, block.hasRepairPenalty());
            pstmt.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to save block at " + block.getLocation(), e);
        }
    }

    public void removeBlock(Location loc) {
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

    public void loadAllBlocks() {
        String sql = "SELECT * FROM reinforced_blocks";
        int loaded = 0;
        
        try (Statement stmt = con.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            
            while (rs.next()) {
                org.bukkit.World world = Bukkit.getWorld(rs.getString("World"));
                if (world == null) continue;

                Location loc = new Location(world, rs.getInt("X"), rs.getInt("Y"), rs.getInt("Z"));
                org.bukkit.Material mat = org.bukkit.Material.valueOf(rs.getString("MaterialType"));
                ReinforceMaterial rMat = com.isilently.reinforcement.Events.canReinforceWithMaterial(mat);
                
                if (rMat == null) continue;

                UUID owner = UUID.fromString(rs.getString("OwnerUUID"));
                int currentHP = rs.getInt("CurrentHP");
                
                ReinforcedBlock rb = ReinforcedBlock.create(loc, currentHP, rMat, owner);
                if (rb != null) {
                    rb.setGroupName(rs.getString("GroupName"));
                    rb.setMaturationReadyTime(rs.getLong("MaturityTimestamp"));
                    rb.setPendingHP(rs.getInt("PendingHP"));
                    rb.setHasRepairPenalty(rs.getBoolean("HasRepairPenalty"));
                    loaded++;
                }
            }
            plugin.getLogger().info("Loaded " + loaded + " reinforced blocks from database.");
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to load blocks!", e);
        }
    }
}