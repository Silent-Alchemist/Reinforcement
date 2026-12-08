package com.isilently.reinforcement.utils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import com.isilently.reinforcement.ReinforcementPlugin;

public class ConfigurationYaml {

    public static Map<String, Object> configValues = new HashMap<>();
    static File configFile;

    public static void createFile() {
        configFile = new File(JavaPlugin.getPlugin(ReinforcementPlugin.class).getDataFolder(), "config.yml");
        if (!configFile.exists()) {
            try {
                JavaPlugin.getPlugin(ReinforcementPlugin.class).getDataFolder().mkdirs();
                configFile.createNewFile();
                InputStream inputStream = JavaPlugin.getPlugin(ReinforcementPlugin.class).getResource("config.yml");
                byte[] buffer = new byte[inputStream.available()];
                inputStream.read(buffer);
                FileOutputStream stream = new FileOutputStream(configFile);
                stream.write(buffer);
                stream.close();
            } catch (IOException e) { }
        }
    }

    public static void loadConfigurationFile() {
        if (configFile == null) {
            configFile = new File(JavaPlugin.getPlugin(ReinforcementPlugin.class).getDataFolder() + "/config.yml");
            if (!configFile.exists())
                createFile();
        }

        FileConfiguration config = JavaPlugin.getPlugin(ReinforcementPlugin.class).getConfig();
        boolean saveDefaults = false;
        if (!config.contains("reinforcement_forcefield_upkeep_interval_hours", true)) {
            config.set("reinforcement_forcefield_upkeep_interval_hours", 6);
            saveDefaults = true;
        }
        if (!config.contains("reinforcement_forcefield_upkeep_days_to_zero", true)) {
            config.set("reinforcement_forcefield_upkeep_days_to_zero", 14);
            saveDefaults = true;
        }
        if (!config.contains(ForcefieldConfig.BLOCK_KEY, true)) {
            config.set(ForcefieldConfig.BLOCK_KEY, "LODESTONE");
            saveDefaults = true;
        }
        if (!config.contains(ForcefieldConfig.MATERIAL_KEY, true)) {
            config.set(ForcefieldConfig.MATERIAL_KEY, "NETHERITE_INGOT");
            saveDefaults = true;
        }
        if (!config.contains(ForcefieldConfig.RADIUS_KEY, true)) {
            config.set(ForcefieldConfig.RADIUS_KEY, ForcefieldConfig.DEFAULT_RADIUS);
            saveDefaults = true;
        }
        if (!config.contains(ForcefieldConfig.MINIMUM_SPACING_KEY, true)) {
            config.set(ForcefieldConfig.MINIMUM_SPACING_KEY, ForcefieldConfig.DEFAULT_MINIMUM_SPACING);
            saveDefaults = true;
        }
        if (!config.contains("reinforcement_decay_grace_days", true)) {
            config.set("reinforcement_decay_grace_days", 30);
            saveDefaults = true;
        }
        if (!config.contains("reinforcement_decay_percent_per_day", true)) {
            config.set("reinforcement_decay_percent_per_day", 10);
            saveDefaults = true;
        }
        if (!config.contains("reinforcement_matured_refund_percent", true)) {
            config.set("reinforcement_matured_refund_percent", 90);
            saveDefaults = true;
        }
        if (saveDefaults) {
            JavaPlugin.getPlugin(ReinforcementPlugin.class).saveConfig();
        }
        for(String item : config.getKeys(false)) {
            if(config.getString(item) != null)
                configValues.put(item, config.get(item));
        }
    }

    public static String getString(String key) {
        return (String)configValues.get(key);
    }

    public static int getInt(String key) {
        return (int)configValues.get(key);
    }

    public static int getInt(String key, int defaultValue) {
        Object value = configValues.get(key);
        return value instanceof Number number ? number.intValue() : defaultValue;
    }

    public static boolean getBoolean(String key) {
        return (boolean)configValues.get(key);
    }

    public static boolean getBoolean(String key, boolean defaultValue) {
        Object value = configValues.get(key);
        return value instanceof Boolean booleanValue ? booleanValue : defaultValue;
    }

    public static ArrayList<?> getList(String key) {
        return (ArrayList<?>)configValues.get(key);
    }
}