package com.isilently.reinforcement.commands;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import com.isilently.reinforcement.Events;
import com.isilently.reinforcement.ReinforceMaterial;
import com.isilently.reinforcement.entity.Group;
import com.isilently.reinforcement.entity.ReinforcedBlock;
import com.isilently.reinforcement.utils.GroupManager;
import com.isilently.reinforcement.utils.ForcefieldConfig;

@CommandInfo(command = "ra", description = "Automatically reinforce newly placed blocks.")
public class RaCommand implements PluginCommand {
    public record ActiveMode(String groupName, ReinforceMaterial material, int cap) {}

    private static final Map<UUID, ActiveMode> activePlayers = new HashMap<>();

    public static ActiveMode getActiveMode(UUID playerId) {
        return activePlayers.get(playerId);
    }

    public static void disable(UUID playerId) {
        activePlayers.remove(playerId);
    }

    @Override
    public boolean execute(org.bukkit.command.CommandSender sender, org.bukkit.command.Command command,
            String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by players in-game.");
            return true;
        }

        UUID playerId = player.getUniqueId();
        if (activePlayers.remove(playerId) != null) {
            player.sendMessage("§cActive reinforcement mode disabled.");
            return true;
        }

        if (args.length > 2) {
            sendUsage(player);
            return true;
        }

        String groupName = null;
        String capArgument = null;
        if (args.length == 1) {
            if (isCapArgument(args[0])) {
                capArgument = args[0];
            } else {
                groupName = args[0];
            }
        } else if (args.length == 2) {
            groupName = args[0];
            capArgument = args[1];
        }

        Group group;
        if (groupName == null) {
            group = ReCommand.getOrCreatePersonalGroup(player);
            if (group == null) {
                player.sendMessage("§cYour personal reinforcement group could not be loaded.");
                return true;
            }
            groupName = group.getName();
        } else {
            group = GroupManager.getGroup(groupName);
            if (group == null) {
                player.sendMessage("§cThat group does not exist.");
                return true;
            }
            if (group.getRoleWeight(playerId) == 0) {
                player.sendMessage("§cYou must be a member of that group to reinforce for it.");
                return true;
            }
            if (!group.hasPermission(playerId, Group.Permission.REPAIR)) {
                player.sendMessage("§cYou do not have permission to add reinforcements to that group.");
                return true;
            }
            groupName = group.getName();
        }

        ReinforceMaterial material = Events.canReinforceWithMaterial(player.getInventory().getItemInMainHand().getType());
        if (material == null) {
            player.sendMessage("§cHold a configured reinforcement material in your main hand to enable /ra.");
            return true;
        }
        if (material.getBreaksPerReinforce() <= 0 || material.getMaxAllowedBreaks() <= 0) {
            player.sendMessage("§cThe held reinforcement material has invalid HP settings in config.yml.");
            return true;
        }

        long maxUnits = ((long) material.getMaxAllowedBreaks() + material.getBreaksPerReinforce() - 1)
                / material.getBreaksPerReinforce();
        int cap = 1;
        if (capArgument != null) {
            if (capArgument.equalsIgnoreCase("max")) {
                cap = (int) maxUnits;
            } else {
                try {
                    cap = Integer.parseInt(capArgument);
                } catch (NumberFormatException e) {
                    player.sendMessage("§cThe cap must be a positive number or 'max'.");
                    return true;
                }
            }
        }
        if (cap < 1 || cap > maxUnits) {
            player.sendMessage("§cThe cap must be between 1 and " + maxUnits + " for "
                    + material.getMaterial().name() + ".");
            return true;
        }

