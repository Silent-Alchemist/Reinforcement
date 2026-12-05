package com.isilently.reinforcement.commands;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import com.isilently.reinforcement.entity.Group;
import com.isilently.reinforcement.utils.AdminService;
import com.isilently.reinforcement.utils.GroupManager;

public final class AdminGUI {
    private enum View {
        GROUP_LIST,
        GROUP_DETAIL,
        CLEAR_CONFIRMATION,
        DELETE_CONFIRMATION
    }

    private static final class MenuHolder implements InventoryHolder {
        private final View view;
        private final String query;
        private final int page;
        private final long groupId;
        private final List<Long> listedGroupIds = new ArrayList<>();
        private Inventory inventory;

        private MenuHolder(View view, String query, int page, long groupId) {
            this.view = view;
            this.query = query;
            this.page = page;
            this.groupId = groupId;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private AdminGUI() {}

    public static void openGroupList(Player player, String query, int requestedPage) {
        String normalizedQuery = query == null ? "" : query.trim();
        List<Group> groups = matchingGroups(normalizedQuery);
        int maxPage = Math.max(0, (groups.size() - 1) / 45);
        int page = Math.max(0, Math.min(requestedPage, maxPage));
        MenuHolder holder = new MenuHolder(View.GROUP_LIST, normalizedQuery, page, 0);
        Inventory inventory = createInventory(holder, 54, "Admin: Manage Groups - " + (page + 1));

        int start = page * 45;
        for (int slot = 0; slot < 45 && start + slot < groups.size(); slot++) {
            Group group = groups.get(start + slot);
            holder.listedGroupIds.add(group.getId());
            String ownerName = AdminService.getPlayerName(group.getOwner());
            inventory.setItem(slot, item(Material.WRITABLE_BOOK,
                    "§bID:" + group.getId() + " §f" + group.getName(),
                    "§7Owner: §f" + ownerName,
                    "§7Members: §f" + group.getMembers().size(),
                    "§7Reinforcements: §f" + AdminService.countGroupReinforcements(group),
                    "§7Forcefields: §f" + AdminService.countGroupForcefields(group),
                    "§eClick to inspect"));
        }

        if (page > 0) inventory.setItem(45, item(Material.ARROW, "§ePrevious page"));
        inventory.setItem(49, item(Material.PAPER,
                "§f" + groups.size() + " group(s)",
                "§7Search: " + (normalizedQuery.isEmpty() ? "all groups" : normalizedQuery),
                "§7Use /radmin groups <text> to search"));
        inventory.setItem(50, item(Material.BARRIER, "§cClose"));
        inventory.setItem(47, item(Material.DIAMOND_PICKAXE, "§eRemove targeted reinforcement",
                "§7Look at a reinforced block",
                "§7The physical block will remain."));
        inventory.setItem(51, item(Material.SPONGE, "§ePurge orphaned records",
                "§7Check air blocks within 50 blocks",
                "§7Useful after WorldEdit removals."));
        if (page < maxPage) inventory.setItem(53, item(Material.ARROW, "§eNext page"));
        player.openInventory(inventory);
    }

    public static void openGroupDetail(Player player, Group group, String query, int page) {
        MenuHolder holder = new MenuHolder(View.GROUP_DETAIL, query, page, group.getId());
        Inventory inventory = createInventory(holder, 54, "Admin: Manage Group " + group.getId());

        long ownerLastLogin = AdminService.getLastLogin(group.getOwner());
        long latestMemberLogin = 0;
        for (UUID memberId : group.getMembers().keySet()) {
            latestMemberLogin = Math.max(latestMemberLogin, AdminService.getLastLogin(memberId));
        }
        int reinforcements = AdminService.countGroupReinforcements(group);
        int forcefields = AdminService.countGroupForcefields(group);
        inventory.setItem(4, item(Material.BOOK,
                "§b" + group.getName(),
                "§7Group ID: §f" + group.getId(),
                "§7Primary owner: §f" + AdminService.getPlayerName(group.getOwner()),
                "§7Owner last login: §f" + AdminService.formatLastLogin(ownerLastLogin),
                "§7Most recent member login: §f" + AdminService.formatLastLogin(latestMemberLogin),
                "§7Group activity: §f" + AdminService.formatLastLogin(group.getLastActive()),
                "§7Members: §f" + group.getMembers().size(),
                "§7Reinforcements: §f" + reinforcements,
                "§7Forcefields: §f" + forcefields));

        List<Map.Entry<UUID, String>> members = new ArrayList<>(group.getMembers().entrySet());
        members.sort(Comparator.comparing(entry -> AdminService.getPlayerName(entry.getKey()),
                String.CASE_INSENSITIVE_ORDER));
        for (int slot = 0; slot < Math.min(36, members.size()); slot++) {
            Map.Entry<UUID, String> member = members.get(slot);
            long lastLogin = AdminService.getLastLogin(member.getKey());
            inventory.setItem(9 + slot, item(Material.PLAYER_HEAD,
                    "§e" + AdminService.getPlayerName(member.getKey()),
                    "§7Role: §f" + member.getValue(),
                    "§7Last login: §f" + AdminService.formatLastLogin(lastLogin)));
        }
        if (members.size() > 36) {
            inventory.setItem(44, item(Material.PAPER, "§e+" + (members.size() - 36) + " more member(s)"));
        }

        inventory.setItem(45, item(Material.ARROW, "§eBack to group search"));
        inventory.setItem(48, item(Material.IRON_PICKAXE, "§eClear group reinforcements",
                "§7Removes all reinforcement and forcefield records",
                "§7Keeps the group and physical blocks."));
        inventory.setItem(49, AdminService.isPersonalGroup(group)
                ? item(Material.BARRIER, "§cPersonal group protected",
                        "§7Personal groups cannot be deleted.")
                : item(Material.BARRIER, "§cDelete group",
                        "§7Also removes all group reinforcements",
                        "§7Physical blocks will remain."));
        inventory.setItem(53, item(Material.BARRIER, "§cClose"));
        player.openInventory(inventory);
    }

    public static void openDeleteConfirmation(Player player, Group group, String query, int page) {
        if (AdminService.isPersonalGroup(group)) return;
        MenuHolder holder = new MenuHolder(View.DELETE_CONFIRMATION, query, page, group.getId());
        Inventory inventory = createInventory(holder, 27, "Confirm Group Deletion");
        inventory.setItem(4, item(Material.BOOK,
                "§cDelete " + group.getName() + "?",
                "§7ID: " + group.getId(),
                "§7All associated reinforcement data is removed.",
                "§7The physical blocks will not be changed."));
        inventory.setItem(11, item(Material.LIME_DYE, "§aConfirm deletion"));
        inventory.setItem(15, item(Material.RED_DYE, "§cCancel"));
        player.openInventory(inventory);
    }

    public static void openClearConfirmation(Player player, Group group, String query, int page) {
        MenuHolder holder = new MenuHolder(View.CLEAR_CONFIRMATION, query, page, group.getId());
        Inventory inventory = createInventory(holder, 27, "Confirm Reinforcement Clear");
        inventory.setItem(4, item(Material.BOOK,
                "§eClear " + group.getName() + "?",
                "§7ID: " + group.getId(),
                "§7All group reinforcements and forcefields will be removed.",
                "§7The group and physical blocks will remain."));
        inventory.setItem(11, item(Material.LIME_DYE, "§aConfirm clear"));
        inventory.setItem(15, item(Material.RED_DYE, "§cCancel"));
        player.openInventory(inventory);
    }

    public static void sendGroupDetails(org.bukkit.command.CommandSender sender, Group group) {
        long ownerLastLogin = AdminService.getLastLogin(group.getOwner());
        long latestMemberLogin = 0;
        sender.sendMessage("§8--- §bReinforcement group §8---");
        sender.sendMessage("§7ID: §f" + group.getId() + " §7Name: §f" + group.getName());
        sender.sendMessage("§7Owner: §f" + AdminService.getPlayerName(group.getOwner())
                + " §7Last login: §f" + AdminService.formatLastLogin(ownerLastLogin));
        for (Map.Entry<UUID, String> member : group.getMembers().entrySet()) {
            long lastLogin = AdminService.getLastLogin(member.getKey());
            latestMemberLogin = Math.max(latestMemberLogin, lastLogin);
            sender.sendMessage("§7Member: §f" + AdminService.getPlayerName(member.getKey())
                    + " §7Role: §f" + member.getValue()
                    + " §7Last login: §f" + AdminService.formatLastLogin(lastLogin));
        }
        sender.sendMessage("§7Most recent member login: §f" + AdminService.formatLastLogin(latestMemberLogin));
        sender.sendMessage("§7Group activity: §f" + AdminService.formatLastLogin(group.getLastActive()));
        sender.sendMessage("§7Reinforcements: §f" + AdminService.countGroupReinforcements(group)
                + " §7Forcefields: §f" + AdminService.countGroupForcefields(group));
    }

    public static boolean handleInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof MenuHolder holder)) return false;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return true;
        if (!player.hasPermission("reinforcement.admin")) {
            player.closeInventory();
            player.sendMessage("§cYou no longer have permission to use the admin panel.");
            return true;
        }

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) return true;
        if (holder.view == View.GROUP_LIST) {
            if (slot == 45 && holder.page > 0) {
                openGroupList(player, holder.query, holder.page - 1);
            } else if (slot == 53) {
                openGroupList(player, holder.query, holder.page + 1);
            } else if (slot == 50) {
                player.closeInventory();
            } else if (slot == 47) {
                RadminCommand.promptRemoveHere(player);
            } else if (slot == 51) {
                RadminCommand.promptPurgeAir(player, 50);
            } else if (slot < holder.listedGroupIds.size()) {
                Group group = GroupManager.getGroupById(holder.listedGroupIds.get(slot));
                if (group != null) openGroupDetail(player, group, holder.query, holder.page);
            }
            return true;
        }

        Group group = GroupManager.getGroupById(holder.groupId);
        if (group == null) {
            player.closeInventory();
            player.sendMessage("§cThat group no longer exists.");
            return true;
        }

        if (holder.view == View.GROUP_DETAIL) {
            if (slot == 45) {
                openGroupList(player, holder.query, holder.page);
            } else if (slot == 48) {
                openClearConfirmation(player, group, holder.query, holder.page);
            } else if (slot == 49 && AdminService.isPersonalGroup(group)) {
                player.sendMessage("§cPersonal groups cannot be deleted. Clear their reinforcements instead.");
            } else if (slot == 49) {
                openDeleteConfirmation(player, group, holder.query, holder.page);
            } else if (slot == 53) {
                player.closeInventory();
            }
            return true;
        }

        if (slot == 11) {
            if (holder.view == View.CLEAR_CONFIRMATION) {
                int removed = AdminService.clearGroupReinforcements(group, player.getName());
                if (removed >= 0) {
                    player.closeInventory();
                    player.sendMessage("§aRemoved " + removed + " reinforcement record(s) from §f"
                            + group.getName() + "§a. The group and blocks remain.");
                } else {
                    player.sendMessage("§cCould not clear group reinforcements; check the server log.");
                }
            } else {
                if (AdminService.isPersonalGroup(group)) {
                    player.sendMessage("§cPersonal groups cannot be deleted.");
                } else if (AdminService.deleteGroup(group, player.getName())) {
                    player.closeInventory();
                    player.sendMessage("§aDeleted group §f" + group.getName()
                            + "§a and its reinforcement data. Blocks remain unchanged.");
                } else {
                    player.sendMessage("§cGroup deletion failed; check the server log.");
                }
            }
        } else if (slot == 15) {
            openGroupDetail(player, group, holder.query, holder.page);
        }
        return true;
    }

    public static boolean handleInventoryDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof MenuHolder)) return false;
        event.setCancelled(true);
        return true;
    }

    private static List<Group> matchingGroups(String query) {
        String normalizedQuery = query.toLowerCase();
        List<Group> matches = new ArrayList<>();
        for (Group group : GroupManager.getAllGroups()) {
            String ownerName = AdminService.getPlayerName(group.getOwner()).toLowerCase();
            if (normalizedQuery.isEmpty()
                    || group.getName().toLowerCase().contains(normalizedQuery)
                    || ownerName.contains(normalizedQuery)
                    || ("id:" + group.getId()).contains(normalizedQuery)
                    || Long.toString(group.getId()).contains(normalizedQuery)) {
                matches.add(group);
            }
        }
        matches.sort(Comparator.comparingLong(Group::getId));
        return matches;
    }

    private static Inventory createInventory(MenuHolder holder, int size, String title) {
        Inventory inventory = Bukkit.createInventory(holder, size, title);
        holder.inventory = inventory;
        return inventory;
    }

    private static ItemStack item(Material material, String name, String... lore) {
        return GroupGUI.createItem(material, name, lore);
    }
}
