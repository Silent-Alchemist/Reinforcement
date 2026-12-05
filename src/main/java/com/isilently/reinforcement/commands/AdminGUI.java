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
        MEMBER_EDITOR,
        OWNER_TRANSFER_CONFIRMATION,
        MEMBER_REMOVE_CONFIRMATION,
        CLEAR_CONFIRMATION,
        DELETE_CONFIRMATION
    }

    private static final class MenuHolder implements InventoryHolder {
        private final View view;
        private final String query;
        private final int page;
        private final int memberPage;
        private final long groupId;
        private final UUID memberId;
        private final List<Long> listedGroupIds = new ArrayList<>();
        private final List<UUID> listedMemberIds = new ArrayList<>();
        private Inventory inventory;

        private MenuHolder(View view, String query, int page, long groupId) {
            this(view, query, page, 0, groupId, null);
        }

        private MenuHolder(View view, String query, int page, int memberPage, long groupId, UUID memberId) {
            this.view = view;
            this.query = query;
            this.page = page;
            this.memberPage = memberPage;
            this.groupId = groupId;
            this.memberId = memberId;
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
        openGroupDetail(player, group, query, page, 0);
    }

    public static void openGroupDetail(Player player, Group group, String query, int page, int requestedMemberPage) {
        List<Map.Entry<UUID, String>> members = new ArrayList<>(group.getMembers().entrySet());
        members.sort(Comparator.comparing(entry -> AdminService.getPlayerName(entry.getKey()),
                String.CASE_INSENSITIVE_ORDER));
        int maxMemberPage = Math.max(0, (members.size() - 1) / 35);
        int memberPage = Math.max(0, Math.min(requestedMemberPage, maxMemberPage));
        MenuHolder holder = new MenuHolder(View.GROUP_DETAIL, query, page, memberPage, group.getId(), null);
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

        int memberStart = memberPage * 35;
        int memberEnd = Math.min(memberStart + 35, members.size());
        for (int index = memberStart; index < memberEnd; index++) {
            Map.Entry<UUID, String> member = members.get(index);
            holder.listedMemberIds.add(member.getKey());
            long lastLogin = AdminService.getLastLogin(member.getKey());
            inventory.setItem(9 + index - memberStart, item(Material.PLAYER_HEAD,
                    "§e" + AdminService.getPlayerName(member.getKey()),
                    "§7Role: §f" + member.getValue(),
                    "§7Last login: §f" + AdminService.formatLastLogin(lastLogin),
                    "§eClick to manage member"));
        }
        inventory.setItem(44, item(Material.PAPER,
                "§fMember page " + (memberPage + 1) + "/" + (maxMemberPage + 1),
                "§7" + members.size() + " group member(s)"));

        inventory.setItem(45, item(Material.ARROW, "§eBack to group search"));
        if (memberPage > 0) inventory.setItem(46, item(Material.ARROW, "§ePrevious member page"));
        inventory.setItem(47, item(Material.EMERALD, "§aInvite online player",
                "§7The player must accept the invitation."));
        inventory.setItem(48, item(Material.IRON_PICKAXE, "§eClear group reinforcements",
                "§7Removes all reinforcement and forcefield records",
                "§7Keeps the group and physical blocks."));
        inventory.setItem(49, AdminService.isPersonalGroup(group)
                ? item(Material.BARRIER, "§cPersonal group protected",
                        "§7Personal groups cannot be deleted.")
                : item(Material.BARRIER, "§cDelete group",
                        "§7Also removes all group reinforcements",
                        "§7Physical blocks will remain."));
        if (memberPage < maxMemberPage) inventory.setItem(50, item(Material.ARROW, "§eNext member page"));
        inventory.setItem(53, item(Material.BARRIER, "§cClose"));
        player.openInventory(inventory);
    }

    private static void openMemberEditor(Player player, Group group, UUID memberId, String query,
            int groupPage, int memberPage) {
        String memberName = AdminService.getPlayerName(memberId);
        String role = group.getMembers().get(memberId);
        if (role == null) return;
        boolean primaryOwner = group.getOwner().equals(memberId);
        Player onlineMember = Bukkit.getPlayer(memberId);
        MenuHolder holder = new MenuHolder(
                View.MEMBER_EDITOR, query, groupPage, memberPage, group.getId(), memberId);
        Inventory inventory = createInventory(holder, 27, "Admin: Edit Group Member");
        inventory.setItem(4, item(Material.PLAYER_HEAD,
                "§e" + memberName,
                "§7Role: §f" + (primaryOwner ? "PRIMARY OWNER" : role),
                "§7Status: §f" + (onlineMember == null ? "Offline" : "Online"),
                "§7Last login: §f" + AdminService.formatLastLogin(AdminService.getLastLogin(memberId))));

        String[] roles = {"OWNER", "ADMIN", "MOD", "MEMBER"};
        int[] roleSlots = {10, 12, 14, 16};
        for (int index = 0; index < roles.length; index++) {
            String candidateRole = roles[index];
            boolean selected = candidateRole.equalsIgnoreCase(role);
            inventory.setItem(roleSlots[index], item(
                    primaryOwner ? Material.BARRIER : selected ? Material.LIME_DYE : Material.RED_DYE,
                    primaryOwner ? "§cPrimary owner" : "§eSet role: " + candidateRole,
                    primaryOwner ? "§7Transfer primary ownership first."
                            : selected ? "§aCurrent role" : "§7Click to assign this role."));
        }

        inventory.setItem(20, primaryOwner
                ? item(Material.BARRIER, "§cAlready primary owner")
                : item(Material.GOLD_INGOT, "§eTransfer primary ownership",
                        "§7The current primary owner becomes an Admin."));
        inventory.setItem(22, primaryOwner
                ? item(Material.BARRIER, "§cCannot remove primary owner",
                        "§7Transfer ownership before removing them.")
                : item(Material.RED_DYE, "§cRemove from group",
                        "§7Works for online and offline members."));
        inventory.setItem(26, item(Material.ARROW, "§eBack to group"));
        player.openInventory(inventory);
    }

    private static void openOwnerTransferConfirmation(Player player, Group group, UUID memberId,
            String query, int groupPage, int memberPage) {
        MenuHolder holder = new MenuHolder(
                View.OWNER_TRANSFER_CONFIRMATION, query, groupPage, memberPage, group.getId(), memberId);
        Inventory inventory = createInventory(holder, 27, "Confirm Primary Owner Change");
        inventory.setItem(4, item(Material.BOOK,
                "§eTransfer primary ownership?",
                "§7New owner: §f" + AdminService.getPlayerName(memberId),
                "§7The current primary owner will become an Admin."));
        inventory.setItem(11, item(Material.LIME_DYE, "§aConfirm transfer"));
        inventory.setItem(15, item(Material.RED_DYE, "§cCancel"));
        player.openInventory(inventory);
    }

    private static void openMemberRemovalConfirmation(Player player, Group group, UUID memberId,
            String query, int groupPage, int memberPage) {
        MenuHolder holder = new MenuHolder(
                View.MEMBER_REMOVE_CONFIRMATION, query, groupPage, memberPage, group.getId(), memberId);
        Inventory inventory = createInventory(holder, 27, "Confirm Member Removal");
        inventory.setItem(4, item(Material.BOOK,
                "§cRemove " + AdminService.getPlayerName(memberId) + "?",
                "§7This also works if the member is offline."));
        inventory.setItem(11, item(Material.LIME_DYE, "§aConfirm removal"));
        inventory.setItem(15, item(Material.RED_DYE, "§cCancel"));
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

        if (holder.view == View.MEMBER_EDITOR) {
            UUID memberId = holder.memberId;
            if (memberId == null || !group.getMembers().containsKey(memberId)) {
                player.sendMessage("§cThat member is no longer in the group.");
                openGroupDetail(player, group, holder.query, holder.page, holder.memberPage);
                return true;
            }
            if (slot == 26) {
                openGroupDetail(player, group, holder.query, holder.page, holder.memberPage);
                return true;
            }

            String newRole = switch (slot) {
                case 10 -> "OWNER";
                case 12 -> "ADMIN";
                case 14 -> "MOD";
                case 16 -> "MEMBER";
                default -> null;
            };
            if (newRole != null) {
                if (AdminService.setMemberRole(group, memberId, newRole, player.getName())) {
                    player.sendMessage("§aUpdated " + AdminService.getPlayerName(memberId)
                            + "'s group role to " + newRole + ".");
                    openMemberEditor(player, group, memberId, holder.query, holder.page, holder.memberPage);
                } else {
                    player.sendMessage("§cCould not change that member's role. The primary owner cannot be edited here.");
                }
            } else if (slot == 20 && !group.getOwner().equals(memberId)) {
                openOwnerTransferConfirmation(
                        player, group, memberId, holder.query, holder.page, holder.memberPage);
            } else if (slot == 22 && !group.getOwner().equals(memberId)) {
                openMemberRemovalConfirmation(
                        player, group, memberId, holder.query, holder.page, holder.memberPage);
            }
            return true;
        }

        if (holder.view == View.OWNER_TRANSFER_CONFIRMATION) {
            if (slot == 11) {
                UUID memberId = holder.memberId;
                if (memberId != null
                        && AdminService.transferPrimaryOwner(group, memberId, player.getName())) {
                    player.sendMessage("§aPrimary ownership transferred to "
                            + AdminService.getPlayerName(memberId) + ".");
                    openGroupDetail(player, group, holder.query, holder.page, holder.memberPage);
                } else {
                    player.sendMessage("§cCould not transfer ownership. Check membership and personal-group naming conflicts.");
                }
            } else if (slot == 15 && holder.memberId != null) {
                openMemberEditor(player, group, holder.memberId,
                        holder.query, holder.page, holder.memberPage);
            }
            return true;
        }

        if (holder.view == View.MEMBER_REMOVE_CONFIRMATION) {
            UUID memberId = holder.memberId;
            if (slot == 11 && memberId != null) {
                if (AdminService.removeGroupMember(group, memberId, player.getName())) {
                    String memberName = AdminService.getPlayerName(memberId);
                    Player onlineMember = Bukkit.getPlayer(memberId);
                    if (onlineMember != null) {
                        onlineMember.sendMessage("§cYou were removed from reinforcement group '"
                                + group.getName() + "'.");
                    }
                    player.sendMessage("§aRemoved " + memberName + " from " + group.getName() + ".");
                    openGroupDetail(player, group, holder.query, holder.page, holder.memberPage);
                } else {
                    player.sendMessage("§cCould not remove that member. The primary owner must be transferred first.");
                }
            } else if (slot == 15) {
                openMemberEditor(player, group, memberId, holder.query, holder.page, holder.memberPage);
            }
            return true;
        }

        if (holder.view == View.GROUP_DETAIL) {
            if (slot == 45) {
                openGroupList(player, holder.query, holder.page);
            } else if (slot == 46 && holder.memberPage > 0) {
                openGroupDetail(player, group, holder.query, holder.page, holder.memberPage - 1);
            } else if (slot == 47) {
                player.closeInventory();
                com.isilently.reinforcement.Events.pendingGroupAdd.put(player.getUniqueId(), group.getName());
                player.sendMessage("§aType the online player's exact name to invite them to "
                        + group.getName() + ":");
            } else if (slot == 48) {
                openClearConfirmation(player, group, holder.query, holder.page);
            } else if (slot == 49 && AdminService.isPersonalGroup(group)) {
                player.sendMessage("§cPersonal groups cannot be deleted. Clear their reinforcements instead.");
            } else if (slot == 49) {
                openDeleteConfirmation(player, group, holder.query, holder.page);
            } else if (slot == 50) {
                openGroupDetail(player, group, holder.query, holder.page, holder.memberPage + 1);
            } else if (slot == 53) {
                player.closeInventory();
            } else if (slot >= 9 && slot <= 43) {
                int memberIndex = slot - 9;
                if (memberIndex < holder.listedMemberIds.size()) {
                    openMemberEditor(player, group, holder.listedMemberIds.get(memberIndex),
                            holder.query, holder.page, holder.memberPage);
                }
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
            openGroupDetail(player, group, holder.query, holder.page, holder.memberPage);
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
