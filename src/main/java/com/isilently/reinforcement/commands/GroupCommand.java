package com.isilently.reinforcement.commands;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.isilently.reinforcement.entity.Group;
import com.isilently.reinforcement.utils.GroupManager;

@CommandInfo(
    command = "group",
    permission = "reinforcement.group"
)
public class GroupCommand implements PluginCommand {

    @Override
    public boolean execute(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("This command can only be used by players in-game.");
            return true;
        }

        Player player = (Player) sender;

        if (args.length < 2) {
            player.sendMessage("§eUsage: /group <create|gui|add|remove> <groupName> [playerName]");
            return true;
        }

        String action = args[0].toLowerCase();
        String groupName = args[1];

        if (action.equals("create")) {
            Group newGroup = GroupManager.createGroup(groupName, player.getUniqueId());
            if (newGroup == null) {
                player.sendMessage("§cGroup name already exists.");
            } else {
                player.sendMessage("§aGroup '" + groupName + "' created successfully!");
            }
            return true;
        }

        Group group = GroupManager.getGroup(groupName);
        if (group == null) {
            player.sendMessage("§cGroup not found.");
            return true;
        }

        if (!group.getOwner().equals(player.getUniqueId()) && !player.hasPermission("reinforcement.admin")) {
            player.sendMessage("§cYou do not own this group.");
            return true;
        }

        if (action.equals("gui")) {
            GroupGUI.openGroupPanel(player, group);
            return true;
        }

        if (action.equals("link")) {
            com.isilently.reinforcement.Events.pendingGroupLink.put(player.getUniqueId(), group.getName());
            player.sendMessage("§aLink mode activated. Punch a reinforced block to assign it to '" + group.getName() + "'.");
            return true;
        }

        if (args.length >= 3) {
            String targetName = args[2];
            Player target = Bukkit.getPlayerExact(targetName);
            
            if (target == null) {
                player.sendMessage("§cPlayer " + targetName + " is not online.");
                return true;
            }

            if (action.equals("add")) {
                group.addMember(target.getUniqueId());
                player.sendMessage("§aAdded " + target.getName() + " to group.");
            } else if (action.equals("remove")) {
                group.removeMember(target.getUniqueId());
                player.sendMessage("§cRemoved " + target.getName() + " from group.");
            }
        }

        return true;
    }
}
