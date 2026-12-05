package com.isilently.reinforcement.commands;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

@CommandInfo(command = "rsettings", description = "Configure personal reinforcement holograms.")
public class RSettingsCommand implements PluginCommand {
    @Override
    public boolean execute(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players in-game.");
            return true;
        }
        if (args.length > 0) {
            player.sendMessage("§eUsage: /rsettings");
            return true;
        }
        PlayerSettingsGUI.open(player);
        return true;
    }
}
