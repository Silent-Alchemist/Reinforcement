package com.isilently.reinforcement.utils;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.isilently.reinforcement.entity.Group;

public class GroupManager {
    public static Map<String, Group> groups = new HashMap<>();

    public static Group createGroup(String name, UUID owner) {
        String key = name.toLowerCase();
        if (groups.containsKey(key)) return null;
        
        Group group = new Group(name, owner);
        groups.put(key, group);
        return group;
    }

    public static Group getGroup(String name) {
        if (name == null || name.isEmpty() || name.equals("none")) return null;
        return groups.get(name.toLowerCase());
    }

    public static Group getGroupById(long id) {
        if (id <= 0) return null;
        for (Group group : groups.values()) {
            if (group.getId() == id) return group;
        }
        return null;
    }

    public static java.util.Collection<Group> getAllGroups() {
        return groups.values();
    }

    public static void deleteGroup(String name) {
        if (name == null || name.startsWith("@")) return;
        groups.remove(name.toLowerCase());
    }

    public static void renameGroupInMemory(String oldName, String newName) {
        Group group = getGroup(oldName);
        if (group != null) {
            // Remove the old key, update the object, insert the new key
            groups.remove(oldName.toLowerCase());
            group.setName(newName);
            groups.put(newName.toLowerCase(), group);
        }
    }
}
