package com.isilently.reinforcement.utils;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Locale;

import com.isilently.reinforcement.entity.Group;

public class GroupManager {
    private static final Set<String> RESERVED_GROUP_NAMES = Set.of(
            "accept", "add", "cancel", "create", "deny", "delete", "gui",
            "help", "invite", "join", "leave", "link", "list", "members",
            "off", "permissions", "remove", "rename", "settings", "invites");

    public static Map<String, Group> groups = new HashMap<>();

    public static boolean isValidGroupName(String name) {
        if (name == null || name.isBlank() || name.startsWith("@")) return false;
        if (name.chars().anyMatch(Character::isWhitespace)) return false;
        return !RESERVED_GROUP_NAMES.contains(name.toLowerCase(Locale.ROOT));
    }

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
