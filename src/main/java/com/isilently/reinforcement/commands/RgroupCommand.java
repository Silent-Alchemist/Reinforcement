package com.isilently.reinforcement.commands;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import com.isilently.reinforcement.entity.Group;
import com.isilently.reinforcement.utils.GroupManager;

@CommandInfo(command = "rgroup", permission = "")
public class RgroupCommand implements PluginCommand, TabCompleter { // Implements TabCompleter

    @Override
    public boolean execute(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("This command can only be used by players in-game.");
            return true;
        }

        Player player = (Player) sender;

        if (args.length == 0) {
            GroupGUI.openMasterList(player);
            return true;
        }

        String action = args[0].toLowerCase();

        // 1. Safely handle commands that don't need a group name
        if (action.equals("gui")) {
            if (args.length >= 2) {
                Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(args[1]);
                if (group != null) {
                    GroupGUI.openGroupDashboard(player, group);
                } else {
                    player.sendMessage("§cGroup not found.");
                }
            } else {
                GroupGUI.openMasterList(player);
            }
            return true;
        }

        // 2. Block any other command from executing without a second argument
        if (args.length < 2) {
            player.sendMessage("§eUsage: /rgroup <create|add|remove|link> <groupName> [playerName]");
            return true;
        }

        // 3. Now it is 100% safe to grab args[1]
        String groupName = args[1];

        if (action.equals("create")) {
            if (groupName.startsWith("@") || groupName.equalsIgnoreCase("gui")) {
                player.sendMessage("§cInvalid name. Groups cannot be named 'gui' or start with '@'.");
                return true;
            }

            Group newGroup = com.isilently.reinforcement.utils.GroupManager.createGroup(groupName, player.getUniqueId());
            if (newGroup == null) {
                player.sendMessage("§cGroup name already exists.");
            } else {
                com.isilently.reinforcement.ReinforcementPlugin plugin =
                        org.bukkit.plugin.java.JavaPlugin.getPlugin(com.isilently.reinforcement.ReinforcementPlugin.class);
                plugin.getSqlBridge().saveGroup(newGroup);
                player.sendMessage("§aGroup '" + groupName + "' created successfully!");
            }
            return true;
        }

        // NEW: Intercept 'link off' BEFORE looking up the group to prevent "Group not found"
        if (action.equals("link") && groupName.equalsIgnoreCase("off")) {
            com.isilently.reinforcement.Events.pendingGroupLink.remove(player.getUniqueId());
            player.sendMessage("§cLink mode disabled.");
            return true;
        }

        // Only ONE group lookup for the rest of the commands
        Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(groupName);
        if (group == null) {
            player.sendMessage("§cGroup not found.");
            return true;
        }

        if (action.equals("link")) {
            // Verify they have permission to move a block INTO this target group
            if (group.getRoleWeight(player.getUniqueId()) < 4 && !player.hasPermission("reinforcement.admin")) {
                player.sendMessage("§cYou must be an Owner of the target group to link blocks to it.");
                return true;
            }

            com.isilently.reinforcement.Events.pendingGroupLink.put(player.getUniqueId(), group.getName());
            player.sendMessage("§aLink mode activated indefinitely.");
            player.sendMessage("§7Punch blocks you own to assign them to §b" + group.getName() + "§7.");
            player.sendMessage("§7Type §e/rgroup link off §7to stop.");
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
                int actorWeight = player.hasPermission("reinforcement.admin")
                        ? 5 : group.getRoleWeight(player.getUniqueId());
                if (actorWeight < 3) {
                    player.sendMessage("§cYou must be an Admin or higher to add members.");
                    return true;
                }
                if (group.getMembers().containsKey(target.getUniqueId())) {
                    player.sendMessage("§cThat player is already a member of the group.");
                    return true;
                }
                group.addMember(target.getUniqueId());
                com.isilently.reinforcement.ReinforcementPlugin plugin =
                        org.bukkit.plugin.java.JavaPlugin.getPlugin(com.isilently.reinforcement.ReinforcementPlugin.class);
                plugin.getSqlBridge().saveGroup(group);
                player.sendMessage("§aAdded " + target.getName() + " to group.");
            } else if (action.equals("remove")) {
                int actorWeight = player.hasPermission("reinforcement.admin")
                        ? 5 : group.getRoleWeight(player.getUniqueId());
                if (!group.getMembers().containsKey(target.getUniqueId())
                        || actorWeight < 3 || actorWeight <= group.getRoleWeight(target.getUniqueId())) {
                    player.sendMessage("§cYou can only remove members with a lower rank.");
                    return true;
                }
                group.removeMember(target.getUniqueId());
                com.isilently.reinforcement.ReinforcementPlugin plugin =
                        org.bukkit.plugin.java.JavaPlugin.getPlugin(com.isilently.reinforcement.ReinforcementPlugin.class);
                plugin.getSqlBridge().saveGroup(group);
                player.sendMessage("§cRemoved " + target.getName() + " from group.");
            } else {
                player.sendMessage("§eUsage: /rgroup <create|add|remove|link> <groupName> [playerName]");
            }
        } else {
            player.sendMessage("§eUsage: /rgroup <create|add|remove|link> <groupName> [playerName]");
        }

        return true;
    }

    // NEW: Adds the auto-fill preview options
    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> completions = new ArrayList<>();
        if (args.length == 1) {
            String partial = args[0].toLowerCase();
            String[] options = {"help", "create", "gui", "add", "remove", "link"};
            for (String opt : options) {
                if (opt.startsWith(partial)) completions.add(opt);
            }
        } else if (args.length == 2 && !args[0].equalsIgnoreCase("create") && !args[0].equalsIgnoreCase("help")) {
            // Suggest the names of groups the player is in
            if (sender instanceof Player) {
                Player player = (Player) sender;
                String partial = args[1].toLowerCase();
                for (Group g : GroupManager.getAllGroups()) {
                    if (g.getOwner().equals(player.getUniqueId()) || g.getMembers().containsKey(player.getUniqueId())) {
                        if (g.getName().toLowerCase().startsWith(partial)) completions.add(g.getName());
                    }
                }
            }
        }
        return completions;
    }
}