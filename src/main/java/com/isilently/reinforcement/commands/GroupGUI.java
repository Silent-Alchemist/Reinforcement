package com.isilently.reinforcement.commands;

import java.util.List;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import com.isilently.reinforcement.entity.Group;

public class GroupGUI {
    private static final List<String> EDITABLE_PERMISSION_ROLES =
            List.of("EVERYONE", "MEMBER", "MOD", "ADMIN", "OWNER");

    public static ItemStack createItem(Material mat, String name, String... loreLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        if (loreLines.length > 0) meta.setLore(List.of(loreLines));
        item.setItemMeta(meta);
        return item;
    }

    public static void openMasterList(Player player) {
        Inventory inv = Bukkit.createInventory(null, 54, "My Reinforcement Groups");
        
        List<Group> myGroups = new java.util.ArrayList<>();
        for (Group g : com.isilently.reinforcement.utils.GroupManager.getAllGroups()) {
            if (g.getOwner().equals(player.getUniqueId()) || g.getMembers().containsKey(player.getUniqueId())) {
                myGroups.add(g);
            }
        }
        
        String personalName = "@" + player.getName();
        boolean hasPersonal = myGroups.stream().anyMatch(g -> g.getName().equalsIgnoreCase(personalName));
        if (!hasPersonal) {
            Group pGroup = com.isilently.reinforcement.utils.GroupManager.createGroup(personalName, player.getUniqueId());
            if (pGroup != null) {
                myGroups.add(pGroup);
                org.bukkit.plugin.java.JavaPlugin.getPlugin(com.isilently.reinforcement.ReinforcementPlugin.class).getSqlBridge().saveGroup(pGroup);
            }
        }

        myGroups.sort((a, b) -> {
            if (a.getName().equalsIgnoreCase(personalName)) return -1;
            if (b.getName().equalsIgnoreCase(personalName)) return 1;
            int roleA = a.getRoleWeight(player.getUniqueId());
            int roleB = b.getRoleWeight(player.getUniqueId());
            if (roleA != roleB) return Integer.compare(roleB, roleA); 
            return a.getName().compareToIgnoreCase(b.getName());
        });

        int slot = 0;
        for (Group g : myGroups) {
            if (slot >= 54) break; 
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            
            UUID targetUUID = g.getOwner();
            Player onlinePlayer = Bukkit.getPlayer(targetUUID); 
            if (onlinePlayer != null) {
                meta.setOwningPlayer(onlinePlayer);
            } else if (com.isilently.reinforcement.Events.headTextureCache.containsKey(targetUUID)) {
                try {
                    // Use createPlayerProfile instead of createProfile
                    org.bukkit.profile.PlayerProfile profile = Bukkit.createPlayerProfile(targetUUID);
                    org.bukkit.profile.PlayerTextures textures = profile.getTextures();
                    textures.setSkin(new java.net.URL(com.isilently.reinforcement.Events.headTextureCache.get(targetUUID)));
                    profile.setTextures(textures);
                    // Use setOwnerProfile instead of setPlayerProfile
                    meta.setOwnerProfile(profile);
                } catch (Exception ignored) {
                    meta.setOwningPlayer(Bukkit.getOfflinePlayer(targetUUID)); 
                }
            } else {
                meta.setOwningPlayer(Bukkit.getOfflinePlayer(targetUUID));
            }
            
            meta.setDisplayName("§b" + g.getName());
            
            List<String> lore = new java.util.ArrayList<>();
            int weight = g.getRoleWeight(player.getUniqueId());
            String roleName = weight == 5 ? "PRIMARY OWNER" : (weight == 4 ? "OWNER" : (weight == 3 ? "ADMIN" : (weight == 2 ? "MOD" : "MEMBER")));
            lore.add("§7Role: §e" + roleName);
            lore.add("§7Total Members: §f" + g.getMembers().size());
            if (g.getName().startsWith("@")) lore.add("§8Personal Group");
            
            meta.setLore(lore);
            head.setItemMeta(meta);
            inv.setItem(slot++, head);
        }
        
        player.openInventory(inv);
    }

    public static void openMemberList(Player player, Group group) {
        Inventory inv = Bukkit.createInventory(null, 54, "Members: " + group.getName());
        
        int slot = 0;
        for (UUID memberUUID : group.getMembers().keySet()) {
            if (slot >= 45) break; 
            
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            
            Player onlinePlayer = Bukkit.getPlayer(memberUUID); 
            if (onlinePlayer != null) {
                meta.setOwningPlayer(onlinePlayer);
            } else if (com.isilently.reinforcement.Events.headTextureCache.containsKey(memberUUID)) {
                try {
                    org.bukkit.profile.PlayerProfile profile = Bukkit.createPlayerProfile(memberUUID);
                    org.bukkit.profile.PlayerTextures textures = profile.getTextures();
                    textures.setSkin(new java.net.URL(com.isilently.reinforcement.Events.headTextureCache.get(memberUUID)));
                    profile.setTextures(textures);
                    meta.setOwnerProfile(profile);
                } catch (Exception ignored) {
                    meta.setOwningPlayer(Bukkit.getOfflinePlayer(memberUUID)); 
                }
            } else {
                meta.setOwningPlayer(Bukkit.getOfflinePlayer(memberUUID));
            }
            
            String pName = Bukkit.getOfflinePlayer(memberUUID).getName();
            meta.setDisplayName("§e" + (pName != null ? pName : "Unknown"));
            meta.setLore(List.of("§7Current Role: §a" + group.getMembers().get(memberUUID), "", "§eClick to edit permissions"));
            head.setItemMeta(meta);
            inv.setItem(slot++, head);
        }
        
        inv.setItem(49, createItem(Material.ARROW, "§cBack to Dashboard"));
        player.openInventory(inv);
    }

