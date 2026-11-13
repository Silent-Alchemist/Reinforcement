package com.isilently.reinforcement.entity;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class Group {
    private String name;
    private UUID owner;
    
    // Roles : "BYPASS", "CONTAINER", "INTERACT", or "REDSTONE"
    private Map<UUID, String> members;
    private long lastActive;
    private boolean publicInteract;
    private boolean publicContainer;
    private boolean publicRedstone;

    public Group(String name, UUID owner) {
        this.name = name;
        this.owner = owner;
        this.members = new HashMap<>();
        this.members.put(owner, "BYPASS"); // Owner is always bypass
        this.lastActive = System.currentTimeMillis();
    }

    public String getName() { return name; }
    public UUID getOwner() { return owner; }
    public Map<UUID, String> getMembers() { return members; }

    public void addMember(UUID uuid, String role) { members.put(uuid, role.toUpperCase()); }
    public void addMember(UUID uuid) { members.put(uuid, "CONTAINER"); }
    public void removeMember(UUID uuid) { members.remove(uuid); }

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

    // Permission Checks
    public boolean hasRole(UUID uuid, String requiredRole) {
        if (owner.equals(uuid)) return true;
        String role = members.get(uuid);
        if (role == null) return false;
        
        // Bypass inherently has access to everything
        if (role.equals("BYPASS")) return true;
        return role.equals(requiredRole.toUpperCase());
    }
}