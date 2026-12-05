package com.isilently.reinforcement.commands;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import com.isilently.reinforcement.entity.Group;
import com.isilently.reinforcement.entity.ReinforcedBlock;
import com.isilently.reinforcement.utils.AdminService;
import com.isilently.reinforcement.utils.ForcefieldConfig;
import com.isilently.reinforcement.utils.GroupManager;

@CommandInfo(command = "radmin", description = "Server administrator reinforcement management",
        permission = "reinforcement.admin", usage = "/radmin help")
public class RadminCommand implements PluginCommand, TabCompleter {
    private enum PendingType {
        REMOVE_REINFORCEMENT,
        PURGE_AIR
    }

    private record PendingAction(PendingType type, Location location, int radius, long expiresAt) {}

    private static final long CONFIRMATION_LIFETIME_MILLIS = 60_000L;
    private static final Map<UUID, PendingAction> pendingActions = new HashMap<>();

    @Override
    public boolean execute(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("reinforcement.admin")) {
            sender.sendMessage("You don't have permission for that.");
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("gui")) {
            if (sender instanceof Player player) {
                AdminGUI.openGroupList(player, "", 0);
            } else {
                sendUsage(sender);
            }
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "help" -> sendUsage(sender);
            case "groups" -> listGroups(sender, joinArgs(args, 1));
            case "group" -> inspectGroup(sender, args);
            case "deletegroup" -> deleteGroup(sender, args);
            case "cleargroup" -> clearGroup(sender, args);
            case "forcefields" -> listForcefields(sender, joinArgs(args, 1));
            case "removehere" -> removeHere(sender, args);
            case "remove" -> removeAtLocation(sender, args);
            case "purgeair" -> purgeAir(sender, args);
            case "confirm" -> confirm(sender, args);
            case "cancel" -> cancel(sender, args);
            default -> sendUsage(sender);
        }
        return true;
    }

    private static void listGroups(CommandSender sender, String query) {
        List<Group> groups = new ArrayList<>();
        String normalizedQuery = query.toLowerCase();
        for (Group group : GroupManager.getAllGroups()) {
            String owner = AdminService.getPlayerName(group.getOwner()).toLowerCase();
            if (normalizedQuery.isEmpty()
                    || group.getName().toLowerCase().contains(normalizedQuery)
                    || owner.contains(normalizedQuery)
                    || ("id:" + group.getId()).contains(normalizedQuery)
                    || Long.toString(group.getId()).contains(normalizedQuery)) {
                groups.add(group);
            }
        }
        groups.sort(Comparator.comparingLong(Group::getId));
        if (groups.isEmpty()) {
            sender.sendMessage("§eNo reinforcement groups matched that search.");
        } else {
            sender.sendMessage("§8--- §bReinforcement groups (" + groups.size() + ") §8---");
            int limit = Math.min(groups.size(), 50);
            for (int i = 0; i < limit; i++) {
                Group group = groups.get(i);
                sender.sendMessage("§7ID:" + group.getId() + " §f" + group.getName()
                        + " §7Owner: §f" + AdminService.getPlayerName(group.getOwner())
                        + " §7Members: §f" + group.getMembers().size()
                        + " §7Reinforcements: §f" + AdminService.countGroupReinforcements(group));
            }
            if (groups.size() > limit) {
                sender.sendMessage("§7Showing " + limit + " of " + groups.size() + " results.");
            }
        }
        if (sender instanceof Player player) AdminGUI.openGroupList(player, query, 0);
    }

    private static void inspectGroup(CommandSender sender, String[] args) {
        if (args.length != 2) {
            sender.sendMessage("§eUsage: /radmin group <name|ID:groupId>");
            return;
        }
        Group group = AdminService.resolveGroup(args[1]);
        if (group == null) {
            sender.sendMessage("§cGroup not found.");
            return;
        }
        AdminGUI.sendGroupDetails(sender, group);
        if (sender instanceof Player player) AdminGUI.openGroupDetail(player, group, "", 0);
    }

    private static void deleteGroup(CommandSender sender, String[] args) {
        if (args.length < 2 || args.length > 3) {
            sender.sendMessage("§eUsage: /radmin deletegroup <name|ID:groupId> [confirm]");
            return;
        }
        if (args.length == 3 && !args[2].equalsIgnoreCase("confirm")) {
            sender.sendMessage("§eUsage: /radmin deletegroup <name|ID:groupId> [confirm]");
            return;
        }
        Group group = AdminService.resolveGroup(args[1]);
        if (group == null) {
            sender.sendMessage("§cGroup not found.");
            return;
        }
        if (AdminService.isPersonalGroup(group)) {
            sender.sendMessage("§cPersonal groups cannot be deleted. Use /radmin cleargroup ID:"
                    + group.getId() + " to remove their reinforcements while keeping the group.");
            return;
        }
        if (args.length == 3 && args[2].equalsIgnoreCase("confirm")) {
            performGroupDeletion(sender, group);
            return;
        }
        if (sender instanceof Player player) {
            AdminGUI.openDeleteConfirmation(player, group, "", 0);
        } else {
            sender.sendMessage("§cThis removes all group reinforcement records but leaves the blocks.");
            sender.sendMessage("§eRepeat with confirmation: /radmin deletegroup ID:" + group.getId() + " confirm");
        }
    }

    private static void clearGroup(CommandSender sender, String[] args) {
        if (args.length < 2 || args.length > 3
                || (args.length == 3 && !args[2].equalsIgnoreCase("confirm"))) {
            sender.sendMessage("§eUsage: /radmin cleargroup <name|ID:groupId> [confirm]");
            return;
        }
        Group group = AdminService.resolveGroup(args[1]);
        if (group == null) {
            sender.sendMessage("§cGroup not found.");
            return;
        }
        if (args.length == 3) {
            performGroupReinforcementClear(sender, group);
        } else if (sender instanceof Player player) {
            AdminGUI.openClearConfirmation(player, group, "", 0);
        } else {
            sender.sendMessage("§cThis removes all reinforcement/forcefield records but keeps the group and blocks.");
            sender.sendMessage("§eRepeat with confirmation: /radmin cleargroup ID:" + group.getId() + " confirm");
        }
    }

    private static void performGroupDeletion(CommandSender sender, Group group) {
        if (AdminService.isPersonalGroup(group)) {
            sender.sendMessage("§cPersonal groups cannot be deleted. Use /radmin cleargroup ID:"
                    + group.getId() + " to clear only their reinforcements.");
            return;
        }
        if (AdminService.deleteGroup(group, sender.getName())) {
            sender.sendMessage("§aDeleted group §f" + group.getName()
                    + "§a and its reinforcement data. Physical blocks remain unchanged.");
        } else {
            sender.sendMessage("§cGroup deletion failed; check the server log.");
        }
    }

    private static void performGroupReinforcementClear(CommandSender sender, Group group) {
        int removed = AdminService.clearGroupReinforcements(group, sender.getName());
        if (removed < 0) {
            sender.sendMessage("§cCould not clear group reinforcements; check the server log.");
            return;
        }
        sender.sendMessage("§aRemoved " + removed + " reinforcement record(s) from §f" + group.getName()
                + "§a. The group and physical blocks remain.");
    }

    private static void listForcefields(CommandSender sender, String query) {
        if (!ForcefieldConfig.isEnabled()) {
            sender.sendMessage("§eForcefields are disabled by configuration.");
            return;
        }
        String normalizedQuery = query.toLowerCase();
        int shown = 0;
        sender.sendMessage("§8--- §bActive reinforcement forcefields §8---");
        for (ReinforcedBlock block : ReinforcedBlock.BlockList.values()) {
            if (!block.isLodestone()) continue;
            Group group = GroupManager.getGroup(block.getGroupName());
            String groupId = group == null ? "" : "ID:" + group.getId();
            String location = AdminService.formatLocation(block.getLocation());
            String groupName = block.getGroupName() == null ? "" : block.getGroupName();
            String searchable = (groupName + " " + groupId + " " + location).toLowerCase();
            if (!normalizedQuery.isEmpty() && !searchable.contains(normalizedQuery)) continue;
            sender.sendMessage("§7" + groupId + " §f" + (groupName.isBlank() ? "(no group)" : groupName)
                    + " §7at §f" + location + " §7HP: §f" + block.getBreaksLeft()
                    + "/" + block.getMaterialUsed().getMaxAllowedBreaks());
            shown++;
        }
        if (shown == 0) sender.sendMessage("§eNo forcefields matched that search.");
    }

    private static void removeHere(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cUse /radmin remove <world> <x> <y> <z> [confirm] from console.");
            return;
        }
        if (args.length > 2 || (args.length == 2 && !args[1].equalsIgnoreCase("confirm"))) {
            sender.sendMessage("§eUsage: /radmin removehere [confirm]");
            return;
        }
        if (args.length == 1) {
            promptRemoveHere(player);
            return;
        }
        Block target = player.getTargetBlockExact(10);
        if (target == null) {
            player.sendMessage("§cLook at a reinforced block within 10 blocks.");
            return;
        }
        ReinforcedBlock reinforced = ReinforcedBlock.getAtLocation(target.getLocation());
        if (reinforced == null) {
            player.sendMessage("§cThat block is not reinforced.");
            return;
        }
        performRemoval(player, reinforced.getLocation());
    }

    public static void promptRemoveHere(Player player) {
        if (!player.hasPermission("reinforcement.admin")) {
            player.sendMessage("§cYou don't have permission for that.");
            return;
        }
        Block target = player.getTargetBlockExact(10);
        if (target == null) {
            player.sendMessage("§cLook at a reinforced block within 10 blocks.");
            return;
        }
        ReinforcedBlock reinforced = ReinforcedBlock.getAtLocation(target.getLocation());
        if (reinforced == null) {
            player.sendMessage("§cThat block is not reinforced.");
            return;
        }
        pendingActions.put(player.getUniqueId(), new PendingAction(
                PendingType.REMOVE_REINFORCEMENT, reinforced.getLocation().clone(), 0,
                System.currentTimeMillis() + CONFIRMATION_LIFETIME_MILLIS));
        player.closeInventory();
        player.sendMessage("§eRemove the reinforcement at §f" + AdminService.formatLocation(reinforced.getLocation())
                + "§e? The block will remain. Type §a/radmin confirm §eor §c/radmin cancel§e.");
    }

    private static void removeAtLocation(CommandSender sender, String[] args) {
        if (args.length < 5 || args.length > 6) {
            sender.sendMessage("§eUsage: /radmin remove <world> <x> <y> <z> [confirm]");
            return;
        }
        if (args.length == 6 && !args[5].equalsIgnoreCase("confirm")) {
            sender.sendMessage("§eUsage: /radmin remove <world> <x> <y> <z> [confirm]");
            return;
        }
        World world = Bukkit.getWorld(args[1]);
        if (world == null) {
            sender.sendMessage("§cWorld not found or not loaded.");
            return;
        }
        Location location;
        try {
            location = new Location(world, Integer.parseInt(args[2]), Integer.parseInt(args[3]),
                    Integer.parseInt(args[4]));
        } catch (NumberFormatException e) {
            sender.sendMessage("§cCoordinates must be integers.");
            return;
        }
        ReinforcedBlock reinforced = ReinforcedBlock.getAtLocation(location);
        if (reinforced == null) {
            sender.sendMessage("§cNo reinforcement exists at that location.");
            return;
        }
        if (args.length == 6 && args[5].equalsIgnoreCase("confirm")) {
            performRemoval(sender, reinforced.getLocation());
        } else if (sender instanceof Player player) {
            pendingActions.put(player.getUniqueId(), new PendingAction(
                    PendingType.REMOVE_REINFORCEMENT, reinforced.getLocation().clone(), 0,
                    System.currentTimeMillis() + CONFIRMATION_LIFETIME_MILLIS));
            player.sendMessage("§eRemove the reinforcement at §f" + AdminService.formatLocation(reinforced.getLocation())
                    + "§e? Type §a/radmin confirm §eor §c/radmin cancel§e.");
        } else {
            sender.sendMessage("§cThis removes reinforcement data only; the block remains.");
            sender.sendMessage("§eRepeat with confirmation: /radmin remove " + AdminService.formatLocation(reinforced.getLocation()) + " confirm");
        }
    }

    private static void purgeAir(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cRun /radmin purgeair <radius> in-game to choose a center.");
            return;
        }
        if (args.length > 3 || (args.length == 3 && !args[2].equalsIgnoreCase("confirm"))) {
            sender.sendMessage("§eUsage: /radmin purgeair [radius] [confirm]");
            return;
        }
        int radius = 50;
        try {
            if (args.length >= 2 && !args[1].equalsIgnoreCase("confirm")) {
                radius = Integer.parseInt(args[1]);
            }
        } catch (NumberFormatException e) {
            player.sendMessage("§cRadius must be an integer from 1 to 512.");
            return;
        }
        if (radius < 1 || radius > 512) {
            player.sendMessage("§cRadius must be between 1 and 512.");
            return;
        }
        Location center = player.getLocation().getBlock().getLocation();
        if ((args.length == 2 && args[1].equalsIgnoreCase("confirm"))
                || (args.length == 3 && args[2].equalsIgnoreCase("confirm"))) {
            performAirPurge(player, center, radius);
        } else {
            promptPurgeAir(player, radius);
        }
    }

    public static void promptPurgeAir(Player player, int radius) {
        if (!player.hasPermission("reinforcement.admin")) {
            player.sendMessage("§cYou don't have permission for that.");
            return;
        }
        if (radius < 1 || radius > 512) {
            player.sendMessage("§cRadius must be between 1 and 512.");
            return;
        }
        Location center = player.getLocation().getBlock().getLocation();
        int matching = countAirReinforcements(center, radius);
        if (matching < 0) {
            player.sendMessage("§cCould not scan reinforcement records; check the server log.");
            return;
        }
        pendingActions.put(player.getUniqueId(), new PendingAction(
                PendingType.PURGE_AIR, center, radius,
                System.currentTimeMillis() + CONFIRMATION_LIFETIME_MILLIS));
        player.closeInventory();
        player.sendMessage("§ePurge " + matching + " orphaned reinforcement(s) in air within " + radius
                + " blocks? Type §a/radmin confirm §eor §c/radmin cancel§e.");
    }

    private static void confirm(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player) || args.length != 1) {
            sender.sendMessage("§cThere is no pending confirmation for this sender.");
            return;
        }
        PendingAction action = pendingActions.remove(player.getUniqueId());
        if (action == null || action.expiresAt() < System.currentTimeMillis()) {
            player.sendMessage("§cNo active confirmation. Start the admin action again.");
            return;
        }
        if (!player.hasPermission("reinforcement.admin")) {
            player.sendMessage("§cYou no longer have permission for that action.");
            return;
        }

        switch (action.type()) {
            case REMOVE_REINFORCEMENT -> performRemoval(player, action.location());
            case PURGE_AIR -> performAirPurge(player, action.location(), action.radius());
        }
    }

    private static void cancel(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player) || args.length != 1) {
            sender.sendMessage("§cThere is no pending confirmation for this sender.");
            return;
        }
        pendingActions.remove(player.getUniqueId());
        player.sendMessage("§ePending admin action cancelled.");
    }

    public static void clearPlayer(UUID playerId) {
        pendingActions.remove(playerId);
    }

    private static void performRemoval(CommandSender sender, Location location) {
        if (!AdminService.removeReinforcement(location, sender.getName())) {
            sender.sendMessage("§cNo reinforcement remains at that location.");
            return;
        }
        sender.sendMessage("§aReinforcement removed. The physical block was not changed.");
    }

    private static int countAirReinforcements(Location center, int radius) {
        return AdminService.countAirReinforcements(center, radius);
    }

    private static void performAirPurge(CommandSender sender, Location center, int radius) {
        int removed = AdminService.purgeAir(center, radius, sender.getName());
        if (removed < 0) {
            sender.sendMessage("§cCould not purge reinforcement records; check the server log.");
            return;
        }
        sender.sendMessage("§aPurged " + removed + " orphaned reinforcement(s). Blocks were not changed.");
    }

    private static String joinArgs(String[] args, int start) {
        if (args.length <= start) return "";
        return String.join(" ", java.util.Arrays.copyOfRange(args, start, args.length));
    }

    private static void sendUsage(CommandSender sender) {
        sender.sendMessage("§8--- §bReinforcement admin §8---");
        sender.sendMessage("§e/radmin §7- Open the admin group panel");
        sender.sendMessage("§e/radmin groups [search] §7- Search groups by name, ID, or owner");
        sender.sendMessage("§e/radmin group <name|ID:id> §7- Inspect group and login telemetry");
        sender.sendMessage("§e/radmin deletegroup <name|ID:id> §7- Delete group and its reinforcements");
        sender.sendMessage("§e/radmin cleargroup <name|ID:id> §7- Remove reinforcements but keep the group");
        sender.sendMessage("§e/radmin forcefields [search] §7- List forcefields");
        sender.sendMessage("§e/radmin removehere §7- Remove reinforcement under your crosshair");
        sender.sendMessage("§e/radmin remove <world> <x> <y> <z> §7- Remove by coordinates");
        sender.sendMessage("§e/radmin purgeair [radius] §7- Remove orphaned records after WorldEdit removal");
        sender.sendMessage("§eConfirm group deletions in the GUI; confirm other prompted actions with /radmin confirm.");
        sender.sendMessage("§eCancel prompted actions with /radmin cancel.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> actions = List.of("help", "groups", "group", "deletegroup", "cleargroup", "forcefields",
                    "removehere", "remove", "purgeair", "confirm", "cancel");
            String partial = args[0].toLowerCase();
            return actions.stream().filter(action -> action.startsWith(partial)).toList();
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("group")
                || args[0].equalsIgnoreCase("deletegroup")
                || args[0].equalsIgnoreCase("cleargroup"))) {
            String partial = args[1].toLowerCase();
            List<String> results = new ArrayList<>();
            for (Group group : GroupManager.getAllGroups()) {
                String name = group.getName();
                if (name.toLowerCase().startsWith(partial)) results.add(name);
                String id = "ID:" + group.getId();
                if (id.toLowerCase().startsWith(partial)) results.add(id);
            }
            return results;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("removehere")) return List.of("confirm");
        if (args.length == 2 && args[0].equalsIgnoreCase("purgeair")) return List.of("50", "100", "confirm");
        return List.of();
    }
}
