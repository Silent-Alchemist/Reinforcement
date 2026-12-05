package com.isilently.reinforcement.commands;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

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

        if (action.equals("invites")) {
            if (args.length != 1) {
                player.sendMessage("§eUsage: /rgroup invites");
                return true;
            }
            String invitedGroup = com.isilently.reinforcement.Events.getActiveInvite(player.getUniqueId());
            if (invitedGroup == null) {
                player.sendMessage("§eYou have no active reinforcement group invitations.");
            } else {
                player.sendMessage("§aActive invitation: §b" + invitedGroup);
                player.sendMessage("§7Use §e/rgroup join " + invitedGroup
                        + " §7to accept or §e/rgroup deny " + invitedGroup + " §7to decline.");
            }
            return true;
        }

        // 2. Block any other command from executing without a second argument
        if (args.length < 2) {
            sendUsage(player);
            return true;
        }

        // 3. Now it is 100% safe to grab args[1]
        String groupName = args[1];

        if (action.equals("create")) {
            if (!GroupManager.isValidGroupName(groupName)) {
                player.sendMessage("§cInvalid group name. Names cannot be blank, contain spaces, start with '@', or use a reserved command word.");
                return true;
            }

            Group newGroup = com.isilently.reinforcement.utils.GroupManager.createGroup(groupName, player.getUniqueId());
            if (newGroup == null) {
                player.sendMessage("§cGroup name already exists.");
            } else {
                com.isilently.reinforcement.ReinforcementPlugin plugin =
                        org.bukkit.plugin.java.JavaPlugin.getPlugin(com.isilently.reinforcement.ReinforcementPlugin.class);
                if (plugin.getSqlBridge().saveGroup(newGroup)) {
                    player.sendMessage("§aGroup '" + groupName + "' created successfully!");
                } else {
                    GroupManager.deleteGroup(newGroup.getName());
                    player.sendMessage("§cCould not create the group because it could not be saved.");
                }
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

        if (action.equals("leave")) {
            if (args.length != 2) {
                player.sendMessage("§eUsage: /rgroup leave <group>");
                return true;
            }
            UUID playerId = player.getUniqueId();
            if (!group.getMembers().containsKey(playerId)) {
                player.sendMessage("§cYou are not a member of that group.");
                return true;
            }
            if (group.getOwner().equals(playerId)) {
                player.sendMessage("§cThe primary owner cannot leave. Transfer primary ownership first.");
                return true;
            }

            String oldRole = group.getMembers().get(playerId);
            group.removeMember(playerId);
            com.isilently.reinforcement.ReinforcementPlugin plugin =
                    org.bukkit.plugin.java.JavaPlugin.getPlugin(com.isilently.reinforcement.ReinforcementPlugin.class);
            if (!plugin.getSqlBridge().saveGroup(group)) {
                group.addMember(playerId, oldRole);
                player.sendMessage("§cCould not leave the group because the change could not be saved.");
                return true;
            }
            player.sendMessage("§aYou left reinforcement group '" + group.getName() + "'.");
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
        
        if (action.equals("add")) {
            if (args.length != 3) {
                sendUsage(player);
                return true;
            }
            int actorWeight = player.hasPermission("reinforcement.admin")
                    ? 5 : group.getRoleWeight(player.getUniqueId());
            if (actorWeight < 3) {
                player.sendMessage("§cYou must be an Admin or higher to invite members.");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[2]);
            if (target == null) {
                player.sendMessage("§cPlayer " + args[2] + " is not online.");
                return true;
            }
            com.isilently.reinforcement.Events.sendGroupInvite(player, target, group);
            return true;
        }

        if (action.equals("remove")) {
            if (args.length != 3) {
                sendUsage(player);
                return true;
            }
            UUID targetId = findMember(group, args[2]);
            if (targetId == null) {
                player.sendMessage("§cNo group member matches '" + args[2]
                        + "'. Use their last-known name or UUID.");
                return true;
            }
            int actorWeight = player.hasPermission("reinforcement.admin")
                    ? 5 : group.getRoleWeight(player.getUniqueId());
            if (actorWeight < 3 || actorWeight <= group.getRoleWeight(targetId)) {
                player.sendMessage("§cYou can only remove members with a lower rank.");
                return true;
            }

            String oldRole = group.getMembers().get(targetId);
            group.removeMember(targetId);
            com.isilently.reinforcement.ReinforcementPlugin plugin =
                    org.bukkit.plugin.java.JavaPlugin.getPlugin(com.isilently.reinforcement.ReinforcementPlugin.class);
            if (!plugin.getSqlBridge().saveGroup(group)) {
                group.addMember(targetId, oldRole);
                player.sendMessage("§cCould not remove the member because the group could not be saved.");
                return true;
            }
            Player onlineTarget = Bukkit.getPlayer(targetId);
            String cachedName = Bukkit.getOfflinePlayer(targetId).getName();
            String targetName = onlineTarget != null ? onlineTarget.getName()
                    : cachedName == null ? targetId.toString() : cachedName;
            player.sendMessage("§cRemoved " + targetName + " from group " + group.getName() + ".");
            if (onlineTarget != null) {
                onlineTarget.sendMessage("§cYou were removed from reinforcement group '" + group.getName() + "'.");
            }
            return true;
        }

        sendUsage(player);
        return true;
    }

    private static UUID findMember(Group group, String identifier) {
        try {
            UUID uuid = UUID.fromString(identifier);
            return group.getMembers().containsKey(uuid) ? uuid : null;
        } catch (IllegalArgumentException ignored) {
            for (UUID memberId : group.getMembers().keySet()) {
                String memberName = Bukkit.getOfflinePlayer(memberId).getName();
                if (memberName != null && memberName.equalsIgnoreCase(identifier)) return memberId;
            }
            return null;
        }
    }

    private static void sendUsage(Player player) {
        player.sendMessage("§eUsage: /rgroup <gui|invites|create|add|join|deny|remove|leave|link> [group] [playerName|uuid]");
        player.sendMessage("§7Invites require the target to be online; removals support offline members.");
    }

    // NEW: Adds the auto-fill preview options
    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> completions = new ArrayList<>();
        if (args.length == 1) {
            String partial = args[0].toLowerCase();
            String[] options = {
                    "help", "create", "gui", "invites", "add", "join", "deny", "remove", "leave", "link"
            };
            for (String opt : options) {
                if (opt.startsWith(partial)) completions.add(opt);
            }
        } else if (args.length == 2) {
            if (args[0].equalsIgnoreCase("join") || args[0].equalsIgnoreCase("deny")) {
                if (sender instanceof Player player) {
                    String invite = com.isilently.reinforcement.Events.getActiveInvite(player.getUniqueId());
                    if (invite != null && invite.toLowerCase().startsWith(args[1].toLowerCase())) {
                        completions.add(invite);
                    }
                }
            } else if (!args[0].equalsIgnoreCase("create")
                    && !args[0].equalsIgnoreCase("help")
                    && !args[0].equalsIgnoreCase("invites")) {
                // Suggest the names of groups the player is in
                if (sender instanceof Player player) {
                    String partial = args[1].toLowerCase();
                    for (Group g : GroupManager.getAllGroups()) {
                        if (g.getOwner().equals(player.getUniqueId())
                                || g.getMembers().containsKey(player.getUniqueId())) {
                            if (g.getName().toLowerCase().startsWith(partial)) completions.add(g.getName());
                        }
                    }
                }
            }
        }
        return completions;
    }
}