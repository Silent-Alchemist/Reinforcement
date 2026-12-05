package com.isilently.reinforcement.commands;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;

import com.isilently.reinforcement.Events;
import com.isilently.reinforcement.ReinforcementPlugin;
import com.isilently.reinforcement.utils.GroupManager;
import com.isilently.reinforcement.utils.PlayerSettings;
import com.isilently.reinforcement.utils.SQLBridge;

public final class PlayerSettingsGUI {
    private static final String TITLE = "Reinforcement Settings";

    private PlayerSettingsGUI() {}

    public static void open(Player player) {
        SQLBridge sqlBridge = plugin().getSqlBridge();
        PlayerSettings settings = sqlBridge.getPlayerSettings(player.getUniqueId());
        Inventory inventory = Bukkit.createInventory(null, 27, TITLE);

        inventory.setItem(10, GroupGUI.createItem(
                settings.showGroup() ? Material.NAME_TAG : Material.PAPER,
                toggleName("Reinforcement group", settings.showGroup()),
                "§7Show the group or owner above the hologram."));
        inventory.setItem(12, GroupGUI.createItem(
                settings.showPercentage() ? Material.LIME_DYE : Material.GRAY_DYE,
                toggleName("Percentage HP", settings.showPercentage()),
                "§7Add the percentage of HP remaining."));
        inventory.setItem(14, GroupGUI.createItem(
                settings.showMaximumHp() ? Material.IRON_INGOT : Material.GRAY_DYE,
                toggleName("Maximum HP", settings.showMaximumHp()),
                "§7Add the maximum HP value."));
        inventory.setItem(16, GroupGUI.createItem(
                settings.filterByHeldTier() ? Material.EMERALD : Material.GRAY_DYE,
                toggleName("Only held material tier", settings.filterByHeldTier()),
                "§7When /rv is on, only show blocks reinforced",
                "§7with the tier currently in your main hand."));

        String filterName = settings.groupFilterId() == 0
                ? "None"
                : groupFilterLabel(settings.groupFilterId());
        inventory.setItem(22, GroupGUI.createItem(
                Material.BOOK,
                "§eNearby group filter: §f" + filterName,
                "§7Set with §e/rv showgroup <name | id>",
                "§7Clear with §e/rv showgroup off"));

        player.openInventory(inventory);
    }

    public static boolean handleInventoryClick(InventoryClickEvent event) {
        if (!isSettingsMenu(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                .plainText().serialize(event.getView().title()))) return false;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || event.getClickedInventory() != event.getView().getTopInventory()) {
            return true;
        }

        SQLBridge sqlBridge = plugin().getSqlBridge();
        PlayerSettings settings = sqlBridge.getPlayerSettings(player.getUniqueId());
        PlayerSettings updated;
        switch (event.getSlot()) {
            case 10 -> updated = settings.withShowGroup(!settings.showGroup());
            case 12 -> updated = settings.withShowPercentage(!settings.showPercentage());
            case 14 -> updated = settings.withShowMaximumHp(!settings.showMaximumHp());
            case 16 -> updated = settings.withFilterByHeldTier(!settings.filterByHeldTier());
            default -> {
                return true;
            }
        }

        if (!sqlBridge.savePlayerSettings(player.getUniqueId(), updated)) {
            player.sendMessage("§cCould not save your reinforcement settings. Check the server log.");
            return true;
        }

        player.sendMessage("§aReinforcement settings updated.");
        if (com.isilently.reinforcement.commands.RvCommand.getToggledPlayers().contains(player.getUniqueId())) {
            Events.refreshRvForPlayer(player);
        }
        open(player);
        return true;
    }

    public static boolean isSettingsMenu(String title) {
        return TITLE.equals(title);
    }

    public static void handleInventoryDrag(InventoryDragEvent event) {
        if (isSettingsMenu(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                .plainText().serialize(event.getView().title()))) {
            event.setCancelled(true);
        }
    }

    private static String toggleName(String label, boolean enabled) {
        return (enabled ? "§a" : "§7") + label + ": " + (enabled ? "On" : "Off");
    }

    private static String groupFilterLabel(long groupId) {
        var group = GroupManager.getGroupById(groupId);
        return group == null ? "Group #" + groupId : group.getName() + " (#" + groupId + ")";
    }

    private static ReinforcementPlugin plugin() {
        return org.bukkit.plugin.java.JavaPlugin.getPlugin(ReinforcementPlugin.class);
    }
}
