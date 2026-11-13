package com.isilently.reinforcement;

import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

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
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;

import com.isilently.reinforcement.commands.ReCommand;
import com.isilently.reinforcement.commands.RvCommand;
import com.isilently.reinforcement.entity.Group;
import com.isilently.reinforcement.entity.ReinforcedBlock;
import com.isilently.reinforcement.utils.ConfigurationYaml;
import com.isilently.reinforcement.utils.Utils;

public class Events implements Listener {

    static Set<ReinforcedBlock> visibleBlocks = new HashSet<>();
    public static final java.util.Map<java.util.UUID, String> pendingGroupAdd = new java.util.HashMap<>();
    public static final java.util.Map<java.util.UUID, String> pendingGroupRemove = new java.util.HashMap<>();
    public static final java.util.Map<java.util.UUID, String> pendingGroupLink = new java.util.HashMap<>();

    @EventHandler
    public static void onClick(PlayerInteractEvent event) {
        if (event.getAction() != Action.LEFT_CLICK_BLOCK)
            return;

        Player player = event.getPlayer();

        ReinforcedBlock reinforcedAtTarget = ReinforcedBlock.getAtLocation(event.getClickedBlock().getLocation());

        if (pendingGroupLink.containsKey(player.getUniqueId()) && reinforcedAtTarget != null) {
            if (!reinforcedAtTarget.getOwner().equals(player.getUniqueId())) {
                player.sendMessage("§cYou can only link blocks that you own.");
            } else {
                String targetGroup = pendingGroupLink.remove(player.getUniqueId());
                reinforcedAtTarget.setGroupName(targetGroup);
                player.sendMessage("§aSuccessfully linked block to group '" + targetGroup + "'.");
            }
            event.setCancelled(true);
            return;
        }

        if (!ReCommand.getToggledPlayers().contains(player)) {
            if (player.getGameMode() == GameMode.CREATIVE && reinforcedAtTarget != null)
                reinforcedAtTarget.destroyBlock(false);
            return;
        }

        PlayerInventory inventory = player.getInventory();
        Material hand = inventory.getItemInMainHand().getType();
        Block block = event.getClickedBlock();

        ReinforceMaterial reinforceMaterial = canReinforceWithMaterial(hand);

        if (reinforceMaterial == null)
            return;

        if (reinforcedAtTarget != null) {
            if (reinforcedAtTarget.getBreaksLeft() >= reinforceMaterial.getMaxAllowedBreaks()) {
                event.setCancelled(true);
                return;
            }
            if (!reinforceMaterial.getMaterial().equals(reinforcedAtTarget.getMaterialUsed().getMaterial()))
                return;
        }

        String materialName = event.getClickedBlock().getType().toString();

        if (!getReinforceable(materialName))
            return;

        if (block.getType().hasGravity() || materialName.contains("PISTON") || materialName.contains("SLIME")
                || materialName.contains("HONEY")) {
            player.sendMessage("§cThis block type cannot be reinforced.");
            return;
        }

        Utils.removeFromHand(inventory, hand, 1);

        DustOptions particle = new DustOptions(Color.GRAY, 0.5f);
        for (int j = 0; j < Utils.random.nextInt(10) + 30; j++) { // fancy particles
            Location location = block.getLocation().clone();
            location.add(Utils.random.nextDouble() * 2f - 0.5f, Utils.random.nextDouble() * 2f - 0.5f,
                    Utils.random.nextDouble() * 2f - 0.5f);
            player.getWorld().spawnParticle(Particle.DUST, location, 5, particle);
        }

        boolean isNetheriteLodestone = block.getType() == Material.LODESTONE && reinforceMaterial.getMaterial() == Material.NETHERITE_INGOT;
        
        if (isNetheriteLodestone) {
            for (ReinforcedBlock rb : ReinforcedBlock.BlockList.values()) {
                if (rb.isLodestone() && rb.getLocation().getWorld().equals(block.getWorld())) {
                    // Check if within 100 blocks of another forcefield
                    if (Math.abs(rb.getLocation().getBlockX() - block.getX()) <= 100 && 
                        Math.abs(rb.getLocation().getBlockZ() - block.getZ()) <= 100) {
                        player.sendMessage("§cCannot reinforce: Too close to an existing Lodestone forcefield.");
                        event.setCancelled(true);
                        return;
                    }
                }
            }
        }

        ReinforcedBlock reinforced = reinforcedAtTarget != null ? reinforcedAtTarget
                : new ReinforcedBlock(block.getLocation(), 0, reinforceMaterial, player.getUniqueId());
        
        if (isNetheriteLodestone) {
            reinforced.setLodestone(true);
        }

        reinforced.reinforceBlock(reinforceMaterial.getBreaksPerReinforce());
        reinforced.displayNearest(player.getLocation());

        event.setCancelled(true);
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
        for (ReinforcedBlock rb : ReinforcedBlock.BlockList.values()) {
            if (rb.isLodestone() && rb.getLocation().getWorld().equals(loc.getWorld())) {
                // 50 block radius on X and Z (101x101 area), ignoring Y (build limit to bedrock)
                if (Math.abs(rb.getLocation().getBlockX() - loc.getBlockX()) <= 50 && 
                    Math.abs(rb.getLocation().getBlockZ() - loc.getBlockZ()) <= 50) {
                    
                    // If the player isn't the owner or in the group, it's an enemy forcefield
                    if (!rb.canAccess(playerUUID)) {
                        return rb; 
                    }
                }
            }
        }
        return null;
    }

