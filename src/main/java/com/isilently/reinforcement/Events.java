package com.isilently.reinforcement;

import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Particle.DustOptions;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import com.isilently.reinforcement.commands.ReCommand;
import com.isilently.reinforcement.commands.RaCommand;
import com.isilently.reinforcement.commands.RvCommand;
import com.isilently.reinforcement.entity.Group;
import com.isilently.reinforcement.entity.ReinforcedBlock;
import com.isilently.reinforcement.utils.ConfigurationYaml;
import com.isilently.reinforcement.utils.ForcefieldConfig;
import com.isilently.reinforcement.utils.PlayerSettings;
import com.isilently.reinforcement.utils.Utils;

public class Events implements Listener {
    private static final long INVITE_WINDOW_MILLIS = 60_000L;
    private static final long INVITE_EXPIRY_MILLIS = 10 * 60_000L;
    private static final int MAX_INVITES_PER_WINDOW = 10;
    private static final Map<UUID, Set<ReinforcedBlock>> visibleBlocksByPlayer = new java.util.HashMap<>();
    private static final Map<UUID, java.util.ArrayDeque<Long>> inviteSendTimes = new java.util.HashMap<>();
    private static final Map<UUID, Long> pendingInviteExpiries = new java.util.HashMap<>();

    public static final java.util.Map<java.util.UUID, String> headTextureCache = new java.util.HashMap<>();

    public static final java.util.Map<java.util.UUID, String> editingPlayerGroup = new java.util.HashMap<>();
    public static final java.util.Map<java.util.UUID, java.util.UUID> editingPlayerTarget = new java.util.HashMap<>();

    public static final java.util.Map<java.util.UUID, String> pendingGroupAdd = new java.util.HashMap<>();
    public static final java.util.Map<java.util.UUID, String> pendingGroupRemove = new java.util.HashMap<>();
    public static final java.util.Map<java.util.UUID, String> pendingGroupLink = new java.util.HashMap<>();
    public static final java.util.Map<java.util.UUID, String> pendingInvites = new java.util.HashMap<>();
    public static final java.util.Map<java.util.UUID, String> pendingGroupSettings = new java.util.HashMap<>();

    public static final java.util.Map<java.util.UUID, Long> forcefieldCooldown = new java.util.HashMap<>();

    public static boolean sendGroupInvite(Player inviter, Player target, Group group) {
        UUID inviterId = inviter.getUniqueId();
        UUID targetId = target.getUniqueId();
        boolean isServerAdmin = inviter.hasPermission("reinforcement.admin");
        if (!isServerAdmin && group.getRoleWeight(inviterId) < 3) {
            inviter.sendMessage("§cYou must be an Admin or higher in that group to invite members.");
            return false;
        }
        if (group.getMembers().containsKey(targetId)) {
            inviter.sendMessage("§cThat player is already a member of the group.");
            return false;
        }

        String existingInvite = getPendingInvite(targetId);
        if (existingInvite != null) {
            inviter.sendMessage("§cThat player already has a pending reinforcement group invite.");
            return false;
        }

        long now = System.currentTimeMillis();
        java.util.ArrayDeque<Long> sentTimes = inviteSendTimes.computeIfAbsent(
                inviterId, ignored -> new java.util.ArrayDeque<>());
        while (!sentTimes.isEmpty() && now - sentTimes.peekFirst() >= INVITE_WINDOW_MILLIS) {
            sentTimes.removeFirst();
        }
        if (!isServerAdmin && sentTimes.size() >= MAX_INVITES_PER_WINDOW) {
            long waitMillis = INVITE_WINDOW_MILLIS - (now - sentTimes.peekFirst());
            long waitSeconds = Math.max(1, (waitMillis + 999) / 1000);
            inviter.sendMessage("§cInvite limit reached. You can send up to " + MAX_INVITES_PER_WINDOW
                    + " invites per minute. Try again in " + waitSeconds + " seconds.");
            return false;
        }

        if (!isServerAdmin) sentTimes.addLast(now);
        pendingInvites.put(targetId, group.getName());
        pendingInviteExpiries.put(targetId, now + INVITE_EXPIRY_MILLIS);
        inviter.sendMessage("§aInvite sent to " + target.getName() + ".");
        target.sendMessage("§8[§bReinforcement§8] §eYou have been invited to join group §b"
                + group.getName() + "§e!");
        target.sendMessage("§7Type §a/rgroup join " + group.getName()
                + " §7to accept, or §c/rgroup deny " + group.getName() + " §7to decline.");
        return true;
    }

    private static String getPendingInvite(UUID playerId) {
        String groupName = pendingInvites.get(playerId);
        Long expiresAt = pendingInviteExpiries.get(playerId);
        if (groupName != null && expiresAt != null && expiresAt > System.currentTimeMillis()) {
            return groupName;
        }
        pendingInvites.remove(playerId);
        pendingInviteExpiries.remove(playerId);
        return null;
    }

    private static void clearPendingInvite(UUID playerId) {
        pendingInvites.remove(playerId);
        pendingInviteExpiries.remove(playerId);
    }

    @EventHandler
    public static void onClick(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        ReinforcedBlock reinforcedAtTarget = null;
        
        if (event.getClickedBlock() != null) {
            reinforcedAtTarget = ReinforcedBlock.getAtLocation(event.getClickedBlock().getLocation());
        }

        // --- Link Mode Check ---
        if (pendingGroupLink.containsKey(player.getUniqueId()) && reinforcedAtTarget != null && event.getAction() == Action.LEFT_CLICK_BLOCK) {
            event.setCancelled(true);
            if (!reinforcedAtTarget.getOwner().equals(player.getUniqueId())) {
                player.sendMessage("§cYou can only link blocks that you own.");
                return;
            } 
            
            // Use .get() so it doesn't turn off automatically
            String targetGroup = pendingGroupLink.get(player.getUniqueId());
            Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(targetGroup);
            if (group == null || group.getRoleWeight(player.getUniqueId()) < 4) {
                pendingGroupLink.remove(player.getUniqueId());
                player.sendMessage("§cYou no longer have permission to link blocks to that group.");
                return;
            }
            
            // Prevent self-transfer loop
            if (reinforcedAtTarget.getGroupName().equalsIgnoreCase(targetGroup)) {
                player.sendMessage("§cThis block is already linked to '" + targetGroup + "'.");
                return;
            }
            
            reinforcedAtTarget.setGroupName(targetGroup);
            reinforcedAtTarget.displayNearest(player.getLocation(), player, true);
            
            // Force save to prevent data loss
            org.bukkit.plugin.java.JavaPlugin.getPlugin(com.isilently.reinforcement.ReinforcementPlugin.class).getSqlBridge().saveBlock(reinforcedAtTarget);
            player.sendMessage("§aSuccessfully linked block to group '" + targetGroup + "'.");
            return;
        }

        // --- Stick Inspector (Replaces /ri) ---
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK || event.getAction() == Action.LEFT_CLICK_BLOCK) {
            if (player.getInventory().getItemInMainHand().getType() == Material.STICK && reinforcedAtTarget != null) {
                sendReinforcementInfo(player, reinforcedAtTarget);
                
                // FIX: If they have /rv turned on, do NOT let the stick inspector hide the hologram!
                boolean hasRvOn = RvCommand.getToggledPlayers().contains(player.getUniqueId());
                reinforcedAtTarget.displayNearest(player.getLocation(), player, !hasRvOn);
                
                if (reinforcedAtTarget.isLodestone() && ForcefieldConfig.isEnabled()) {
                    reinforcedAtTarget.drawOutline(player);
                }
                event.setCancelled(true);
                return;
            }
        }

