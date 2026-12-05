package com.isilently.reinforcement;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

import com.isilently.reinforcement.commands.CommandInfo;
import com.isilently.reinforcement.commands.PluginCommand;
import com.isilently.reinforcement.utils.ConfigurationYaml;
import com.isilently.reinforcement.utils.DataYaml;
import com.isilently.reinforcement.utils.LangYaml;
import com.isilently.reinforcement.utils.SQLBridge;

public class ReinforcementPlugin extends JavaPlugin {

    private final Map<String, PluginCommand> commandHandlers = new HashMap<>();
    
    // FIX: Declare the bridge so it's accessible across the whole plugin
    private SQLBridge sqlBridge;

    @Override
    public void onEnable() {
        sqlBridge = new SQLBridge(this);

        ConfigurationYaml.loadConfigurationFile();
        int decayGraceDays = ConfigurationYaml.getInt("reinforcement_decay_grace_days", 30);
        int decayPercent = ConfigurationYaml.getInt("reinforcement_decay_percent_per_day", 10);
        if (decayGraceDays < 0) {
            getLogger().warning("reinforcement_decay_grace_days cannot be negative; using 0.");
        }
        if (decayPercent < 0 || decayPercent > 100) {
            getLogger().warning("reinforcement_decay_percent_per_day must be between 0 and 100; it will be clamped.");
        }
        LangYaml.loadLang();
        DataYaml.loadDataFile();

        ConfigurationYaml.getList("reinforcement_blocks").forEach(i -> {
            List<?> entry = ((ArrayList<?>) i);
            Material material = Material.getMaterial((String) entry.get(0));
            int breaks = (int) entry.get(1);
            int max = (int) entry.get(2);
            int maturationMinutes = entry.size() > 3 ? (int) entry.get(3) : 15;

            ReinforceMaterial reinforceMaterial = new ReinforceMaterial(material, breaks, max, maturationMinutes);
            ReinforceMaterial.entries.add(reinforceMaterial);
        });

        com.isilently.reinforcement.utils.ForcefieldConfig.logConfiguration(this);
        sqlBridge.loadAllGroups();
        sqlBridge.loadAllBlocks();

        getServer().getPluginManager().registerEvents(new Events(), this);
        int upkeepIntervalHours = ConfigurationYaml.getInt("reinforcement_forcefield_upkeep_interval_hours", 6);
        long upkeepPeriodTicks = Math.max(1, upkeepIntervalHours) * 60L * 60L * 20L;
        getServer().getScheduler().runTaskTimer(this, () -> {
            for (com.isilently.reinforcement.entity.ReinforcedBlock block
                    : new ArrayList<>(com.isilently.reinforcement.entity.ReinforcedBlock.BlockList.values())) {
                block.processForcefieldUpkeep();
            }
        }, upkeepPeriodTicks, upkeepPeriodTicks);

        // Run the auto-loader for the other commands
        autoRegisterCommands();
        
        // NEW: Manually force /rgroup to register and log exactly what happens
        try {
            com.isilently.reinforcement.commands.RgroupCommand rgroupCmd = new com.isilently.reinforcement.commands.RgroupCommand();
            
            // 1. Add it to our custom handler map so onCommand() knows how to route it
            commandHandlers.put("rgroup", rgroupCmd); 
            
            org.bukkit.command.PluginCommand bukkitCmd = getCommand("rgroup");
            if (bukkitCmd != null) {
                // 2. The main plugin class handles the execution routing
                bukkitCmd.setExecutor(this); 
                
                // 3. The specific command class handles tab completion
                bukkitCmd.setTabCompleter(rgroupCmd);
                
                getLogger().info("Successfully manual-registered /rgroup!");
            } else {
                getLogger().severe("CRITICAL ERROR: getCommand(\"rgroup\") returned null! Check plugin.yml syntax again.");
            }
        } catch (Exception e) {
            getLogger().severe("CRITICAL ERROR: RgroupCommand.java failed to instantiate!");
            e.printStackTrace();
        }
    }

