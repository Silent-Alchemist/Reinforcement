package com.isilently.reinforcement.entity;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class Group {
    public enum Permission {
        BREAK_BYPASS("Break / bypass reinforcement"),
        REPAIR("Repair / add reinforcement"),
        DOORS_INTERACT("Open doors, gates & switches"),
        CONTAINERS("Access containers"),
        REDSTONE("Use redstone controls");

        private final String displayName;

        Permission(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }
    }

    private String name;
    private UUID owner;
    private long id;
    
    // Roles : "OWNER", "ADMIN", "MOD", or "MEMBER"
    private Map<UUID, String> members;
    private final Map<String, Map<Permission, Boolean>> permissionOverrides = new HashMap<>();
    private long lastActive;
    private boolean publicInteract;
    private boolean publicContainer;
    private boolean publicRedstone;

    public Group(String name, UUID owner) {
        this.name = name;
        this.owner = owner;
        this.members = new HashMap<>();
        this.members.put(owner, "OWNER"); // FIX: Changed from BYPASS to OWNER
        this.lastActive = System.currentTimeMillis();
    }

    public String getName() { return name; }
    public UUID getOwner() { return owner; }
    public long getId() { return id; }
    public Map<UUID, String> getMembers() { return members; }

    public void addMember(UUID uuid, String role) { members.put(uuid, role.toUpperCase()); }
    public void addMember(UUID uuid) { members.put(uuid, "MEMBER"); }
    public void removeMember(UUID uuid) { members.remove(uuid); }

    public void setName(String name) { this.name = name; }
    public void setOwner(UUID owner) { this.owner = owner; }
    public void setId(long id) { this.id = id; }

    public void updateLastActive() {
        this.lastActive = System.currentTimeMillis();
    }
    
    public long getLastActive() { return lastActive; }
    public void setLastActive(long lastActive) { this.lastActive = lastActive; }

    // Public Toggles
    public boolean isPublicInteract() { return publicInteract; }
    public void setPublicInteract(boolean b) { this.publicInteract = b; }
    
    public boolean isPublicContainer() { return publicContainer; }
    public void setPublicContainer(boolean b) { this.publicContainer = b; }
    
    public boolean isPublicRedstone() { return publicRedstone; }
    public void setPublicRedstone(boolean b) { this.publicRedstone = b; }

    public boolean hasPermission(UUID uuid, Permission permission) {
        if (owner.equals(uuid)) return true;
        String role = members.get(uuid);
        return hasRolePermission(role == null ? "EVERYONE" : role, permission);
    }

    public boolean hasRolePermission(String role, Permission permission) {
        String normalizedRole = role.toUpperCase();
        Map<Permission, Boolean> roleOverrides = permissionOverrides.get(normalizedRole);
        if (roleOverrides != null && roleOverrides.containsKey(permission)) {
            return roleOverrides.get(permission);
        }

        if (normalizedRole.equals("PRIMARY_OWNER")) return true;
        if (normalizedRole.equals("EVERYONE")) {
            return switch (permission) {
                case DOORS_INTERACT -> publicInteract;
                case CONTAINERS -> publicContainer;
                case REDSTONE -> publicRedstone;
                default -> false;
            };
        }

        int weight = getRoleWeight(normalizedRole);
        return switch (permission) {
            case BREAK_BYPASS, REDSTONE -> weight >= 2;
            case REPAIR, DOORS_INTERACT, CONTAINERS -> weight >= 1;
        };
    }

    public void setRolePermission(String role, Permission permission, boolean allowed) {
        String normalizedRole = role.toUpperCase();
        if (!normalizedRole.equals("EVERYONE")
                && !normalizedRole.equals("MEMBER")
                && !normalizedRole.equals("MOD")
                && !normalizedRole.equals("ADMIN")
                && !normalizedRole.equals("OWNER")) {
            throw new IllegalArgumentException("Role permissions cannot be set for " + role);
        }
        permissionOverrides.computeIfAbsent(normalizedRole, ignored -> new HashMap<>())
                .put(permission, allowed);
    }

    public Map<String, Map<Permission, Boolean>> getPermissionOverrides() {
        return permissionOverrides;
    }

    // Permission Checks
    public boolean hasRole(UUID uuid, String requiredRole) {
        if (owner.equals(uuid)) return true;
        String role = members.get(uuid);
        if (role == null) return false;
        
        // Bypass inherently has access to everything
        if (role.equals("BYPASS")) return true;
        return role.equals(requiredRole.toUpperCase());
    }

    public int getRoleWeight(java.util.UUID uuid) {
        if (owner.equals(uuid)) return 5; // Primary Owner
        String role = members.get(uuid);
        return getRoleWeight(role);
    }

    public static int getRoleWeight(String role) {
        if (role == null) return 0;
        return switch (role.toUpperCase()) {
            case "OWNER" -> 4;
            case "ADMIN" -> 3;
            case "MOD", "BYPASS" -> 2;
            case "MEMBER" -> 1;
            default -> 0;
        };
    }
}