        RaCommand.disable(playerId);
        ReCommand.getToggledPlayers().remove(playerId);
        activePlayers.put(playerId, new ActiveMode(groupName, material, cap));
        player.sendMessage("§aActive reinforcement enabled for §b" + groupName + "§a using §e"
                + material.getMaterial().name() + "§a (up to " + cap + " per block).");
        return true;
    }

    public static void reinforcePlacedBlock(UUID playerId, org.bukkit.Location location, Material placedType,
            ActiveMode mode) {
        if (activePlayers.get(playerId) != mode) return;

        Player player = org.bukkit.Bukkit.getPlayer(playerId);
        if (player == null || !player.isOnline()) {
            activePlayers.remove(playerId);
            return;
        }

        Group group = GroupManager.getGroup(mode.groupName());
        if (group == null || group.getRoleWeight(playerId) == 0
                || !group.hasPermission(playerId, Group.Permission.REPAIR)) {
            activePlayers.remove(playerId);
            player.sendMessage("§cYou no longer have permission to reinforce for that group; /ra was disabled.");
            return;
        }

        Block block = location.getBlock();
        if (block.getType() != placedType || !Events.getReinforceable(placedType.name())
                || placedType.hasGravity() || placedType.name().contains("PISTON")
                || placedType.name().contains("SLIME") || placedType.name().contains("HONEY")
                || ReinforcedBlock.getAtLocation(location) != null) {
            return;
        }

        boolean forcefieldLodestone = ForcefieldConfig.matches(placedType, mode.material());
        if (forcefieldLodestone) {
            for (ReinforcedBlock existing : ReinforcedBlock.BlockList.values()) {
                org.bukkit.Location existingLocation = existing.getLocation();
                if (!existing.isLodestone() || existingLocation == null
                        || !existingLocation.getWorld().equals(location.getWorld())) {
                    continue;
                }
                if (Math.abs(existingLocation.getBlockX() - location.getBlockX()) <= 100
                        && Math.abs(existingLocation.getBlockZ() - location.getBlockZ()) <= 100) {
                    player.sendMessage("§cCannot create this forcefield: it is too close to an existing Lodestone.");
                    return;
                }
            }
        }

        int available = countMaterial(player, mode.material().getMaterial());
        if (available < mode.cap()) {
            activePlayers.remove(playerId);
            player.sendMessage("§cYou ran out of " + mode.material().getMaterial().name()
                    + " for the /ra cap. Active reinforcement was disabled.");
            return;
        }

        ReinforcedBlock reinforced = ReinforcedBlock.create(location, 0, mode.material(), playerId);
        if (reinforced == null) {
            player.sendMessage("§cCould not create reinforcement for the placed block.");
            return;
        }

        if (!takeMaterial(player, mode.material().getMaterial(), mode.cap())) {
            reinforced.destroyBlock(false);
            activePlayers.remove(playerId);
            player.sendMessage("§cCould not consume the required materials. Active reinforcement was disabled.");
            return;
        }

        reinforced.setGroupName(mode.groupName());
        if (forcefieldLodestone) reinforced.setLodestone(true);
        long hpToApply = (long) mode.cap() * mode.material().getBreaksPerReinforce();
        reinforced.reinforceBlock((int) Math.min(hpToApply, mode.material().getMaxAllowedBreaks()));
        reinforced.displayNearestDetailed(player.getLocation(), player, true);
        if (countMaterial(player, mode.material().getMaterial()) < mode.cap()) {
            activePlayers.remove(playerId);
            player.sendMessage("§cYou ran out of " + mode.material().getMaterial().name()
                    + " for the /ra cap. Active reinforcement was disabled.");
        }
    }

    private static int countMaterial(Player player, Material material) {
        int count = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item != null && item.getType() == material) count += item.getAmount();
        }
        return count;
    }

    private static boolean takeMaterial(Player player, Material material, int amount) {
        if (countMaterial(player, material) < amount) return false;

        int remaining = amount;
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int slot = 0; slot < contents.length && remaining > 0; slot++) {
            ItemStack item = contents[slot];
            if (item == null || item.getType() != material) continue;

            int taken = Math.min(remaining, item.getAmount());
            remaining -= taken;
            if (taken == item.getAmount()) {
                contents[slot] = null;
            } else {
                item.setAmount(item.getAmount() - taken);
            }
        }
        player.getInventory().setStorageContents(contents);
        return remaining == 0;
    }

    private static boolean isCapArgument(String argument) {
        if (argument.equalsIgnoreCase("max")) return true;
        if (argument.isEmpty()) return false;
        for (int i = 0; i < argument.length(); i++) {
            if (!Character.isDigit(argument.charAt(i))) return false;
        }
        return true;
    }

    private static void sendUsage(Player player) {
        player.sendMessage("§eUsage: /ra [group] [cap|max]");
        player.sendMessage("§7Hold a configured reinforcement material in your main hand.");
    }
}
