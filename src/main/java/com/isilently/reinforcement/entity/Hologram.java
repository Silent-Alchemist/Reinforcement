package com.isilently.reinforcement.entity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import com.isilently.reinforcement.ReinforcementPlugin;

public class Hologram {

    protected static List<Hologram> holograms = new ArrayList<>();

    ArmorStand item;
    ArmorStand indicator;
    Location origin;
    Material lastHeadMaterial;
    // FIX: Lowered the base so items sit directly in the center of the block
    Vector originOffset = new Vector(0, -0.2f, 0);
    
    // FIX: Raised the text so it hovers cleanly above the item
    Vector indicatorOffset = new Vector(0, 1.15f, 0);
    
    int hideTimer;
    int doneHideTimer;
    int delayHideTimer;
    boolean hidden = true;
    
    // Tracks the specific players who are currently allowed to see this hologram
    private Set<UUID> viewers = new HashSet<>();
        
    public Hologram(Location location) {
        Location dest = location.clone().add(0.5f, -1.225f, 0.5f);
        origin = dest;
        purgeGhostEntities(); // NEW: Sweep for ghosts before spawning

        JavaPlugin plugin = JavaPlugin.getPlugin(ReinforcementPlugin.class);

        item = origin.getWorld().spawn(origin, ArmorStand.class, armorStand -> {
            armorStand.setGravity(false);
            armorStand.setCanPickupItems(false);
            armorStand.setVisible(false);
            armorStand.setSilent(true);
            armorStand.setInvulnerable(true);
            armorStand.setMarker(true);
            armorStand.setMetadata("isMarker", new FixedMetadataValue(plugin, true));
        });

        indicator = origin.getWorld().spawn(origin.clone().add(indicatorOffset), ArmorStand.class, armorStand -> {
            armorStand.setGravity(false);
            armorStand.setCanPickupItems(false);
            armorStand.setVisible(false);
            armorStand.setCustomNameVisible(false);
            armorStand.setSilent(true);
            armorStand.setInvulnerable(true);
            armorStand.setMarker(true);
            armorStand.setCustomNameVisible(true);
            armorStand.setMetadata("isMarker", new FixedMetadataValue(plugin, true));
        });
        
        // FIX: Instantly hide these Bukkit entities from the entire server so they are strictly client-side
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.hideEntity(plugin, item);
            p.hideEntity(plugin, indicator);
        }
        
        holograms.add(this);
    }

    public Hologram(Location location, Material material) {
        this(location);
        setHead(material);
    }

    public Hologram(Location location, Material material, String displayName) {
        this(location, material);
        indicator.setCustomName(displayName);
    }

    public void setHead(Material material) {
        ItemStack block = new ItemStack(material);
        EntityEquipment equip = item.getEquipment();
        equip.setHelmet(block);
        lastHeadMaterial = material;
    }

    // FIX: Require a Player parameter to reveal the entity ONLY to them
    public void showHologram(Player viewer) {
        setHead(lastHeadMaterial);
        indicator.setCustomNameVisible(true);
        
        JavaPlugin plugin = JavaPlugin.getPlugin(ReinforcementPlugin.class);
        viewer.showEntity(plugin, item);
        viewer.showEntity(plugin, indicator);
        viewers.add(viewer.getUniqueId());
        
        Bukkit.getScheduler().cancelTask(hideTimer);
        Bukkit.getScheduler().cancelTask(doneHideTimer);
        hidden = false;
    }

    // FIX: Hides the hologram from a specific player
    public void hideHologram(Player viewer) {
        JavaPlugin plugin = JavaPlugin.getPlugin(ReinforcementPlugin.class);
        
        if (viewer != null) {
            viewer.hideEntity(plugin, item);
            viewer.hideEntity(plugin, indicator);
            viewers.remove(viewer.getUniqueId());
        }

        // Only run the shrink animation and fully shut down if NO ONE is looking at it anymore
        if (viewers.isEmpty()) {
            hideTimer = Bukkit.getScheduler().scheduleSyncRepeatingTask(plugin, () -> {
                if (item == null) return;
                setPositionRelative(originOffset.clone().multiply(0.1f));
            }, 0, 1);

            doneHideTimer = Bukkit.getScheduler().scheduleSyncDelayedTask(plugin, () -> {
                if (item == null) return;
                Bukkit.getScheduler().cancelTask(hideTimer);
                EntityEquipment entityEquipment = item.getEquipment();
                entityEquipment.setHelmet(null);
                indicator.setCustomNameVisible(false);
                originOffset = new Vector(0, 0, 0);
                hidden = true;
            }, 4);
        }
    }

    public void hideHologramDelayed(Player viewer) {
        JavaPlugin plugin = JavaPlugin.getPlugin(ReinforcementPlugin.class);
        delayHideTimer = Bukkit.getScheduler().scheduleSyncDelayedTask(plugin, () -> hideHologram(viewer), 40);
    }

    public void cancelHideDelayed() {
        Bukkit.getScheduler().cancelTask(delayHideTimer);
    }

    public void setPositionRelative(Vector offset) {
        Location destinationLocation = origin.clone();
        destinationLocation.add(offset);
        
        if (origin.clone().subtract(destinationLocation).toVector().lengthSquared() > 0) {
            destinationLocation.setDirection(origin.clone().subtract(destinationLocation).toVector());
        }
        item.teleport(destinationLocation);
        
        Location indicatorLocation = destinationLocation.clone();
        indicatorLocation.add(offset.clone().multiply(1.5f));
        indicatorLocation.add(indicatorOffset);
        indicator.teleport(indicatorLocation);
        
        originOffset = offset;
    }

    public void destroyHologram() {
        if (item != null) item.remove();
        if (indicator != null) indicator.remove();
        item = null;
        indicator = null;
        viewers.clear();
    }

    public boolean getVisible() {
        return !hidden;
    }

    public void setText(String text) {
        if (indicator != null) {
            indicator.setCustomName(text);
            indicator.setCustomNameVisible(!hidden);
        }
    }

    private void purgeGhostEntities() {
        if (origin == null || origin.getWorld() == null) return;
        
        // FIX: Force the chunk to load so the server can actually see the ghost entities on startup
        if (!origin.getChunk().isLoaded()) {
            origin.getChunk().load();
        }
        
        for (org.bukkit.entity.Entity e : origin.getWorld().getNearbyEntities(origin, 0.5, 2.0, 0.5)) {
            if (e instanceof org.bukkit.entity.ArmorStand) {
                org.bukkit.entity.ArmorStand as = (org.bukkit.entity.ArmorStand) e;
                if (!as.isVisible() && as.isMarker()) {
                    as.remove();
                }
            }
        }
    }

    public static List<Hologram> getHolograms() {
        return holograms;
    }
}