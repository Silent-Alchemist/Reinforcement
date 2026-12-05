package com.isilently.reinforcement.commands;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import com.isilently.reinforcement.entity.Group;
import com.isilently.reinforcement.utils.GroupManager;
import com.isilently.reinforcement.utils.PlayerSettings;
import com.isilently.reinforcement.utils.SQLBridge;

@CommandInfo(command = "rv", permission = "")
public class RvCommand implements PluginCommand, TabCompleter {
    private static final Set<UUID> toggledPlayers = new java.util.HashSet<>();

    public static Set<UUID> getToggledPlayers() {
        return toggledPlayers;
    }

    public static void clearPlayer(UUID playerId) {
        toggledPlayers.remove(playerId);
    }

    @Override
    public boolean execute(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Players only.");
            return true;
        }

        UUID playerId = player.getUniqueId();
        if (args.length > 0 && args[0].equalsIgnoreCase("showgroup")) {
            if (args.length == 1) {
                long groupId = settings(playerId).groupFilterId();
                Group filteredGroup = GroupManager.getGroupById(groupId);
                player.sendMessage(groupId == 0
                        ? "§eNearby group filter: none."
                        : "§eNearby group filter: §b"
                                + (filteredGroup == null ? "Group #" + groupId : filteredGroup.getName())
                                + " §7(#" + groupId + ").");
                return true;
            }
            if (args.length != 2) {
                sendUsage(player);
                return true;
            }

            PlayerSettings current = settings(playerId);
            PlayerSettings updated;
            if (args[1].equalsIgnoreCase("off") || args[1].equalsIgnoreCase("none")) {
                updated = current.withGroupFilterId(0);
            } else {
                Group group = GroupManager.getGroup(args[1]);
                if (group == null) {
                    try {
                        group = GroupManager.getGroupById(Long.parseLong(args[1]));
                    } catch (NumberFormatException ignored) {
                        // The argument was not a numeric group ID; the name lookup already failed.
                    }
                }
                if (group == null) {
                    player.sendMessage("§cNo reinforcement group matches '" + args[1] + "'.");
                    return true;
                }
                if (group.getId() <= 0) {
                    player.sendMessage("§cThat group has no saved ID and cannot be used as a filter yet.");
                    return true;
                }
                updated = current.withGroupFilterId(group.getId());
            }

            if (!plugin().getSqlBridge().savePlayerSettings(playerId, updated)) {
                player.sendMessage("§cCould not save your reinforcement settings. Check the server log.");
                return true;
            }
            if (updated.groupFilterId() == 0) {
                player.sendMessage("§aNearby group filter cleared.");
            } else {
                Group group = GroupManager.getGroupById(updated.groupFilterId());
                player.sendMessage("§aNearby group filter set to §b"
                        + (group == null ? "Group #" + updated.groupFilterId() : group.getName()) + "§a.");
            }
            if (toggledPlayers.contains(playerId)) {
                com.isilently.reinforcement.Events.refreshRvForPlayer(player);
            }
            return true;
        }

        if (args.length > 1 || (args.length == 1
                && !args[0].equalsIgnoreCase("on") && !args[0].equalsIgnoreCase("off"))) {
            sendUsage(player);
            return true;
        }

        boolean turnOn = !toggledPlayers.contains(playerId);
        if (args.length == 1) turnOn = args[0].equalsIgnoreCase("on");

        if (turnOn) {
            toggledPlayers.add(playerId);
            player.sendMessage("§aProximity block viewing enabled.");
            com.isilently.reinforcement.Events.refreshRvForPlayer(player);
        } else {
            toggledPlayers.remove(playerId);
            player.sendMessage("§cProximity block viewing disabled.");
            com.isilently.reinforcement.Events.hideRvForPlayer(player, true);
        }
        return true;
    }

    private static void sendUsage(Player player) {
        player.sendMessage("§eUsage: /rv [on|off|showgroup <name|id|off>]");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> completions = new ArrayList<>();
        if (args.length == 1) {
            for (String option : List.of("on", "off", "showgroup")) {
                if (option.startsWith(args[0].toLowerCase())) completions.add(option);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("showgroup")) {
            String partial = args[1].toLowerCase();
            if ("off".startsWith(partial)) completions.add("off");
            for (Group group : GroupManager.getAllGroups()) {
                if (group.getName().toLowerCase().startsWith(partial)) {
                    completions.add(group.getName());
                }
            }
        }
        return completions;
    }

    private static PlayerSettings settings(UUID playerId) {
        return plugin().getSqlBridge().getPlayerSettings(playerId);
    }

    private static com.isilently.reinforcement.ReinforcementPlugin plugin() {
        return org.bukkit.plugin.java.JavaPlugin.getPlugin(
                com.isilently.reinforcement.ReinforcementPlugin.class);
    }
}