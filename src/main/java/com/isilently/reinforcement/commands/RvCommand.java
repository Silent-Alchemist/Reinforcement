package com.isilently.reinforcement.commands;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

@CommandInfo(command = "rv", permission = "")
public class RvCommand implements PluginCommand {
    private static final Set<UUID> toggledPlayers = new HashSet<>();

    public static Set<UUID> getToggledPlayers() {
        return toggledPlayers;
    }

    @Override
    public boolean execute(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Players only.");
            return true;
        }

        // Determine target state (defaults to flipping the current toggle)
        boolean turnOn = !toggledPlayers.contains(player.getUniqueId()); 

        if (args.length > 0) {
            if (args[0].equalsIgnoreCase("on")) turnOn = true;
            else if (args[0].equalsIgnoreCase("off")) turnOn = false;
        }

        if (turnOn) {
            toggledPlayers.add(player.getUniqueId());
            player.sendMessage("§aProximity block viewing enabled.");
        } else {
            toggledPlayers.remove(player.getUniqueId());
            player.sendMessage("§cProximity block viewing disabled.");
            
            // Clean up any holograms that are currently floating for this player
            com.isilently.reinforcement.Events.visibleBlocks.forEach(b -> b.getHologram().hideHologramDelayed(player));
        }
        return true;
    }
}