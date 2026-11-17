package com.isilently.reinforcement.commands;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.isilently.reinforcement.entity.Group;

@CommandInfo(command = "rlink", permission = "")
public class RlinkCommand implements PluginCommand {

    @Override
    public boolean execute(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player player)) return true;

        if (args.length == 0) {
            player.sendMessage("§cUsage: /rlink <groupName> (or '/rlink off' to cancel)");
            return true;
        }

        String targetGroup = args[0];

        // 1. Intercept "off" to cancel the mode
        if (targetGroup.equalsIgnoreCase("off") || targetGroup.equalsIgnoreCase(com.isilently.reinforcement.Events.pendingGroupLink.get(player.getUniqueId()))) {
            com.isilently.reinforcement.Events.pendingGroupLink.remove(player.getUniqueId());
            player.sendMessage("§cLink mode disabled.");
            return true;
        }

        // 2. Validate the target group exists
        Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(targetGroup);
        if (group == null) {
            player.sendMessage("§cGroup '" + targetGroup + "' does not exist.");
            return true;
        }

        // 3. Verify they are an Owner in the target group (or a server Admin)
        if (group.getRoleWeight(player.getUniqueId()) < 4 && !player.hasPermission("reinforcement.admin")) {
            player.sendMessage("§cYou must be an Owner of the target group to link blocks to it.");
            return true;
        }

        // 4. Activate infinite link mode
        com.isilently.reinforcement.Events.pendingGroupLink.put(player.getUniqueId(), group.getName());
        player.sendMessage("§aLink mode activated indefinitely.");
        player.sendMessage("§7Punch blocks you own to assign them to §b" + group.getName() + "§7.");
        player.sendMessage("§7Type §e/rlink off §7to stop.");
        return true;
    }
}