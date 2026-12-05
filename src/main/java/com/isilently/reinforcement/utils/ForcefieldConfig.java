package com.isilently.reinforcement.utils;

import java.util.Locale;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.plugin.java.JavaPlugin;

import com.isilently.reinforcement.ReinforceMaterial;

public final class ForcefieldConfig {
    public static final String BLOCK_KEY = "reinforcement_forcefield_block";
    public static final String MATERIAL_KEY = "reinforcement_forcefield_material";
    public static final String RADIUS_KEY = "reinforcement_forcefield_radius";
    public static final String MINIMUM_SPACING_KEY = "reinforcement_forcefield_minimum_spacing";
    public static final int DEFAULT_RADIUS = 50;
    public static final int MIN_RADIUS = 1;
    public static final int MAX_RADIUS = 256;
    public static final int DEFAULT_MINIMUM_SPACING = 0;
    public static final int MAX_MINIMUM_SPACING = 512;

    private ForcefieldConfig() {}

    public static Material getBlockMaterial() {
        return parseMaterial(ConfigurationYaml.getString(BLOCK_KEY));
    }

    public static Material getReinforcementMaterial() {
        return parseMaterial(ConfigurationYaml.getString(MATERIAL_KEY));
    }

    public static boolean isEnabled() {
        Material block = getBlockMaterial();
        Material reinforcement = getReinforcementMaterial();
        return block != null && reinforcement != null
                && ReinforceMaterial.getFromMaterial(reinforcement) != null;
    }

    public static boolean matches(Material block, ReinforceMaterial reinforcement) {
        return isEnabled() && block == getBlockMaterial()
                && reinforcement != null
                && reinforcement.getMaterial() == getReinforcementMaterial();
    }

    public static int getRadius() {
        return clamp(ConfigurationYaml.getInt(RADIUS_KEY, DEFAULT_RADIUS), MIN_RADIUS, MAX_RADIUS);
    }

    public static int getMinimumSpacing() {
        return clamp(ConfigurationYaml.getInt(
                MINIMUM_SPACING_KEY, DEFAULT_MINIMUM_SPACING), 0, MAX_MINIMUM_SPACING);
    }

    public static boolean contains(Location field, Location target) {
        if (field == null || target == null || field.getWorld() == null
                || !field.getWorld().equals(target.getWorld())) {
            return false;
        }
        int radius = getRadius();
        return Math.abs(field.getBlockX() - target.getBlockX()) <= radius
                && Math.abs(field.getBlockZ() - target.getBlockZ()) <= radius;
    }

    public static boolean overlaps(Location first, Location second) {
        if (first == null || second == null || first.getWorld() == null
                || !first.getWorld().equals(second.getWorld())) {
            return false;
        }
        int clearance = getRadius() * 2 + getMinimumSpacing();
        return Math.abs(first.getBlockX() - second.getBlockX()) <= clearance
                && Math.abs(first.getBlockZ() - second.getBlockZ()) <= clearance;
    }

    public static void logConfiguration(JavaPlugin plugin) {
        logBoundedSetting(plugin, RADIUS_KEY, DEFAULT_RADIUS, MIN_RADIUS, MAX_RADIUS);
        logBoundedSetting(plugin, MINIMUM_SPACING_KEY,
                DEFAULT_MINIMUM_SPACING, 0, MAX_MINIMUM_SPACING);

        String blockName = ConfigurationYaml.getString(BLOCK_KEY);
        String reinforcementName = ConfigurationYaml.getString(MATERIAL_KEY);
        if (blockName == null || blockName.isBlank()
                || reinforcementName == null || reinforcementName.isBlank()) {
            plugin.getLogger().info("Lodestone forcefields are disabled by configuration.");
            return;
        }

        Material block = parseMaterial(blockName);
        Material reinforcement = parseMaterial(reinforcementName);
        if (block == null || reinforcement == null) {
            plugin.getLogger().warning("Forcefields are disabled: configure valid Bukkit materials for "
                    + BLOCK_KEY + " and " + MATERIAL_KEY + ".");
            return;
        }
        if (ReinforceMaterial.getFromMaterial(reinforcement) == null) {
            plugin.getLogger().warning("Forcefields are disabled: " + reinforcement
                    + " must also be listed in reinforcement_blocks.");
            return;
        }
        plugin.getLogger().info("Forcefields use " + block + " reinforced with " + reinforcement + ".");
    }

    private static void logBoundedSetting(
            JavaPlugin plugin, String key, int defaultValue, int minimum, int maximum) {
        int configuredValue = ConfigurationYaml.getInt(key, defaultValue);
        int boundedValue = clamp(configuredValue, minimum, maximum);
        if (configuredValue != boundedValue) {
            plugin.getLogger().warning(key + " value " + configuredValue + " is outside the allowed range "
                    + minimum + "-" + maximum + "; using " + boundedValue + ".");
        }
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(value, maximum));
    }

    private static Material parseMaterial(String name) {
        if (name == null || name.isBlank()) return null;
        return Material.getMaterial(name.trim().toUpperCase(Locale.ROOT));
    }
}