    public static void openRoleEditor(Player player, Group group, UUID targetUUID) {
        String targetName = Bukkit.getOfflinePlayer(targetUUID).getName();
        Inventory inv = Bukkit.createInventory(null, 27, "Edit Role: " + targetName);
        
        String currentRole = group.getMembers().get(targetUUID);
        
        inv.setItem(10, createItem(currentRole.equals("OWNER") ? Material.LIME_DYE : Material.RED_DYE, "§eOwner", "§7Full control (except Primary Owner)"));
        inv.setItem(12, createItem(currentRole.equals("ADMIN") ? Material.LIME_DYE : Material.RED_DYE, "§eAdmin", "§7Manage members & edit permissions"));
        inv.setItem(14, createItem(currentRole.equals("MOD") ? Material.LIME_DYE : Material.RED_DYE, "§eMod", "§7Bypass reinforcements & open doors"));
        inv.setItem(16, createItem(currentRole.equals("MEMBER") ? Material.LIME_DYE : Material.RED_DYE, "§eMember", "§7Repair blocks & open doors"));
        
        inv.setItem(26, createItem(Material.BARRIER, "§cKick Member", "§7Remove player from group entirely"));
        inv.setItem(22, createItem(Material.ARROW, "§cBack to Members"));
        player.openInventory(inv);
    }

    public static void openGroupDashboard(Player player, Group group) {
        Inventory inv = Bukkit.createInventory(null, 27, "Group: " + group.getName());
        
        inv.setItem(11, createItem(Material.PLAYER_HEAD, "§bManage Members", "§7View, edit, or remove members"));
        inv.setItem(13, createItem(Material.EMERALD, "§aInvite Member", "§7Add a new player to the group"));
        if (group.getRoleWeight(player.getUniqueId()) >= 4) {
            inv.setItem(17, createItem(Material.WRITABLE_BOOK, "§eGroup Permissions",
                    "§7Customize permissions for each role", "§7and Everyone."));
        } else {
            inv.setItem(17, createItem(Material.BARRIER, "§cGroup Permissions",
                    "§8Requires Owner permissions"));
        }
        
        if (group.getRoleWeight(player.getUniqueId()) >= 4) { // OWNER or PRIMARY_OWNER
            inv.setItem(15, createItem(Material.ANVIL, "§eGroup Settings", "§7Rename or transfer ownership"));
        } else {
            inv.setItem(15, createItem(Material.BARRIER, "§cGroup Settings", "§8Requires Owner permissions"));
        }

        if (group.getRoleWeight(player.getUniqueId()) < 5 && group.getRoleWeight(player.getUniqueId()) > 0) {
            inv.setItem(26, createItem(Material.OAK_DOOR, "§cLeave Group", "§7Revoke your membership"));
        }
        
        inv.setItem(22, createItem(Material.ARROW, "§cBack to Group List"));
        player.openInventory(inv);
    }

    public static void openPermissionEditor(Player player, Group group) {
        Inventory inv = Bukkit.createInventory(null, 54, "Permissions: " + group.getName());
        Group.Permission[] permissions = Group.Permission.values();

        for (int column = 0; column < permissions.length; column++) {
            inv.setItem(column + 1, createItem(Material.PAPER,
                    "§e" + permissions[column].getDisplayName()));
        }

        for (int row = 0; row < EDITABLE_PERMISSION_ROLES.size(); row++) {
            String role = EDITABLE_PERMISSION_ROLES.get(row);
            int inventoryRow = row + 1;
            inv.setItem(inventoryRow * 9, createItem(Material.NAME_TAG, "§b" + role));

            for (int column = 0; column < permissions.length; column++) {
                Group.Permission permission = permissions[column];
                boolean allowed = group.hasRolePermission(role, permission);
                inv.setItem(inventoryRow * 9 + column + 1,
                        createItem(allowed ? Material.LIME_DYE : Material.RED_DYE,
                                (allowed ? "§aAllowed: " : "§cDenied: ") + permission.getDisplayName(),
                                "§7Role: " + role,
                                "§eClick to toggle"));
            }
        }

        inv.setItem(53, createItem(Material.ARROW, "§cBack to Group Dashboard"));
        player.openInventory(inv);
    }
}