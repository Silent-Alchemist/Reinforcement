package com.isilently.reinforcement.commands;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

@CommandInfo(command = "re", permission = "")
public class ReCommand implements PluginCommand {

    // Maps Player UUID -> Target Group Name (Empty string "" means personal)
    private static final Map<UUID, String> toggledPlayers = new HashMap<>();

    public static Map<UUID, String> getToggledPlayers() {
        return toggledPlayers;
    }

    @Override
    public boolean execute(CommandSender sender, Command cmd, String label, String[] args) {

        if (label.equalsIgnoreCase("reinforcement") || (args.length > 0 && args[0].equalsIgnoreCase("help"))) {
            sender.sendMessage("§8=== §bReinforcement Commands §8===");
            sender.sendMessage("§e/re [group] §7- Toggle reinforcement mode (defaults to Personal)");
            sender.sendMessage("§e/rlink <group> §7- Transfer a block you own to a group");
            sender.sendMessage("§e/rv [on|off] §7- Toggle proximity holograms");
            sender.sendMessage("§e/rgroup gui §7- Open group manager");
            sender.sendMessage("§e/rgroup create <name> §7- Create a new group");
            sender.sendMessage("§8Wiki: §7(Link coming soon)");
            return true;
        }

        if (!(sender instanceof Player)) return true;
        Player player = (Player) sender;
        UUID uuid = player.getUniqueId();

        if (toggledPlayers.containsKey(uuid)) {
            toggledPlayers.remove(uuid);
            player.sendMessage("§cReinforcement mode disabled.");
        } else {
            String targetGroup = "";
            if (args.length > 0) {
                targetGroup = args[0];
                // Check if group exists. If it doesn't, we should ideally warn them, but for now, we'll allow creating groups on the fly or just warn.
                if (com.isilently.reinforcement.utils.GroupManager.getGroup(targetGroup) == null) {
                    player.sendMessage("§eWarning: Group '" + targetGroup + "' does not exist. Reinforcements may not be accessible until it is created.");
                }
            }
            toggledPlayers.put(uuid, targetGroup);
            
            if (targetGroup.isEmpty()) {
                // NEW: Auto-create the @Username personal group if it doesn't exist
                String personalName = "@" + player.getName();
                if (com.isilently.reinforcement.utils.GroupManager.getGroup(personalName) == null) {
                    com.isilently.reinforcement.utils.GroupManager.createGroup(personalName, player.getUniqueId());
                }
                toggledPlayers.put(uuid, personalName);
                player.sendMessage("§aReinforcement mode enabled §7(Personal)");
            } else {
                toggledPlayers.put(uuid, targetGroup);
                player.sendMessage("§aReinforcement mode enabled for group: §b" + targetGroup);
            }
        }
        return true;
    }
}