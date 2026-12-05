package com.isilently.reinforcement.entity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
    private static final Set<UUID> hologramEntityIds = new HashSet<>();

    ArmorStand item;
    private final java.util.Map<UUID, ArmorStand> indicators = new java.util.HashMap<>();
    private final Map<UUID, Integer> viewerFormats = new HashMap<>();
    Location origin;
    Material lastHeadMaterial;
    private Map<Integer, String> textVariants = new HashMap<>();
    private boolean refreshOnNextShow;
    // FIX: Lowered the base so items sit directly in the center of the block
    Vector originOffset = new Vector(0, -0.2f, 0);
    
    // FIX: Raised the text so it hovers cleanly above the item
    Vector indicatorOffset = new Vector(0, 1.15f, 0);
    
    int hideTimer;
    int doneHideTimer;
    private final java.util.Map<UUID, Integer> delayHideTimers = new java.util.HashMap<>();
    boolean hidden = true;
    
    // Tracks the specific players who are currently allowed to see this hologram
    private Set<UUID> viewers = new HashSet<>();
        
    public Hologram(Location location) {
        Location dest = location.clone().add(0.5f, -1.225f, 0.5f);
        origin = dest;
        purgeGhostEntities(); // NEW: Sweep for ghosts before spawning
        spawnEntities();

        holograms.add(this);
    }

    private void spawnEntities() {
        JavaPlugin plugin = JavaPlugin.getPlugin(ReinforcementPlugin.class);

        item = origin.getWorld().spawn(origin, ArmorStand.class, armorStand -> {
            armorStand.setGravity(false);
            armorStand.setCanPickupItems(false);
            armorStand.setVisible(false);
            armorStand.setSilent(true);
            armorStand.setInvulnerable(true);
            armorStand.setMarker(true);
            armorStand.setPersistent(false);
            armorStand.setMetadata("isMarker", new FixedMetadataValue(plugin, true));
        });

        hologramEntityIds.add(item.getUniqueId());
        
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.hideEntity(plugin, item);
        }
    }

    private void ensureEntities() {
        if (!refreshOnNextShow && item != null && item.isValid()) {
            return;
        }
        refreshOnNextShow = false;

        if (item != null) {
            hologramEntityIds.remove(item.getUniqueId());
            if (item.isValid()) item.remove();
        }
        for (ArmorStand indicator : indicators.values()) {
            hologramEntityIds.remove(indicator.getUniqueId());
            if (indicator.isValid()) indicator.remove();
        }
        indicators.clear();
        viewerFormats.clear();
        viewers.clear();
        item = null;

        purgeGhostEntities();
        spawnEntities();
        if (lastHeadMaterial != null) {
            setHead(lastHeadMaterial);
        }
    }

    public void refreshOnNextShow() {
        refreshOnNextShow = true;
    }

    public Hologram(Location location, Material material) {
        this(location);
        setHead(material);
    }

    public Hologram(Location location, Material material, String displayName) {
        this(location, material);
        setText(displayName);
    }

    public void setHead(Material material) {
        ItemStack block = new ItemStack(material);
        EntityEquipment equip = item.getEquipment();
        equip.setHelmet(block);
        lastHeadMaterial = material;
    }

    // FIX: Require a Player parameter to reveal the entity ONLY to them
    public void showHologram(Player viewer) {
        showHologram(viewer, 0);
    }

    public void showHologram(Player viewer, boolean showGroup) {
        showHologram(viewer, showGroup ? 1 : 0);
    }

    public void showHologram(Player viewer, int format) {
        ensureEntities();
        if (lastHeadMaterial != null) {
            setHead(lastHeadMaterial);
        }

        ArmorStand indicator = indicators.get(viewer.getUniqueId());
        if (indicator == null || !indicator.isValid()) {
            indicator = spawnIndicator(viewer);
            indicators.put(viewer.getUniqueId(), indicator);
        }
        viewerFormats.put(viewer.getUniqueId(), format);
        indicator.setCustomName(textVariants.getOrDefault(format, textVariants.getOrDefault(0, "")));
        indicator.setCustomNameVisible(true);

        JavaPlugin plugin = JavaPlugin.getPlugin(ReinforcementPlugin.class);
        viewer.showEntity(plugin, item);
        viewer.showEntity(plugin, indicator);
        viewers.add(viewer.getUniqueId());
        
        Bukkit.getScheduler().cancelTask(hideTimer);
        Bukkit.getScheduler().cancelTask(doneHideTimer);
        hidden = false;
    }

    private ArmorStand spawnIndicator(Player viewer) {
        JavaPlugin plugin = JavaPlugin.getPlugin(ReinforcementPlugin.class);
        ArmorStand indicator = origin.getWorld().spawn(origin.clone().add(indicatorOffset), ArmorStand.class,
                armorStand -> {
                    armorStand.setGravity(false);
                    armorStand.setCanPickupItems(false);
                    armorStand.setVisible(false);
                    armorStand.setSilent(true);
                    armorStand.setInvulnerable(true);
                    armorStand.setMarker(true);
                    armorStand.setPersistent(false);
                    armorStand.setMetadata("isMarker", new FixedMetadataValue(plugin, true));
                });
        hologramEntityIds.add(indicator.getUniqueId());
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.getUniqueId().equals(viewer.getUniqueId())) {
                player.hideEntity(plugin, indicator);
            }
        }
        viewer.showEntity(plugin, indicator);
        return indicator;
    }

    // FIX: Hides the hologram from a specific player
    public void hideHologram(Player viewer) {
        JavaPlugin plugin = JavaPlugin.getPlugin(ReinforcementPlugin.class);
        
        if (viewer != null) {
            cancelHideDelayed(viewer);
            hideFrom(viewer);
        }

        // Only run the shrink animation and fully shut down if NO ONE is looking at it anymore
        if (viewers.isEmpty()) {
            Bukkit.getScheduler().cancelTask(hideTimer);
            Bukkit.getScheduler().cancelTask(doneHideTimer);
            hideTimer = Bukkit.getScheduler().scheduleSyncRepeatingTask(plugin, () -> {
                if (item == null) return;
                setPositionRelative(originOffset.clone().multiply(0.1f));
            }, 0, 1);

            doneHideTimer = Bukkit.getScheduler().scheduleSyncDelayedTask(plugin, () -> {
                if (item == null || !item.isValid()) {
                    Bukkit.getScheduler().cancelTask(hideTimer);
                    hidden = true;
                    return;
                }
                Bukkit.getScheduler().cancelTask(hideTimer);
                EntityEquipment entityEquipment = item.getEquipment();
                entityEquipment.setHelmet(null);
                originOffset = new Vector(0, 0, 0);
                hidden = true;
            }, 4);
        }
    }

    public void hideFrom(Player viewer) {
        JavaPlugin plugin = JavaPlugin.getPlugin(ReinforcementPlugin.class);
        cancelHideDelayed(viewer);
        if (item != null && item.isValid()) {
            viewer.hideEntity(plugin, item);
        }
        for (ArmorStand indicator : indicators.values()) {
            if (indicator.isValid()) viewer.hideEntity(plugin, indicator);
        }
        ArmorStand indicator = indicators.remove(viewer.getUniqueId());
        if (indicator != null) {
            hologramEntityIds.remove(indicator.getUniqueId());
            if (indicator.isValid()) indicator.remove();
        }
        viewers.remove(viewer.getUniqueId());
        viewerFormats.remove(viewer.getUniqueId());
    }

    public void hideHologramDelayed(Player viewer) {
        JavaPlugin plugin = JavaPlugin.getPlugin(ReinforcementPlugin.class);
        cancelHideDelayed(viewer);
        int taskId = Bukkit.getScheduler().scheduleSyncDelayedTask(plugin, () -> hideHologram(viewer), 40);
        delayHideTimers.put(viewer.getUniqueId(), taskId);
    }

    public void cancelHideDelayed(Player viewer) {
        Integer taskId = delayHideTimers.remove(viewer.getUniqueId());
        if (taskId != null) Bukkit.getScheduler().cancelTask(taskId);
    }

    public void setPositionRelative(Vector offset) {
        if (item == null || !item.isValid()) {
            return;
        }

        Location destinationLocation = origin.clone();
        destinationLocation.add(offset);
        
        if (origin.clone().subtract(destinationLocation).toVector().lengthSquared() > 0) {
            destinationLocation.setDirection(origin.clone().subtract(destinationLocation).toVector());
        }
        item.teleport(destinationLocation);
        
        for (ArmorStand indicator : indicators.values()) {
            if (!indicator.isValid()) continue;
            Location indicatorLocation = destinationLocation.clone();
            indicatorLocation.add(offset.clone().multiply(1.5f));
            indicatorLocation.add(indicatorOffset);
            indicator.teleport(indicatorLocation);
        }
        
        originOffset = offset;
    }

    public void destroyHologram() {
        Bukkit.getScheduler().cancelTask(hideTimer);
        Bukkit.getScheduler().cancelTask(doneHideTimer);
        for (int taskId : delayHideTimers.values()) {
            Bukkit.getScheduler().cancelTask(taskId);
        }
        delayHideTimers.clear();
        if (item != null) {
            hologramEntityIds.remove(item.getUniqueId());
            item.remove();
        }
        for (ArmorStand indicator : indicators.values()) {
            hologramEntityIds.remove(indicator.getUniqueId());
            indicator.remove();
        }
        indicators.clear();
        viewerFormats.clear();
        item = null;
        viewers.clear();
        holograms.remove(this);
    }

    public static void destroyAll() {
        for (Hologram hologram : new ArrayList<>(holograms)) {
            hologram.destroyHologram();
        }
    }

    public boolean getVisible() {
        return !hidden;
    }

    public void setText(String text) {
        setText(Map.of(0, text));
    }

    public void setText(String textWithoutGroup, String textWithGroup) {
        setText(Map.of(0, textWithoutGroup, 1, textWithGroup));
    }

    public void setText(Map<Integer, String> variants) {
        textVariants = new HashMap<>(variants);
        for (Map.Entry<UUID, ArmorStand> entry : indicators.entrySet()) {
            ArmorStand indicator = entry.getValue();
            if (!indicator.isValid()) continue;
            int format = viewerFormats.getOrDefault(entry.getKey(), 0);
            indicator.setCustomName(textVariants.getOrDefault(format, textVariants.getOrDefault(0, "")));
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
                if (!hologramEntityIds.contains(as.getUniqueId()) && !as.isVisible() && as.isMarker()) {
                    as.remove();
                }
            }
        }
    }

    public static List<Hologram> getHolograms() {
        return holograms;
    }
}