        if (event.getAction() != Action.LEFT_CLICK_BLOCK) return;

        // --- Reinforcement Mode Check ---
        if (!ReCommand.getToggledPlayers().containsKey(player.getUniqueId())) {
            if (player.getGameMode() == GameMode.CREATIVE && reinforcedAtTarget != null)
                reinforcedAtTarget.destroyBlock(false);
            return;
        }

        PlayerInventory inventory = player.getInventory();
        Material hand = inventory.getItemInMainHand().getType();
        Block block = event.getClickedBlock();
        ReinforceMaterial reinforceMaterial = canReinforceWithMaterial(hand);

        if (reinforceMaterial == null) return;

        // NEW: Forcefield interception against enemies trying to reinforce blocks
        ReinforcedBlock lodestone = getProtectingLodestone(block.getLocation(), player.getUniqueId());
        if (lodestone != null) {
            event.setCancelled(true);
            enforceForcefield(lodestone, player, true, "A forcefield prevents you from reinforcing here!");
            return;
        }

        // Fetch the active group from /re command (defaults to "" for personal)
        String activeGroup = ReCommand.getToggledPlayers().get(player.getUniqueId());
        if (activeGroup == null) activeGroup = "";

        if (reinforcedAtTarget != null) {
            event.setCancelled(true); // Always cancel the block place if it's already reinforced!

            // 1. Enforce Role Hierarchy for repairing (Must be at least MEMBER)
            if (!reinforcedAtTarget.canAccess(player.getUniqueId(), "MEMBER")) {
                player.sendMessage("§cYou do not have permission to repair this group's blocks.");
                return;
            }

            // 2. Prevent wrong materials
            if (!reinforceMaterial.getMaterial().equals(reinforcedAtTarget.getMaterialUsed().getMaterial())) {
                String correctMat = reinforcedAtTarget.getMaterialUsed().getMaterial().toString().replace("_", " ");
                player.sendMessage("§cIncorrect material! This is reinforced with §e" + correctMat + "§c.");
                return;
            }

            // 3. Check max HP limit
            int totalExpectedHP = reinforcedAtTarget.getBreaksLeft() + reinforcedAtTarget.getPendingHP();
            if (totalExpectedHP >= reinforceMaterial.getMaxAllowedBreaks()) {
                player.sendMessage("§cThis block is already fully reinforced (or maturing to max)!");
                return;
            }

            // 4. Perform the repair and STOP the code from overwriting ownership
            reinforcedAtTarget.reinforceBlock(reinforceMaterial.getBreaksPerReinforce());
            Utils.removeFromHand(inventory, hand, 1);
            return; 
        }

        if (!activeGroup.isEmpty()) {
            Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(activeGroup);
            if (group == null || group.getRoleWeight(player.getUniqueId()) == 0) {
                ReCommand.getToggledPlayers().remove(player.getUniqueId());
                player.sendMessage("§cYou are no longer a member of that group; reinforcement mode was disabled.");
                return;
            }
            if (!group.hasPermission(player.getUniqueId(), Group.Permission.REPAIR)) {
                player.sendMessage("§cYou do not have permission to add reinforcements to this group.");
                return;
            }
        }

        String materialName = event.getClickedBlock().getType().toString();
        if (!getReinforceable(materialName)) return;
        if (block.getType().hasGravity() || materialName.contains("PISTON") || materialName.contains("SLIME") || materialName.contains("HONEY")) {
            player.sendMessage("§cThis block type cannot be reinforced.");
            return;
        }

        Utils.removeFromHand(inventory, hand, 1);

        DustOptions particle = new DustOptions(Color.GRAY, 0.5f);
        for (int j = 0; j < Utils.random.nextInt(10) + 30; j++) { 
            Location location = block.getLocation().clone();
            location.add(Utils.random.nextDouble() * 2f - 0.5f, Utils.random.nextDouble() * 2f - 0.5f, Utils.random.nextDouble() * 2f - 0.5f);
            player.getWorld().spawnParticle(Particle.DUST, location, 5, particle);
        }

        boolean isForcefieldBlock = ForcefieldConfig.matches(block.getType(), reinforceMaterial);
        if (isForcefieldBlock) {
            for (ReinforcedBlock rb : ReinforcedBlock.BlockList.values()) {
                if (rb.isLodestone() && rb.getLocation().getWorld().equals(block.getWorld())) {
                    if (Math.abs(rb.getLocation().getBlockX() - block.getX()) <= 100 && Math.abs(rb.getLocation().getBlockZ() - block.getZ()) <= 100) {
                        player.sendMessage("§cCannot reinforce: Too close to an existing Lodestone forcefield.");
                        event.setCancelled(true);
                        return;
                    }
                }
            }
        }

        // FIX: Use .create() so the block actually saves to the map!
        ReinforcedBlock reinforced = reinforcedAtTarget != null ? reinforcedAtTarget
                : ReinforcedBlock.create(block.getLocation(), 0, reinforceMaterial, player.getUniqueId());
        
        if (reinforced == null) return;

        if (!activeGroup.isEmpty()) {
            reinforced.setGroupName(activeGroup);
        }
        if (isForcefieldBlock) reinforced.setLodestone(true);

