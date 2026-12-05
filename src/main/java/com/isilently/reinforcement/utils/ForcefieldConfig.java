package com.isilently.reinforcement.utils;

import java.util.Locale;

import org.bukkit.Material;
import org.bukkit.plugin.java.JavaPlugin;

import com.isilently.reinforcement.ReinforceMaterial;

public final class ForcefieldConfig {
    public static final String BLOCK_KEY = "reinforcement_forcefield_block";
    public static final String MATERIAL_KEY = "reinforcement_forcefield_material";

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

    public static void logConfiguration(JavaPlugin plugin) {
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

    private static Material parseMaterial(String name) {
        if (name == null || name.isBlank()) return null;
        return Material.getMaterial(name.trim().toUpperCase(Locale.ROOT));
    }
}
