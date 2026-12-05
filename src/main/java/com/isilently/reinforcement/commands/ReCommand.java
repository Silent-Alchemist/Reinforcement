package com.isilently.reinforcement.commands;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

@CommandInfo(command = "re", permission = "")
public class ReCommand implements PluginCommand {

    // Maps Player UUID to the group used by manual reinforcement mode.
    private static final Map<UUID, String> toggledPlayers = new HashMap<>();

    public static Map<UUID, String> getToggledPlayers() {
        return toggledPlayers;
    }

    @Override
    public boolean execute(CommandSender sender, Command cmd, String label, String[] args) {

        if (label.equalsIgnoreCase("reinforcement") || (args.length > 0 && args[0].equalsIgnoreCase("help"))) {
            sender.sendMessage("§8=== §bReinforcement Commands §8===");
            sender.sendMessage("§e/re [group] §7- Toggle reinforcement mode (defaults to Personal)");
            sender.sendMessage("§e/ra [group] [cap|max] §7- Reinforce blocks as you build");
            sender.sendMessage("§e/rlink <group> §7- Transfer a block you own to a group");
            sender.sendMessage("§e/rv [on|off|showgroup <name|id|off>] §7- Toggle proximity viewing and filter its group");
            sender.sendMessage("§e/rsettings §7- Customize your hologram display");
            sender.sendMessage("§e/rgroup gui §7- Open group manager");
            sender.sendMessage("§e/rgroup create <name> §7- Create a new group");
            sender.sendMessage("§e/radmin §7- Open server admin reinforcement tools");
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
            String targetGroup;
            if (args.length > 0) {
                targetGroup = args[0];
                com.isilently.reinforcement.entity.Group group =
                        com.isilently.reinforcement.utils.GroupManager.getGroup(targetGroup);
                if (group == null) {
                    player.sendMessage("§cThat group does not exist.");
                    return true;
                }
                if (group.getRoleWeight(uuid) == 0) {
                    player.sendMessage("§cYou must be a member of that group to reinforce for it.");
                    return true;
                }
                targetGroup = group.getName();
            } else {
                com.isilently.reinforcement.entity.Group group = getOrCreatePersonalGroup(player);
                if (group == null) {
                    player.sendMessage("§cYour personal reinforcement group could not be loaded.");
                    return true;
                }
                targetGroup = group.getName();
            }
            RaCommand.disable(uuid);
            toggledPlayers.put(uuid, targetGroup);
            player.sendMessage("§aReinforcement mode enabled for group: §b" + targetGroup);
        }
        return true;
    }

    public static com.isilently.reinforcement.entity.Group getOrCreatePersonalGroup(Player player) {
        String personalName = "@" + player.getName();
        com.isilently.reinforcement.entity.Group group =
                com.isilently.reinforcement.utils.GroupManager.getGroup(personalName);
        if (group == null) {
            group = com.isilently.reinforcement.utils.GroupManager.createGroup(personalName, player.getUniqueId());
            if (group != null) {
                org.bukkit.plugin.java.JavaPlugin.getPlugin(
                        com.isilently.reinforcement.ReinforcementPlugin.class).getSqlBridge().saveGroup(group);
            }
        }
        if (group != null && !group.getOwner().equals(player.getUniqueId())) return null;
        return group;
    }
}