    @EventHandler
    public static void playerMove(PlayerMoveEvent event) {
        Set<ReinforcedBlock> visibleBlocksClone = new HashSet<>(visibleBlocks);
        visibleBlocksClone.forEach(visibleBlock -> {
            if (visibleBlock.getLocation() != null && Utils.getPlayersNear(visibleBlock.getLocation(), 5).isEmpty()) {
                visibleBlock.getHologram().hideHologramDelayed();
                visibleBlocks.remove(visibleBlock);
            }
        });

        Player player = event.getPlayer();
        if (!RvCommand.getToggledPlayers().contains(player))
            return;
        Utils.getNearbyBlocks(player.getLocation(), 5).forEach(b -> {
            ReinforcedBlock reinforced = ReinforcedBlock.getAtLocation(b.getLocation());
            if (reinforced != null &&
                    ((ConfigurationYaml.getBoolean("reinforcement_visibility_only_show_to_owner")
                            && reinforced.getOwner().equals(player.getUniqueId()))
                            || (!ConfigurationYaml.getBoolean("reinforcement_visibility_only_show_to_owner")))) {
                reinforced.displayNearest(player.getLocation(), false);
                visibleBlocks.add(reinforced);
            }
        });

    }

    @EventHandler
    public static void blockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();

        // Forcefield interception
        ReinforcedBlock lodestone = getProtectingLodestone(event.getBlock().getLocation(), player.getUniqueId());
        if (lodestone != null) {
            event.setCancelled(true);
            lodestone.damageBlock(player.getEyeLocation(), 1);
            player.sendActionBar(net.kyori.adventure.text.Component.text("A forcefield deflected your attack!", net.kyori.adventure.text.format.NamedTextColor.YELLOW));
            return;
        }

