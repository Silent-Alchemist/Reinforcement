package com.isilently.reinforcement.utils;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import com.isilently.reinforcement.ReinforcementPlugin;
import com.isilently.reinforcement.entity.Group;

public class GroupYaml {

    static File file;
    static YamlConfiguration config;

    public static void loadGroups() {
        file = new File(JavaPlugin.getPlugin(ReinforcementPlugin.class).getDataFolder(), "groups.yml");
        if (!file.exists()) {
            try { file.createNewFile(); } catch (IOException e) { LOG.severe("Failed to create groups.yml"); }
        }

        config = YamlConfiguration.loadConfiguration(file);
        
        for (String groupName : config.getKeys(false)) {
            UUID owner = UUID.fromString(config.getString(groupName + ".owner"));
            Group group = GroupManager.createGroup(groupName, owner);
            
            if (group != null) {
                List<String> memberStrings = config.getStringList(groupName + ".members");
                for (String uuidStr : memberStrings) {
                    group.addMember(UUID.fromString(uuidStr));
                }
            }
        }
    }

    public static void saveGroups() {
        for (String key : config.getKeys(false)) {
            config.set(key, null);
        }

        for (Group group : GroupManager.groups.values()) {
            String path = group.getName();
            config.set(path + ".owner", group.getOwner().toString());
            
            List<String> members = new ArrayList<>();
            for (UUID member : group.getMembers().keySet()) {
                members.add(member.toString());
            }
            config.set(path + ".members", members);
        }

        try { config.save(file); } catch (IOException e) { LOG.severe("Failed to save groups.yml"); }
    }
}