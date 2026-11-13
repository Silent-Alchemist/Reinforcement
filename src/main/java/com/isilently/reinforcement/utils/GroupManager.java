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

    public static void deleteGroup(String name) {
        groups.remove(name.toLowerCase());
    }
}