        ReinforcedBlock block = ReinforcedBlock.getAtLocation(event.getBlock().getLocation());
        if (block != null) {
            block.checkDecay();
            block.processMaturation();

            // BYPASS Break (Owner/Admin dismantling their own base)
            if (ConfigurationYaml.getBoolean("reinforcement_owner_bypass") && block.canAccess(player.getUniqueId(), "BYPASS")) {
                
                int current = block.getBreaksLeft();
                int max = block.getMaterialUsed().getMaxAllowedBreaks();
                double hpPercent = (double) current / max;
                Material mat = block.getMaterialUsed().getMaterial();
                
                // Tiered Drop Math
                if (block.isDecaying()) {
                    // Decaying = 0% chance
                } else if (hpPercent >= 1.0) {
                    // 100% HP: 1 guaranteed, 50% chance for a 2nd
                    event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation(), new ItemStack(mat, 1));
                    if (Utils.random.nextBoolean()) {
                        event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation(), new ItemStack(mat, 1));
                    }
                } else if (hpPercent >= 0.50) {
                    // 50% - 99% HP: 1 guaranteed
                    event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation(), new ItemStack(mat, 1));
                } else if (hpPercent >= 0.25) {
                    // 25% - 49% HP: Decreasing chance for 1
                    // Maps 0.25 -> 1%, 0.49 -> 99%
                    double chance = ((hpPercent - 0.25) / 0.24); 
                    if (Utils.random.nextDouble() <= chance) {
                        event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation(), new ItemStack(mat, 1));
                    }
                }
                
                block.damageBlock(player.getEyeLocation(), 2147483647);
            } 
            
            // ENEMY Break
            else {
                block.damageBlock(player.getEyeLocation(), 1);
                if (block.getBreaksLeft() >= 0) {
                    boolean damageOnlyOnLastBreak = ConfigurationYaml.getBoolean("reinforcement_damage_on_break_only");

                    if (!damageOnlyOnLastBreak || block.getBreaksLeft() == 0) {
                        ItemStack hand = player.getInventory().getItemInMainHand();
                        if (hand.getItemMeta() instanceof Damageable meta) {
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
        
        Material type = block.getType();
        if (!type.isInteractable() || type.toString().contains("STAIRS") || type.toString().contains("FENCE")) return;

        ReinforcedBlock reinforced = ReinforcedBlock.getAtLocation(block.getLocation());
        if (reinforced != null) {
            Player player = event.getPlayer();
            
            Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(reinforced.getGroupName());
            if (group != null && group.isPublicContainer()) return; // Publicly accessible

            if (!reinforced.canAccess(player.getUniqueId(), "CONTAINER")) {
                player.sendMessage("§cThis container is secured by a reinforcement!");
                event.setCancelled(true);
            }
        }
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
            reinforcedBlock.damageBlock(sourceLocation, damage);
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
                reinforcedBlock.damageBlock(reinforcedBlock.getLocation(), 1);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public static void onBlockPlace(org.bukkit.event.block.BlockPlaceEvent event) {
        Player player = event.getPlayer();
        ReinforcedBlock lodestone = getProtectingLodestone(event.getBlock().getLocation(), player.getUniqueId());
        
        if (lodestone != null) {
            event.setCancelled(true);
            lodestone.damageBlock(player.getEyeLocation(), 1); // Cost them Lodestone HP to try and build
            player.sendActionBar(net.kyori.adventure.text.Component.text("A forcefield prevented you from building!", net.kyori.adventure.text.format.NamedTextColor.YELLOW));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public static void onPistonExtend(BlockPistonExtendEvent event) {
        if (ReinforcedBlock.getAtLocation(event.getBlock().getLocation()) != null) {
            event.setCancelled(true);
            return;
        }
        for (Block block : event.getBlocks()) {
            if (ReinforcedBlock.getAtLocation(block.getLocation()) != null) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public static void onPistonRetract(BlockPistonRetractEvent event) {
        for (Block block : event.getBlocks()) {
            if (ReinforcedBlock.getAtLocation(block.getLocation()) != null) {
                event.setCancelled(true);
                return;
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
            String targetName = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(event.message());
            
            org.bukkit.Bukkit.getScheduler().runTask(org.bukkit.plugin.java.JavaPlugin.getPlugin(ReinforcementPlugin.class), () -> {
                Player target = org.bukkit.Bukkit.getPlayerExact(targetName);
                if (target == null) {
                    player.sendMessage("§cPlayer not found or offline.");
                    return;
                }
                com.isilently.reinforcement.entity.Group group = com.isilently.reinforcement.utils.GroupManager.getGroup(groupName);
                if (group != null) {
                    group.addMember(target.getUniqueId());
                    player.sendMessage("§aAdded " + target.getName() + " to group " + groupName + ".");
                }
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
    }

    @EventHandler
    public static void onInventoryClick(org.bukkit.event.inventory.InventoryClickEvent event) {
        net.kyori.adventure.text.Component titleComp = event.getView().title();
        String title = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(titleComp);

        if (title.startsWith("Group: ")) {
            event.setCancelled(true);
            if (event.getCurrentItem() == null) return;
            
            Player player = (Player) event.getWhoClicked();
            String groupName = title.replace("Group: ", "").trim();
            Material clickedItem = event.getCurrentItem().getType();

            if (clickedItem == Material.EMERALD_BLOCK) {
                player.closeInventory();
                pendingGroupAdd.put(player.getUniqueId(), groupName);
                player.sendMessage(net.kyori.adventure.text.Component.text(
                    "Type the name of the player to ADD to group '" + groupName + "' in chat:", 
                    net.kyori.adventure.text.format.NamedTextColor.GREEN
                ));
            } else if (clickedItem == Material.REDSTONE_BLOCK) {
                player.closeInventory();
                pendingGroupRemove.put(player.getUniqueId(), groupName);
                player.sendMessage(net.kyori.adventure.text.Component.text(
                    "Type the name of the player to REMOVE from group '" + groupName + "' in chat:", 
                    net.kyori.adventure.text.format.NamedTextColor.RED
                ));
            }
        }
    }
}