        reinforced.reinforceBlock(reinforceMaterial.getBreaksPerReinforce());
        reinforced.displayNearestDetailed(player.getLocation(), player, true);
        event.setCancelled(true);
    }

    private static void sendReinforcementInfo(Player player, ReinforcedBlock rb) {
        rb.checkDecay();
        rb.processMaturation();

        player.sendMessage("§8[§bReinforcement Info§8]");
        
        // Group format: @PlayerName for personal
        String groupDisplay = rb.getGroupName();
        if (groupDisplay == null || groupDisplay.isEmpty()) {
            String pName = org.bukkit.Bukkit.getOfflinePlayer(rb.getOwner()).getName();
            groupDisplay = "@" + (pName != null ? pName : "Unknown");
        }
        player.sendMessage("§7Group: §f" + groupDisplay);
        
        // Tier format
        String matName = rb.getMaterialUsed().getMaterial().toString().replace("_", " ");
        player.sendMessage("§7Reinforcement Tier: §f" + matName);
        
        // State format
        String state = "§aReinforced";
        if (rb.isDecaying()) state = "§cDecaying (Vulnerable)";
        else if (!rb.isMatured()) state = "§eMaturing";
        player.sendMessage("§7State: " + state);
        
        // Health format: 8 / 10 (80%) (+5 pending)
        int current = rb.getBreaksLeft();
        int max = rb.getMaterialUsed().getMaxAllowedBreaks();
        int pending = rb.getPendingHP();
        int percent = max > 0 ? (current * 100) / max : 0;
        
        String hpString = "§f" + current + " / " + max + " §7(" + percent + "%)";
        if (pending > 0) {
            hpString += " §e(+" + pending + " pending)";
        }
        player.sendMessage("§7Health: " + hpString);
        
        if (!rb.isMatured()) {
            long millisLeft = rb.getMaturationReadyTime() - System.currentTimeMillis();
            long minsLeft = Math.max(1, millisLeft / 60000L);
            player.sendMessage("§7Time until mature: §f~" + minsLeft + " minute(s)");
        }
    }
    
    public static boolean getReinforceable(String materialName) {
        for (Object entry : ConfigurationYaml.getList("reinforcement_not_reinforceable")) {
            if (entry instanceof String value && materialName.contains(value) && !materialName.contains("BLOCK"))
                return false;
        }
        return true;
    }

    public static ReinforceMaterial canReinforceWithMaterial(Material material) {
        for (ReinforceMaterial reinforceMaterial : ReinforceMaterial.entries) {
            if (material.equals(reinforceMaterial.getMaterial())) {
                return reinforceMaterial;
            }
        }
        return null;
    }

    public static ReinforcedBlock getProtectingLodestone(Location loc, java.util.UUID playerUUID) {
        if (!ForcefieldConfig.isEnabled()) return null;
        for (ReinforcedBlock rb : new HashSet<>(ReinforcedBlock.BlockList.values())) {
            if (!rb.isLodestone()) continue;
            Location lodestoneLocation = rb.getLocation();
            if (lodestoneLocation == null || !lodestoneLocation.getWorld().equals(loc.getWorld())
                    || Math.abs(lodestoneLocation.getBlockX() - loc.getBlockX()) > 50
                    || Math.abs(lodestoneLocation.getBlockZ() - loc.getBlockZ()) > 50) {
                continue;
            }

            rb.processForcefieldUpkeep();
            if (rb.getLocation() != null && !rb.canAccess(playerUUID)) {
                return rb;
            }
        }
        return null;
    }

    public static ReinforcedBlock getLodestoneAt(Location loc) {
        if (!ForcefieldConfig.isEnabled()) return null;
        for (ReinforcedBlock rb : new HashSet<>(ReinforcedBlock.BlockList.values())) {
            if (!rb.isLodestone()) continue;
            Location lodestoneLocation = rb.getLocation();
            if (lodestoneLocation == null || !lodestoneLocation.getWorld().equals(loc.getWorld())
                    || Math.abs(lodestoneLocation.getBlockX() - loc.getBlockX()) > 50
                    || Math.abs(lodestoneLocation.getBlockZ() - loc.getBlockZ()) > 50) {
                continue;
            }

            rb.processForcefieldUpkeep();
            if (rb.getLocation() != null) return rb;
        }
        return null;
    }

    public static boolean isProtectedFoliage(Material mat) {
        if (!mat.isBlock() || mat.isAir()) {
            return false;
        }
        
        // Use Bukkit's internal tags for perfect accuracy on flowers/crops
        if (org.bukkit.Tag.FLOWERS.isTagged(mat) || org.bukkit.Tag.CROPS.isTagged(mat)) {
            return true;
        }

        String name = mat.name();
        return name.contains("GRASS") || name.contains("FERN") || name.contains("TALL") || 
               name.contains("LEAVES") || name.contains("MUSHROOM") || name.contains("VINE") || 
               name.contains("SAPLING") || name.contains("ROOTS") || name.contains("FUNGUS") || 
               name.contains("SNOW") || name.contains("LILY") || name.contains("BAMBOO") || 
               name.contains("BUSH") || name.contains("CANE") || name.contains("KELP") || 
               name.contains("SPROUT") || name.contains("DRIPLEAF") || name.contains("MOSS") || 
               name.contains("PETALS") || name.equals("NETHER_WART") || name.equals("CACTUS");
    }

    public static void enforceForcefield(ReinforcedBlock lodestone, Player player, boolean deductHP, String message) {
        lodestone.drawTracer(player);
        lodestone.drawOutline(player);
        
        if (deductHP) {
            long now = System.currentTimeMillis();
            long last = forcefieldCooldown.getOrDefault(player.getUniqueId(), 0L);
            
            // Rate Limit: 500ms cooldown (Max 2 HP deducted per second per player)
            if (now - last > 500) {
                // Pass null for the viewer so the lodestone doesn't pop up a hologram through walls 50 blocks away
                lodestone.damageBlock(lodestone.getLocation(), null, 1); 
                forcefieldCooldown.put(player.getUniqueId(), now);
            }
        }
        
        if (message != null && !message.isEmpty()) {
            player.sendActionBar(net.kyori.adventure.text.Component.text(message, net.kyori.adventure.text.format.NamedTextColor.RED));
        }
    }

    @EventHandler
    public static void playerMove(PlayerMoveEvent event) {
        refreshRvForPlayer(event.getPlayer());
    }

    @EventHandler
    public static void onPlayerItemHeld(PlayerItemHeldEvent event) {
        scheduleRvRefresh(event.getPlayer());
    }

    @EventHandler
    public static void onPlayerSwapHandItems(PlayerSwapHandItemsEvent event) {
        scheduleRvRefresh(event.getPlayer());
    }

    @EventHandler
    public static void onPlayerDropItem(org.bukkit.event.player.PlayerDropItemEvent event) {
        scheduleRvRefresh(event.getPlayer());
    }

    @EventHandler
    public static void onPlayerPickupItem(org.bukkit.event.entity.EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player) {
            scheduleRvRefresh(player);
        }
    }

    @EventHandler
    public static void onInventoryClose(org.bukkit.event.inventory.InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player) {
            scheduleRvRefresh(player);
        }
    }

    private static void scheduleRvRefresh(Player player) {
        if (!RvCommand.getToggledPlayers().contains(player.getUniqueId())) return;
        org.bukkit.plugin.java.JavaPlugin.getPlugin(ReinforcementPlugin.class).getServer().getScheduler()
                .runTask(org.bukkit.plugin.java.JavaPlugin.getPlugin(ReinforcementPlugin.class), () -> {
                    if (player.isOnline()) refreshRvForPlayer(player);
                });
    }

    public static void refreshRvForPlayer(Player player) {
        UUID playerId = player.getUniqueId();
        if (!RvCommand.getToggledPlayers().contains(playerId)) {
            hideRvForPlayer(player, true);
            return;
        }

        PlayerSettings settings = org.bukkit.plugin.java.JavaPlugin.getPlugin(ReinforcementPlugin.class)
                .getSqlBridge().getPlayerSettings(playerId);
        ReinforceMaterial heldTier = settings.filterByHeldTier()
                ? ReinforceMaterial.getFromMaterial(player.getInventory().getItemInMainHand().getType())
                : null;
        Set<ReinforcedBlock> currentlyVisible = new HashSet<>();
        Utils.getNearbyBlocks(player.getLocation(), 5).forEach(b -> {
            org.bukkit.util.RayTraceResult sight = player.getWorld().rayTraceBlocks(player.getEyeLocation(), b.getLocation().toVector().subtract(player.getEyeLocation().toVector()), 6);
            
            if (sight != null && sight.getHitBlock() != null && sight.getHitBlock().equals(b)) {
                ReinforcedBlock reinforced = ReinforcedBlock.getAtLocation(b.getLocation());
                if (reinforced != null) {
                    if (settings.filterByHeldTier()
                            && (heldTier == null
                                    || reinforced.getMaterialUsed().getMaterial() != heldTier.getMaterial())) {
                        return;
                    }
                    if (settings.groupFilterId() != 0) {
                        Group blockGroup = com.isilently.reinforcement.utils.GroupManager
                                .getGroup(reinforced.getGroupName());
                        if (blockGroup == null || blockGroup.getId() != settings.groupFilterId()) {
                            return;
                        }
                    }
                    reinforced.displayNearest(player.getLocation(), player, false);
                    currentlyVisible.add(reinforced);
                }
            }
        });

        Set<ReinforcedBlock> previouslyVisible =
                visibleBlocksByPlayer.put(playerId, currentlyVisible);
        if (previouslyVisible != null) {
            for (ReinforcedBlock reinforced : previouslyVisible) {
                if (!currentlyVisible.contains(reinforced)) {
                    reinforced.getHologram().hideHologramDelayed(player);
                }
            }
        }
    }

    public static void hideRvForPlayer(Player player, boolean delayed) {
        Set<ReinforcedBlock> previouslyVisible = visibleBlocksByPlayer.remove(player.getUniqueId());
        if (previouslyVisible == null) return;
        for (ReinforcedBlock reinforced : previouslyVisible) {
            if (delayed) {
                reinforced.getHologram().hideHologramDelayed(player);
            } else {
                reinforced.getHologram().hideHologram(player);
            }
        }
    }

    @EventHandler
    public static void blockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();

        // Forcefield interception
        ReinforcedBlock lodestone = getProtectingLodestone(event.getBlock().getLocation(), player.getUniqueId());
        if (lodestone != null) {
            event.setCancelled(true);
            // NEW: Use the upgraded foliage check
            boolean isFoliage = isProtectedFoliage(event.getBlock().getType());
            // If it IS foliage, deductHP is false!
            enforceForcefield(lodestone, player, !isFoliage, "A forcefield deflected your attack!");
            return;
        }

        ReinforcedBlock block = ReinforcedBlock.getAtLocation(event.getBlock().getLocation());
        if (block != null) {
            block.checkDecay();
            block.processMaturation();

            // Maturation Refund Logic 
            if (!block.isMatured() && block.getBreaksLeft() <= 0) {
                int refundCount = (int) Math.ceil((double) block.getPendingHP() / block.getMaterialUsed().getBreaksPerReinforce());
                if (refundCount > 0) {
                    event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation(), new ItemStack(block.getMaterialUsed().getMaterial(), refundCount));
                }
                block.destroyBlock(false); 
                return; 
            }

            // BYPASS Break (Owner/Admin dismantling their own base)
            boolean groupBypass = block.getGroupName() != null && !block.getGroupName().isEmpty()
                    && block.canAccess(player.getUniqueId(), "BYPASS");
            boolean ownerBypass = ConfigurationYaml.getBoolean("reinforcement_owner_bypass")
                    && (block.getGroupName() == null || block.getGroupName().isEmpty())
                    && block.getOwner().equals(player.getUniqueId());
            if (groupBypass || ownerBypass) {
                
                int current = block.getBreaksLeft();
                int max = block.getMaterialUsed().getMaxAllowedBreaks();
                double hpPercent = (double) current / max;
                Material mat = block.getMaterialUsed().getMaterial();
                
                if (!block.isMatured() && block.getPendingHP() > 0) {
                    int refundCount = (int) Math.ceil((double) block.getPendingHP() / block.getMaterialUsed().getBreaksPerReinforce());
                    if (refundCount > 0) {
                        event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation(), new ItemStack(mat, refundCount));
                    }
                }

                if (block.isDecaying()) {
                } else if (hpPercent >= 1.0) {
                    event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation(), new ItemStack(mat, 1));
                    if (Utils.random.nextBoolean()) {
                        event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation(), new ItemStack(mat, 1));
                    }
                } else if (hpPercent >= 0.50) {
                    event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation(), new ItemStack(mat, 1));
                } else if (hpPercent >= 0.25) {
                    double chance = ((hpPercent - 0.25) / 0.24); 
                    if (Utils.random.nextDouble() <= chance) {
                        event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation(), new ItemStack(mat, 1));
                    }
                }
                
                block.damageBlock(player.getEyeLocation(), player, 2147483647);
            } 
            
            // ENEMY Break
            else {
                // STRICTLY CLIENT-SIDE: The attacker deals damage and ONLY the attacker sees the hologram update
                block.damageBlock(player.getEyeLocation(), player, 1);
                
                if (block.getBreaksLeft() >= 0) {
                    boolean damageOnlyOnLastBreak = ConfigurationYaml.getBoolean("reinforcement_damage_on_break_only");

                    if (!damageOnlyOnLastBreak || block.getBreaksLeft() == 0) {
                        ItemStack hand = player.getInventory().getItemInMainHand();
                        if (hand.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable meta) {
                            meta.setDamage(meta.getDamage() + 1);
                            hand.setItemMeta(meta);
                        }
                        player.updateInventory();
                    }
                    event.setCancelled(true);
                }
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public static void onContainerInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block block = event.getClickedBlock();
        if (block == null) return;
        
        Group.Permission permission = getInteractionPermission(block);
        if (permission == null) return;

        ReinforcedBlock reinforced = ReinforcedBlock.getAtLocation(block.getLocation());
        Player player = event.getPlayer();

        if (reinforced != null && reinforced.canAccess(player.getUniqueId(), permission)) {
            return;
        }

        ReinforcedBlock lodestone = getLodestoneAt(block.getLocation());
        if (lodestone != null) {
            Group fieldGroup = com.isilently.reinforcement.utils.GroupManager.getGroup(lodestone.getGroupName());
            boolean isFieldAlly = lodestone.canAccess(player.getUniqueId());
            boolean fieldAllows = fieldGroup != null
                    ? fieldGroup.hasPermission(player.getUniqueId(), permission)
                    : isFieldAlly;
            if (reinforced == null && fieldAllows) {
                return;
            }
            event.setCancelled(true);
            if (isFieldAlly) {
                player.sendMessage("§cYou do not have permission to use this reinforced block.");
            } else {
                enforceForcefield(lodestone, player, false, "A forcefield prevents that interaction!");
            }
            return;
        }

        if (reinforced != null) {
            player.sendMessage("§cYou do not have permission to use this reinforced block.");
            event.setCancelled(true);
        }
    }

    private static Group.Permission getInteractionPermission(Block block) {
        Material type = block.getType();
        String name = type.name();
        if (block.getState() instanceof org.bukkit.inventory.InventoryHolder
                || type == Material.ENDER_CHEST) {
            return Group.Permission.CONTAINERS;
        }
        if (!type.isInteractable()) return null;
        if (name.endsWith("_DOOR") || name.endsWith("_TRAPDOOR") || name.endsWith("_GATE")
                || name.endsWith("_BUTTON") || type == Material.LEVER) {
            return Group.Permission.DOORS_INTERACT;
        }
        if (type == Material.JUKEBOX) return Group.Permission.DOORS_INTERACT;
        if (name.contains("REDSTONE") || name.contains("REPEATER")
                || name.contains("COMPARATOR") || name.contains("PRESSURE_PLATE")
                || type == Material.DAYLIGHT_DETECTOR) {
            return Group.Permission.REDSTONE;
        }
        return Group.Permission.DOORS_INTERACT;
    }
    @EventHandler
    public static void onBlockExplode(BlockExplodeEvent event) {
        List<Block> affectedBlocks = event.blockList();
        Location center = event.getBlock().getLocation();
        blockExplode(center, affectedBlocks, false);
    }

    @EventHandler
    public static void onEntityExplode(EntityExplodeEvent event) {
        List<Block> affectedBlocks = event.blockList();
        Location center = event.getLocation();
        blockExplode(center, affectedBlocks, true);
    }

    static void blockExplode(Location sourceLocation, List<Block> affectedBlocks, boolean entityExplosion) {
        int maxDamage = ConfigurationYaml.getInt("reinforcement_explosion_strength");
        Iterator<Block> affectedBlockIterator = affectedBlocks.iterator();
        while (affectedBlockIterator.hasNext()) {
            Block block = affectedBlockIterator.next();
            ReinforcedBlock reinforcedBlock = ReinforcedBlock.getAtLocation(block.getLocation());
            if (reinforcedBlock == null || block.getType() == Material.AIR || block.getType() == Material.CAVE_AIR)
                continue;
            
            affectedBlockIterator.remove();
            int calculatedDmg = (int) Math.floor(reinforcedBlock.getLocation().distance(sourceLocation));
            int damage = (int) Utils.clamp(maxDamage - calculatedDmg, 0, maxDamage);
            
            if (reinforcedBlock.getBreaksLeft() - damage <= 0) {
                if (entityExplosion) {
                    block.breakNaturally();
                } else {
                    // NEW: Extracted the location and added a null check to satisfy the compiler
                    Location rbLoc = reinforcedBlock.getLocation();
                    if (rbLoc != null && rbLoc.getWorld() != null) {
                        Block rbBlock = rbLoc.getBlock();
                        rbLoc.getWorld().dropItemNaturally(rbLoc, new ItemStack(rbBlock.getType(), 1));
                        rbBlock.setType(Material.AIR);
                    }
                }
            }
            reinforcedBlock.damageBlock(sourceLocation, null, damage);
        }
    }

    @EventHandler
    public static void fireSpread(BlockIgniteEvent event) {
        Block blockSpreadTo = event.getBlock();
        ReinforcedBlock reinforcedBlock = ReinforcedBlock.getAtLocation(blockSpreadTo.getLocation());
        boolean doFireSpread = ConfigurationYaml.getBoolean("reinforcement_blocks_can_burn");
        if (reinforcedBlock != null && !doFireSpread) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public static void fireDamage(BlockBurnEvent event) {
        Block blockSpreadTo = event.getBlock();
        ReinforcedBlock reinforcedBlock = ReinforcedBlock.getAtLocation(blockSpreadTo.getLocation());
        boolean doFireSpread = ConfigurationYaml.getBoolean("reinforcement_blocks_can_burn");
        if (reinforcedBlock != null) {
            event.setCancelled(true);
            if (doFireSpread)
                reinforcedBlock.damageBlock(reinforcedBlock.getLocation(), null, 1);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public static void onBlockPlace(org.bukkit.event.block.BlockPlaceEvent event) {
        Player player = event.getPlayer();
        ReinforcedBlock lodestone = getProtectingLodestone(event.getBlock().getLocation(), player.getUniqueId());
        
        if (lodestone != null) {
            event.setCancelled(true);
            // Placing blocks is always penalized
            enforceForcefield(lodestone, player, true, "A forcefield prevented you from building!");
        }
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true)
    public static void onActiveReinforcementPlace(org.bukkit.event.block.BlockPlaceEvent event) {
        Player player = event.getPlayer();
        RaCommand.ActiveMode mode = RaCommand.getActiveMode(player.getUniqueId());
        if (mode == null) return;

        Set<Location> locations = new HashSet<>();
        locations.add(event.getBlockPlaced().getLocation().clone());
        if (event instanceof org.bukkit.event.block.BlockMultiPlaceEvent multiPlaceEvent) {
            for (org.bukkit.block.BlockState replaced : multiPlaceEvent.getReplacedBlockStates()) {
                locations.add(replaced.getLocation());
            }
        }
        Material placedType = event.getBlockPlaced().getType();
        UUID playerId = player.getUniqueId();
        for (Location location : locations) {
            org.bukkit.Location placedLocation = location.clone();
            org.bukkit.Bukkit.getScheduler().runTask(
                    org.bukkit.plugin.java.JavaPlugin.getPlugin(ReinforcementPlugin.class),
                    () -> RaCommand.reinforcePlacedBlock(playerId, placedLocation, placedType, mode));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public static void onPistonExtend(BlockPistonExtendEvent event) {
        if (!ForcefieldConfig.isEnabled()) return;
        Location from = event.getBlock().getLocation();
        
        for (Block block : event.getBlocks()) {
            Location to = block.getRelative(event.getDirection()).getLocation();
            
            for (ReinforcedBlock rb : ReinforcedBlock.BlockList.values()) {
                if (rb.isLodestone() && rb.getLocation().getWorld().equals(to.getWorld())) {
                    boolean toInField = Math.abs(rb.getLocation().getBlockX() - to.getBlockX()) <= 50 && Math.abs(rb.getLocation().getBlockZ() - to.getBlockZ()) <= 50;
                    boolean fromInField = Math.abs(rb.getLocation().getBlockX() - from.getBlockX()) <= 50 && Math.abs(rb.getLocation().getBlockZ() - from.getBlockZ()) <= 50;
                    
                    // If the piston is trying to push a block INTO the forcefield from the outside
                    if (toInField && !fromInField) {
                        event.setCancelled(true);
                        return;
                    }
                }
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public static void onPistonRetract(BlockPistonRetractEvent event) {
        if (!ForcefieldConfig.isEnabled()) return;
        Location from = event.getBlock().getLocation();
        
        for (Block block : event.getBlocks()) {
            Location to = block.getLocation(); // The block being pulled
            
            for (ReinforcedBlock rb : ReinforcedBlock.BlockList.values()) {
                if (rb.isLodestone() && rb.getLocation().getWorld().equals(to.getWorld())) {
                    boolean toInField = Math.abs(rb.getLocation().getBlockX() - to.getBlockX()) <= 50 && Math.abs(rb.getLocation().getBlockZ() - to.getBlockZ()) <= 50;
                    boolean fromInField = Math.abs(rb.getLocation().getBlockX() - from.getBlockX()) <= 50 && Math.abs(rb.getLocation().getBlockZ() - from.getBlockZ()) <= 50;
                    
                    // If the piston is trying to pull a block OUT OF the forcefield to the outside
                    if (toInField && !fromInField) {
                        event.setCancelled(true);
                        return;
                    }
                }
            }
        }
    }

    @EventHandler
    public static void onPlayerChat(io.papermc.paper.event.player.AsyncChatEvent event) {
        Player player = event.getPlayer();
        java.util.UUID uuid = player.getUniqueId();
        
        if (pendingGroupAdd.containsKey(uuid)) {
            event.setCancelled(true);
            String groupName = pendingGroupAdd.remove(uuid);
            String targetName = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
            
            org.bukkit.Bukkit.getScheduler().runTask(org.bukkit.plugin.java.JavaPlugin.getPlugin(ReinforcementPlugin.class), () -> {
                Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(groupName);
                if (group == null) {
                    player.sendMessage("§cThat group no longer exists.");
                    return;
                }
                Player target = org.bukkit.Bukkit.getPlayerExact(targetName);
                if (target == null) {
                    player.sendMessage("§cPlayer not found or offline.");
                    return;
                }
                sendGroupInvite(player, target, group);
            });
            return;
        }

        if (pendingGroupRemove.containsKey(uuid)) {
            event.setCancelled(true);
            String groupName = pendingGroupRemove.remove(uuid);
            String targetName = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(event.message());
            
            org.bukkit.Bukkit.getScheduler().runTask(org.bukkit.plugin.java.JavaPlugin.getPlugin(ReinforcementPlugin.class), () -> {
                Player target = org.bukkit.Bukkit.getPlayerExact(targetName);
                if (target != null) {
                    com.isilently.reinforcement.entity.Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(groupName);
                    if (group != null) {
                        group.removeMember(target.getUniqueId());
                        player.sendMessage("§cRemoved " + target.getName() + " from group " + groupName + ".");
                    }
                }
            });
        }

        if (pendingGroupSettings.containsKey(uuid)) {
            event.setCancelled(true);
            String groupName = pendingGroupSettings.remove(uuid);
            String input = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
            
            if (input.equalsIgnoreCase("cancel")) {
                player.sendMessage("§cAction cancelled.");
                return;
            }

            org.bukkit.Bukkit.getScheduler().runTask(org.bukkit.plugin.java.JavaPlugin.getPlugin(ReinforcementPlugin.class), () -> {
                Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(groupName);
                if (group == null) return;
                if (group.getName().startsWith("@")) {
                    player.sendMessage("§cPersonal groups cannot be renamed or transferred.");
                    return;
                }

                if (input.startsWith("@")) {
                    // --- TRANSFER OWNERSHIP ---
                    String targetName = input.substring(1);
                    Player target = org.bukkit.Bukkit.getPlayerExact(targetName); // Require them to be online for safety
                    if (target == null) {
                        player.sendMessage("§cPlayer not found or is offline.");
                        return;
                    }
                    if (group.getOwner().equals(player.getUniqueId())) {
                        if (target.getUniqueId().equals(player.getUniqueId())) {
                            player.sendMessage("§cYou already own this group.");
                            return;
                        }
                        group.setOwner(target.getUniqueId());
                        group.addMember(target.getUniqueId(), "OWNER"); 
                        group.addMember(player.getUniqueId(), "ADMIN"); // Demote old owner so they don't get locked out entirely
                        org.bukkit.plugin.java.JavaPlugin.getPlugin(ReinforcementPlugin.class).getSqlBridge().saveGroup(group);
                        player.sendMessage("§aTransferred Primary Ownership of '" + groupName + "' to " + target.getName());
                    } else {
                        player.sendMessage("§cOnly the Primary Owner can transfer ownership.");
                    }
                } else {
                    // --- RENAME GROUP ---
                    // Global Uniqueness Check
                    if (!com.isilently.reinforcement.utils.GroupManager.isValidGroupName(input)
                            || com.isilently.reinforcement.utils.GroupManager.getGroup(input) != null) {
                        player.sendMessage("§cThat name is invalid or already taken by another group!");
                        return;
                    }

                    if (group.getRoleWeight(player.getUniqueId()) < 4) {
                        player.sendMessage("§cYou no longer have permission to change this group.");
                        return;
                    }
                    
                    // 1. Update all related SQLite tables safely
                    boolean renamed = org.bukkit.plugin.java.JavaPlugin.getPlugin(ReinforcementPlugin.class)
                            .getSqlBridge().renameGroup(groupName, input);
                    if (!renamed) {
                        player.sendMessage("§cCould not rename the group. Check the server log.");
                        return;
                    }
                    // 2. Update GroupManager map
                    com.isilently.reinforcement.utils.GroupManager.renameGroupInMemory(groupName, input);
                    
                    // 3. Update all currently loaded holograms in the world visually
                    for (ReinforcedBlock rb : ReinforcedBlock.BlockList.values()) {
                        if (rb.getGroupName().equalsIgnoreCase(groupName)) {
                            rb.setGroupName(input);
                            rb.formatHologramName(); 
                        }
                    }
                    player.sendMessage("§aGroup successfully renamed to '" + input + "'!");
                }
            });
            return;
        }
    }

    @EventHandler
    public static void onInventoryClick(org.bukkit.event.inventory.InventoryClickEvent event) {
        if (com.isilently.reinforcement.commands.AdminGUI.handleInventoryClick(event)) return;
        if (com.isilently.reinforcement.commands.PlayerSettingsGUI.handleInventoryClick(event)) return;
        String title = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(event.getView().title());
        boolean groupMenu = title.equals("My Reinforcement Groups") || title.startsWith("Group: ")
                || title.startsWith("Members: ") || title.startsWith("Edit Role: ")
                || title.startsWith("Permissions: ");
        if (!groupMenu) return;

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack clickedItem = event.getCurrentItem();
        if (clickedItem == null || clickedItem.getType() == Material.AIR) return;

        Material clickedMat = clickedItem.getType();
        org.bukkit.inventory.meta.ItemMeta clickedMeta = clickedItem.getItemMeta();
        String clickedName = clickedMeta != null && clickedMeta.hasDisplayName()
                ? clickedMeta.getDisplayName()
                : "";

        // Lock down all custom menus
        if (groupMenu) {
            if (title.startsWith("Permissions: ")) {
                String groupName = title.substring("Permissions: ".length());
                Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(groupName);
                if (group == null) return;
                if (group.getRoleWeight(player.getUniqueId()) < 4) {
                    player.sendMessage("§cYou must be an Owner to edit group permissions.");
                    return;
                }

                if (event.getSlot() == 53) {
                    com.isilently.reinforcement.commands.GroupGUI.openGroupDashboard(player, group);
                    return;
                }

                int row = event.getSlot() / 9;
                int column = event.getSlot() % 9;
                if (row < 1 || row > 5 || column < 1 || column > Group.Permission.values().length) return;

                String[] roles = {"EVERYONE", "MEMBER", "MOD", "ADMIN", "OWNER"};
                String role = roles[row - 1];
                Group.Permission permission = Group.Permission.values()[column - 1];
                group.setRolePermission(role, permission, !group.hasRolePermission(role, permission));
                org.bukkit.plugin.java.JavaPlugin.getPlugin(ReinforcementPlugin.class).getSqlBridge().saveGroup(group);
                com.isilently.reinforcement.commands.GroupGUI.openPermissionEditor(player, group);
                return;
            }

            // 1. MASTER LIST -> DASHBOARD
            if (title.equals("My Reinforcement Groups") && clickedMat == Material.PLAYER_HEAD) {
                String groupName = clickedName.replace("§b", "");
                Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(groupName);
                if (group != null) com.isilently.reinforcement.commands.GroupGUI.openGroupDashboard(player, group);
                return;
            }
            
            // 2. DASHBOARD NAVIGATION
            if (title.startsWith("Group: ")) {
                String groupName = title.replace("Group: ", "");
                Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(groupName);
                if (group == null) return;
                
                if (clickedMat == Material.ARROW) com.isilently.reinforcement.commands.GroupGUI.openMasterList(player);
                if (clickedMat == Material.PLAYER_HEAD) com.isilently.reinforcement.commands.GroupGUI.openMemberList(player, group);
                if (clickedMat == Material.EMERALD && group.getRoleWeight(player.getUniqueId()) >= 3) {
                    player.closeInventory();
                    pendingGroupAdd.put(player.getUniqueId(), groupName);
                    player.sendMessage("§aType the name of the player to invite in chat:");
                }
                if (clickedMat == Material.WRITABLE_BOOK && group.getRoleWeight(player.getUniqueId()) >= 4) {
                    com.isilently.reinforcement.commands.GroupGUI.openPermissionEditor(player, group);
                    return;
                }
                if (clickedMat == Material.ANVIL) {
                    if (group.getName().startsWith("@")) {
                        player.sendMessage("§cPersonal groups cannot be renamed or transferred.");
                        return;
                    }
                    if (group.getRoleWeight(player.getUniqueId()) < 4) {
                        player.sendMessage("§cYou must be an Owner to access these settings.");
                        return;
                    }
                    player.closeInventory();
                    pendingGroupSettings.put(player.getUniqueId(), groupName);
                    player.sendMessage("§8[§bGroup Settings§8]");
                    player.sendMessage("§eType a new name to rename the group.");
                    player.sendMessage("§eOr type §b@PlayerName §eto transfer Primary Ownership.");
                    player.sendMessage("§7(Type 'cancel' to abort)");
                    return;
                }
                if (clickedMat == Material.OAK_DOOR && clickedName.contains("Leave Group")) {
                    group.removeMember(player.getUniqueId());
                    org.bukkit.plugin.java.JavaPlugin.getPlugin(ReinforcementPlugin.class).getSqlBridge().saveGroup(group);
                    player.sendMessage("§aYou have left the group '" + groupName + "'.");
                    player.closeInventory();
                    return;
                }
                return;
            }
            
            // 3. MEMBERS LIST -> ROLE EDITOR
            if (title.startsWith("Members: ")) {
                String groupName = title.replace("Members: ", "");
                Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(groupName);
                if (group == null) return;
                
                if (clickedMat == Material.ARROW) {
                    com.isilently.reinforcement.commands.GroupGUI.openGroupDashboard(player, group);
                    return;
                }
                
                if (clickedMat == Material.PLAYER_HEAD) {
                    org.bukkit.inventory.meta.SkullMeta sm = (org.bukkit.inventory.meta.SkullMeta) event.getCurrentItem().getItemMeta();
                    UUID targetUUID = sm.getOwningPlayer().getUniqueId();
                    
                    // Prevent editing Primary Owner, or someone with a higher/equal rank than you
                    if (group.getRoleWeight(targetUUID) >= group.getRoleWeight(player.getUniqueId())) {
                        player.sendMessage("§cYou cannot edit permissions for this player.");
                        return;
                    }
                    
                    // Track who we are editing before opening the next menu
                    editingPlayerGroup.put(player.getUniqueId(), groupName);
                    editingPlayerTarget.put(player.getUniqueId(), targetUUID);
                    com.isilently.reinforcement.commands.GroupGUI.openRoleEditor(player, group, targetUUID);
                }
                return;
            }
            
            // 4. RED/GREEN DYE ROLE EDITOR
            if (title.startsWith("Edit Role: ")) {
                String groupName = editingPlayerGroup.get(player.getUniqueId());
                UUID targetUUID = editingPlayerTarget.get(player.getUniqueId());
                if (groupName == null || targetUUID == null) return;
                
                Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(groupName);
                if (group == null) return;
                if (!group.getMembers().containsKey(targetUUID)) {
                    player.sendMessage("§cThat member is no longer in the group.");
                    com.isilently.reinforcement.commands.GroupGUI.openMemberList(player, group);
                    return;
                }

                if (clickedMat == Material.ARROW) {
                    com.isilently.reinforcement.commands.GroupGUI.openMemberList(player, group);
                    return;
                }

                if (clickedMat == Material.BARRIER) {
                    if (group.getRoleWeight(player.getUniqueId()) <= group.getRoleWeight(targetUUID)) {
                        player.sendMessage("§cYou cannot remove a member with an equal or higher rank.");
                        return;
                    }
                    group.removeMember(targetUUID);
                    org.bukkit.plugin.java.JavaPlugin.getPlugin(ReinforcementPlugin.class).getSqlBridge().saveGroup(group);
                    player.sendMessage("§cPlayer removed from the group.");
                    com.isilently.reinforcement.commands.GroupGUI.openMemberList(player, group);
                    return;
                }

                // Identify which role they clicked based on the slot index
                String newRole = null;
                if (event.getSlot() == 10) newRole = "OWNER";
                if (event.getSlot() == 12) newRole = "ADMIN";
                if (event.getSlot() == 14) newRole = "MOD";
                if (event.getSlot() == 16) newRole = "MEMBER";

                if (newRole != null) {
                    int actorWeight = group.getRoleWeight(player.getUniqueId());
                    int targetWeight = group.getRoleWeight(targetUUID);
                    if (actorWeight <= targetWeight
                            || Group.getRoleWeight(newRole) >= actorWeight) {
                        player.sendMessage("§cYou can only assign roles strictly below your own rank.");
                        return;
                    }
                    group.addMember(targetUUID, newRole); // Update in memory
                    org.bukkit.plugin.java.JavaPlugin.getPlugin(ReinforcementPlugin.class).getSqlBridge().saveGroup(group); // Save to SQLite
                    player.sendMessage("§aRole updated to " + newRole + "!");
                    com.isilently.reinforcement.commands.GroupGUI.openRoleEditor(player, group, targetUUID); // Refresh GUI instantly
                }
            }
        }
    }

    @EventHandler
    public static void onInventoryDrag(org.bukkit.event.inventory.InventoryDragEvent event) {
        if (com.isilently.reinforcement.commands.AdminGUI.handleInventoryDrag(event)) return;
        com.isilently.reinforcement.commands.PlayerSettingsGUI.handleInventoryDrag(event);
        String title = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                .serialize(event.getView().title());
        if (title.equals("My Reinforcement Groups") || title.startsWith("Group: ")
                || title.startsWith("Members: ") || title.startsWith("Edit Role: ")
                || title.startsWith("Permissions: ")) {
            event.setCancelled(true);
        }
    }

    // 1. Block Enemy Buckets
    @EventHandler(ignoreCancelled = true)
    public static void onBucketEmpty(org.bukkit.event.player.PlayerBucketEmptyEvent event) {
        ReinforcedBlock lodestone = getProtectingLodestone(event.getBlock().getLocation(), event.getPlayer().getUniqueId());
        if (lodestone != null) {
            event.setCancelled(true);
            enforceForcefield(lodestone, event.getPlayer(), false, "A forcefield repels the liquid!");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public static void onBucketFill(org.bukkit.event.player.PlayerBucketFillEvent event) {
        ReinforcedBlock lodestone = getProtectingLodestone(event.getBlock().getLocation(), event.getPlayer().getUniqueId());
        if (lodestone != null) {
            event.setCancelled(true);
            enforceForcefield(lodestone, event.getPlayer(), false, "A forcefield blocks your bucket!");
        }
    }

    // 2. Block Ender Pearls & Chorus Fruit into Enemy Territory
    @EventHandler(ignoreCancelled = true)
    public static void onPlayerTeleport(org.bukkit.event.player.PlayerTeleportEvent event) {
        if (event.getCause() == org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.ENDER_PEARL || 
            event.getCause() == org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.CHORUS_FRUIT) {
            ReinforcedBlock lodestone = getProtectingLodestone(event.getTo(), event.getPlayer().getUniqueId());
            if (lodestone != null) {
                event.setCancelled(true);
                enforceForcefield(lodestone, event.getPlayer(), false, "A forcefield deflected your teleport!");
            }
        }
    }

    // 3. Block Bone Meal & Flint and Steel
    @EventHandler
    public static void onItemUse(PlayerInteractEvent event) {
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.getItem() != null) {
            Material item = event.getItem().getType();
            if (item == Material.BONE_MEAL || item == Material.FLINT_AND_STEEL || item == Material.FIRE_CHARGE) {
                ReinforcedBlock lodestone = getProtectingLodestone(event.getClickedBlock().getLocation(), event.getPlayer().getUniqueId());
                if (lodestone != null) {
                    event.setCancelled(true);
                    enforceForcefield(lodestone, event.getPlayer(), false, "A forcefield blocks that item!");
                }
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public static void onEntityItemUse(PlayerInteractEvent event) {
        if ((event.getAction() != Action.RIGHT_CLICK_BLOCK && event.getAction() != Action.RIGHT_CLICK_AIR)
                || event.getItem() == null || !isEntitySpawningItem(event.getItem().getType())) {
            return;
        }

        Location target = event.getPlayer().getLocation();
        if (event.getClickedBlock() != null) {
            target = event.getClickedBlock().getRelative(event.getBlockFace()).getLocation();
        } else {
            Block targetBlock = event.getPlayer().getTargetBlockExact(8);
            if (targetBlock != null) {
                target = targetBlock.getLocation();
            }
        }

        ReinforcedBlock lodestone = getProtectingLodestone(target, event.getPlayer().getUniqueId());
        if (lodestone != null) {
            event.setCancelled(true);
            enforceForcefield(lodestone, event.getPlayer(), false, "A forcefield prevents entities from entering!");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public static void onEggThrow(org.bukkit.event.player.PlayerEggThrowEvent event) {
        ReinforcedBlock lodestone = getProtectingLodestone(
                event.getEgg().getLocation(), event.getPlayer().getUniqueId());
        if (lodestone != null) {
            event.setHatching(false);
            event.getEgg().remove();
            enforceForcefield(lodestone, event.getPlayer(), false, "A forcefield prevents entities from entering!");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public static void onEntitySpawnItemUse(org.bukkit.event.player.PlayerInteractEntityEvent event) {
        ItemStack heldItem = event.getPlayer().getInventory().getItem(event.getHand());
        if (heldItem == null || !isEntitySpawningItem(heldItem.getType())) return;

        ReinforcedBlock lodestone = getProtectingLodestone(
                event.getRightClicked().getLocation(), event.getPlayer().getUniqueId());
        if (lodestone != null) {
            event.setCancelled(true);
            enforceForcefield(lodestone, event.getPlayer(), false, "A forcefield prevents entities from entering!");
        }
    }

    private static boolean isEntitySpawningItem(Material material) {
        String name = material.name();
        return name.equals("EGG") || name.endsWith("_SPAWN_EGG")
                || name.endsWith("_BOAT") || name.endsWith("_RAFT")
                || name.equals("MINECART") || name.endsWith("_MINECART")
                || name.equals("ARMOR_STAND") || name.equals("PAINTING")
                || name.equals("ITEM_FRAME") || name.equals("GLOW_ITEM_FRAME")
                || name.equals("END_CRYSTAL") || name.equals("FIREWORK_ROCKET");
    }

    // 4. Block Fluids Flowing in from the outside
    @EventHandler(ignoreCancelled = true)
    public static void onFluidFlow(org.bukkit.event.block.BlockFromToEvent event) {
        if (!ForcefieldConfig.isEnabled()) return;
        Location from = event.getBlock().getLocation();
        Location to = event.getToBlock().getLocation();
        
        for (ReinforcedBlock rb : ReinforcedBlock.BlockList.values()) {
            if (rb.isLodestone() && rb.getLocation().getWorld().equals(to.getWorld())) {
                boolean toInField = Math.abs(rb.getLocation().getBlockX() - to.getBlockX()) <= 50 && Math.abs(rb.getLocation().getBlockZ() - to.getBlockZ()) <= 50;
                boolean fromInField = Math.abs(rb.getLocation().getBlockX() - from.getBlockX()) <= 50 && Math.abs(rb.getLocation().getBlockZ() - from.getBlockZ()) <= 50;
                
                // If the fluid is trying to cross the border INTO the forcefield from the outside, stop it
                if (toInField && !fromInField) {
                    event.setCancelled(true);
                    return;
                }
            }
        }
    }

    @EventHandler
    public static void onPlayerJoin(org.bukkit.event.player.PlayerJoinEvent event) {
        Player player = event.getPlayer();
        long loginTime = System.currentTimeMillis();
        ReinforcementPlugin plugin = org.bukkit.plugin.java.JavaPlugin.getPlugin(ReinforcementPlugin.class);
        plugin.getSqlBridge().getPlayerSettings(player.getUniqueId());
        plugin.getSqlBridge().recordPlayerLogin(player.getUniqueId(), loginTime);
        for (Group group : com.isilently.reinforcement.utils.GroupManager.getAllGroups()) {
            if (group.getRoleWeight(player.getUniqueId()) > 0) {
                group.setLastActive(loginTime);
                plugin.getSqlBridge().updateGroupLastActive(group.getName(), loginTime);
            }
        }
        for (com.isilently.reinforcement.entity.Hologram hologram
                : com.isilently.reinforcement.entity.Hologram.getHolograms()) {
            hologram.hideFrom(player);
        }
        try {
            org.bukkit.profile.PlayerProfile profile = player.getPlayerProfile();
            if (profile.getTextures().getSkin() != null) {
                headTextureCache.put(player.getUniqueId(), profile.getTextures().getSkin().toString());
            }
        } catch (Exception ignored) {}
    }

    @EventHandler
    public static void onPlayerQuit(org.bukkit.event.player.PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        ReCommand.getToggledPlayers().remove(playerId);
        RaCommand.disable(playerId);
        RvCommand.clearPlayer(playerId);
        com.isilently.reinforcement.commands.RadminCommand.clearPlayer(playerId);
        visibleBlocksByPlayer.remove(playerId);
        for (com.isilently.reinforcement.entity.Hologram hologram
                : com.isilently.reinforcement.entity.Hologram.getHolograms()) {
            hologram.hideHologram(player);
        }
    }

    @EventHandler
    public static void onCommandPreprocess(org.bukkit.event.player.PlayerCommandPreprocessEvent event) {
        String msg = event.getMessage().toLowerCase();
        
        if (msg.startsWith("/rgroup join ")) {
            event.setCancelled(true);
            String groupName = event.getMessage().substring(13).trim();
            Player player = event.getPlayer();
            
            if (groupName.equalsIgnoreCase(getPendingInvite(player.getUniqueId()))) {
                Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(groupName);
                if (group != null) {
                    if (group.getMembers().containsKey(player.getUniqueId())) {
                        clearPendingInvite(player.getUniqueId());
                        player.sendMessage("§cYou are already a member of that group.");
                        return;
                    }
                    group.addMember(player.getUniqueId());
                    boolean saved = org.bukkit.plugin.java.JavaPlugin.getPlugin(ReinforcementPlugin.class)
                            .getSqlBridge().saveGroup(group);
                    if (saved) {
                        player.sendMessage("§aYou have successfully joined '" + group.getName() + "'!");
                        clearPendingInvite(player.getUniqueId());
                    } else {
                        group.removeMember(player.getUniqueId());
                        player.sendMessage("§cCould not accept the invite because the group could not be saved. Try again later.");
                    }
                } else {
                    clearPendingInvite(player.getUniqueId());
                    player.sendMessage("§cThat group no longer exists.");
                }
            } else {
                player.sendMessage("§cYou do not have a pending invite for that group.");
            }
        } 
        else if (msg.startsWith("/rgroup deny ")) {
            event.setCancelled(true);
            String groupName = event.getMessage().substring(13).trim();
            Player player = event.getPlayer();
            
            if (groupName.equalsIgnoreCase(getPendingInvite(player.getUniqueId()))) {
                clearPendingInvite(player.getUniqueId());
                player.sendMessage("§cYou declined the invite to '" + groupName + "'.");
            } else {
                player.sendMessage("§cYou do not have a pending invite for that group.");
            }
        }
    }
}