    @Override
    public void onDisable() {
        if (sqlBridge != null) {
            getLogger().info("Saving all reinforcements to SQLite before shutdown...");
            
            // 1. Force save all blocks in memory
            for (com.isilently.reinforcement.entity.ReinforcedBlock rb : com.isilently.reinforcement.entity.ReinforcedBlock.BlockList.values()) {
                sqlBridge.saveBlock(rb);
            }
            
            // 2. Force save all groups in memory
            for (com.isilently.reinforcement.entity.Group group : com.isilently.reinforcement.utils.GroupManager.getAllGroups()) {
                sqlBridge.saveGroup(group);
            }
            
            com.isilently.reinforcement.entity.Hologram.destroyAll();

            // 3. Cleanly close the database connection
            try {
                if (sqlBridge.getConnection() != null && !sqlBridge.getConnection().isClosed()) {
                    sqlBridge.getConnection().close();
                }
            } catch (java.sql.SQLException e) {
                getLogger().severe("Failed to close SQLite connection on shutdown!");
            }
        }
        getLogger().info("Reinforcement plugin successfully disabled.");
    }

    public SQLBridge getSqlBridge() {
        return sqlBridge;
    }

    private void autoRegisterCommands() {
        String basePackage = "com.isilently.reinforcement.commands";
        String basePath = basePackage.replace('.', '/') + "/";
        int registered = 0;

        CodeSource codeSource = getClass().getProtectionDomain().getCodeSource();
        if (codeSource == null) return;

        File jarFile;
        try {
            jarFile = new File(codeSource.getLocation().toURI());
        } catch (Exception e) { return; }

        try (JarFile jar = new JarFile(jarFile)) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!name.startsWith(basePath) || !name.endsWith(".class")) continue;
                if (name.contains("$")) continue;
                String className = name.substring(0, name.length() - 6).replace('/', '.');

                Class<?> clazz;
                try {
                    clazz = Class.forName(className, false, getClass().getClassLoader());
                } catch (ClassNotFoundException e) { continue; }

                if (!PluginCommand.class.isAssignableFrom(clazz)) continue;
                if (clazz.isInterface() || Modifier.isAbstract(clazz.getModifiers())) continue;

                @SuppressWarnings("unchecked")
                Class<? extends PluginCommand> type = (Class<? extends PluginCommand>) clazz;
                CommandInfo info = type.getAnnotation(CommandInfo.class);
                if (info == null) continue;

                String cmdName = info.command().trim().toLowerCase();
                if (cmdName.isEmpty()) continue;

                try {
                    Constructor<? extends PluginCommand> ctor = type.getDeclaredConstructor();
                    ctor.setAccessible(true);
                    PluginCommand instance = ctor.newInstance();
                    commandHandlers.put(cmdName, instance);
                    
                    // NEW: Explicitly register the Executor and TabCompleter
                    org.bukkit.command.PluginCommand bukkitCommand = getCommand(cmdName);
                    if (bukkitCommand != null) {
                        bukkitCommand.setExecutor(this); // The main class routes the execution
                        if (instance instanceof org.bukkit.command.TabCompleter) {
                            bukkitCommand.setTabCompleter((org.bukkit.command.TabCompleter) instance); // The command class handles the auto-fill
                        }
                    }
                    
                    registered++;
                } catch (Exception e) { 
                    getLogger().warning("Failed to register command: " + cmdName);
                    e.printStackTrace();
                }
            }
        } catch (Exception ignored) {}
        getLogger().info("Loaded " + registered + " command(s).");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String name = cmd.getName().toLowerCase();
        PluginCommand handler = commandHandlers.get(name);
        if (handler == null) {
            sender.sendMessage("Unknown command.");
            return true;
        }
        CommandInfo info = handler.getClass().getAnnotation(CommandInfo.class);
        if (info != null && !info.permission().isEmpty()) {
            if (!sender.hasPermission(info.permission())) {
                sender.sendMessage("You don't have permission for that.");
                return true;
            }
        }
        return handler.execute(sender, cmd, label, args);
    }
}