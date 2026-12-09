package com.isilently.reinforcement.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.util.Vector;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

public class Utils {

    static final Vector[] neighborOffsets = new Vector[] {
        new Vector(1, 0, 0),
        new Vector(-1, 0, 0),
        new Vector(0, 1, 0),
        new Vector(0, -1, 0),
        new Vector(0, 0, 1),
        new Vector(0, 0, -1),
    };

    static final Vector[] faceOffsets = new Vector[] {
        new Vector(0.3f, 0, 0),
        new Vector(-0.3f, 0, 0),
        new Vector(0, 0.3f, 0),
        new Vector(0, -0.3f, 0),
        new Vector(0, 0, 0.3f),
        new Vector(0, 0, -0.3f),
    };

    public static Random random = new Random();

    public static List<Block> getNearbyBlocks(Location location, int radius) {
        List<Block> blocks = new ArrayList<>();
        for(int x = location.getBlockX() - radius; x <= location.getBlockX() + radius; x++) {
            for(int y = location.getBlockY() - radius; y <= location.getBlockY() + radius; y++) {
                for(int z = location.getBlockZ() - radius; z <= location.getBlockZ() + radius; z++) {
                   blocks.add(location.getWorld().getBlockAt(x, y, z));
                }
            }
        }
        return blocks;
    }

    public static List<Player> getPlayersNear(Location location, int radius) {
        List<Player> playerList = new ArrayList<>();
        Bukkit.getServer().getOnlinePlayers().forEach(p -> {
            double distance = location.distance(p.getLocation());
            if (distance <= radius) {
                playerList.add(p);
            }
        });
        return playerList;
    }

    public static void removeFromHand(PlayerInventory inventory, Material item, int quantity) {
        if (quantity <= 0) {
            return;
        }

        ItemStack itemInHand = inventory.getItemInMainHand();
        if (itemInHand.getType() == item) {
            int newAmount = itemInHand.getAmount() - quantity;
            if (newAmount <= 0) {
                inventory.setItemInMainHand(null);
            } else {
                itemInHand.setAmount(newAmount);
            }
            return;
        }

        ItemStack[] contents = inventory.getContents();
        if (contents == null) {
            return;
        }

        for (ItemStack stack : contents) {
            if (stack != null && stack.getType() == item) {
                int newAmount = stack.getAmount() - quantity;
                if (newAmount <= 0) {
                    inventory.removeItem(stack);
                } else {
                    stack.setAmount(newAmount);
                }
                break;
            }
        }
    }

    private static boolean isFaceOpen(Block block, Vector offset) {
        Location location = block.getLocation().clone();
        location.add(offset);
        Block neighbor = location.getBlock();
        return neighbor.isPassable() || !neighbor.getType().isSolid();
    }

    public static float clamp(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }

    public static Vector getClosestBlockFaceToLocationVisible(Location loc, Location src) {
        return getClosestBlockFaceToLocationVisible(loc, src, null);
    }

    public static Vector getClosestBlockFaceToLocationVisible(Location loc, Location src, Vector preferredFace) {
        Location blockCenter = src.clone().add(0.5, 0.5, 0.5);
        Vector directionToViewer = loc.toVector().subtract(blockCenter.toVector());
        Block block = src.getBlock();
        if (preferredFace != null) {
            double preferredScore = 0.999;
            int preferredIndex = -1;
            for (int i = 0; i < 6; i++) {
                double facingScore = preferredFace.dot(neighborOffsets[i]);
                if (facingScore > preferredScore) {
                    preferredScore = facingScore;
                    preferredIndex = i;
                }
            }
            if (preferredIndex >= 0 && isFaceOpen(block, neighborOffsets[preferredIndex])) {
                return faceOffsets[preferredIndex].clone();
            }
        }

        int closestVisibleFace = -1;
        int closestFace = 0;
        double closestVisibleScore = Double.NEGATIVE_INFINITY;
        double closestScore = Double.NEGATIVE_INFINITY;
        for(int i = 0; i < 6; i++) {
            double facingScore = directionToViewer.dot(neighborOffsets[i]);
            if (facingScore > closestScore) {
                closestScore = facingScore;
                closestFace = i;
            }

            if (isFaceOpen(block, neighborOffsets[i]) && facingScore > closestVisibleScore) {
                closestVisibleScore = facingScore;
                closestVisibleFace = i;
            }
        }
        return faceOffsets[closestVisibleFace >= 0 ? closestVisibleFace : closestFace].clone();
    }

    public static void sendMessage(Player p, String message) {
        String prefixStr = LangYaml.getString("reinforcement_message_prefix");
        if (prefixStr == null) prefixStr = "[Reinforcement]";
        String combinedMessage = "&a" + prefixStr + " &f" + message;
        Component finalComponent = LegacyComponentSerializer.legacyAmpersand().deserialize(combinedMessage);
        
        p.sendMessage(finalComponent);
    }

    public static String greenToRed(String content, int value, int max) {
        String colorCode = "§c"; // Default to Red
        
        if (value > max * 0.75f) {
            colorCode = "§a"; // Green
        } else if (value > max * 0.4f) {
            colorCode = "§e"; // Yellow
        }
        
        return colorCode + content;
    }
}