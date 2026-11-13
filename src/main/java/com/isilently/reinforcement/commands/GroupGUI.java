package com.isilently.reinforcement.commands;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import com.isilently.reinforcement.entity.Group;

public class GroupGUI {
    
    public static void openGroupPanel(Player player, Group group) {
        Inventory gui = Bukkit.createInventory(null, 27, "§8Group: " + group.getName());

        // Add Member
        ItemStack addMember = new ItemStack(Material.EMERALD_BLOCK);
        ItemMeta addMeta = addMember.getItemMeta();
        addMeta.setDisplayName("§aAdd Member");
        addMember.setItemMeta(addMeta);
        gui.setItem(11, addMember);

        // Remove Member
        ItemStack removeMember = new ItemStack(Material.REDSTONE_BLOCK);
        ItemMeta removeMeta = removeMember.getItemMeta();
        removeMeta.setDisplayName("§cRemove Member");
        removeMember.setItemMeta(removeMeta);
        gui.setItem(15, removeMember);
        
        player.openInventory(gui);
    }
}
