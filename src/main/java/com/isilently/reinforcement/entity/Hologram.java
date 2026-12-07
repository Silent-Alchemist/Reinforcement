package com.isilently.reinforcement.entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.isilently.reinforcement.ReinforcementPlugin;

public class Hologram {

    private static final float REINFORCEMENT_ITEM_SCALE = 0.6f;
    protected static List<Hologram> holograms = new ArrayList<>();
    private static final Set<UUID> hologramEntityIds = new HashSet<>();

    ArmorStand item;
    private final java.util.Map<UUID, ArmorStand> indicators = new java.util.HashMap<>();
    private final Map<UUID, ItemDisplay> itemDisplays = new HashMap<>();
    private final Map<UUID, Integer> viewerFormats = new HashMap<>();
    private final Map<UUID, Vector> viewerOffsets = new HashMap<>();
    private final Map<UUID, Boolean> viewerMaterialVisibility = new HashMap<>();
    Location origin;
    private final Location itemDisplayOrigin;
    Material lastHeadMaterial;
    private Map<Integer, String> textVariants = new HashMap<>();
    private boolean refreshOnNextShow;
    Vector originOffset = new Vector(0, -0.2f, 0);
    Vector indicatorOffset = new Vector(0, 1.15f, 0);
    
    private final java.util.Map<UUID, Integer> delayHideTimers = new java.util.HashMap<>();
    private final Map<UUID, BukkitTask> hideAnimationTasks = new HashMap<>();
    private final Map<UUID, Entity> animatedItems = new HashMap<>();
    boolean hidden = true;
    
    private Set<UUID> viewers = new HashSet<>();
        
    public Hologram(Location location) {
        Location dest = location.clone().add(0.5f, -1.225f, 0.5f);
        origin = dest;
        itemDisplayOrigin = location.clone().add(0.5, 0.5, 0.5);
        purgeGhostEntities();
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

        for (UUID viewerId : new HashSet<>(hideAnimationTasks.keySet())) {
            cancelHideAnimation(viewerId);
        }
        if (item != null) {
            hologramEntityIds.remove(item.getUniqueId());
            if (item.isValid()) item.remove();
        }
        for (ArmorStand indicator : indicators.values()) {
            hologramEntityIds.remove(indicator.getUniqueId());
            if (indicator.isValid()) indicator.remove();
        }
        for (ItemDisplay itemDisplay : itemDisplays.values()) {
            hologramEntityIds.remove(itemDisplay.getUniqueId());
            if (itemDisplay.isValid()) itemDisplay.remove();
        }
        indicators.clear();
        itemDisplays.clear();
        viewerFormats.clear();
        viewerOffsets.clear();
        viewerMaterialVisibility.clear();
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
        EntityEquipment equip = item.getEquipment();
        equip.setHelmet(material.isBlock() ? new ItemStack(material) : null);
        lastHeadMaterial = material;
        if (material.isBlock()) {
            for (ItemDisplay itemDisplay : itemDisplays.values()) {
                hologramEntityIds.remove(itemDisplay.getUniqueId());
                if (itemDisplay.isValid()) itemDisplay.remove();
            }
            itemDisplays.clear();
        } else {
            for (ItemDisplay itemDisplay : itemDisplays.values()) {
                if (itemDisplay.isValid()) itemDisplay.setItemStack(new ItemStack(material));
            }
        }
    }

    public void showHologram(Player viewer) {
        showHologram(viewer, 0);
    }

    public void showHologram(Player viewer, boolean showGroup) {
        showHologram(viewer, showGroup ? 1 : 0);
    }

    public void showHologram(Player viewer, int format) {
        showHologram(viewer, format, true);
    }

    public void showHologram(Player viewer, int format, boolean showMaterial) {
        cancelHideDelayed(viewer);
        cancelHideAnimation(viewer.getUniqueId());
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
        viewerMaterialVisibility.put(viewer.getUniqueId(), showMaterial);
        indicator.setCustomName(textVariants.getOrDefault(format, textVariants.getOrDefault(0, "")));
        indicator.setCustomNameVisible(true);

        if (showMaterial) showMaterialForViewer(viewer);
        else hideMaterialForViewer(viewer);
        JavaPlugin plugin = JavaPlugin.getPlugin(ReinforcementPlugin.class);
        viewer.showEntity(plugin, indicator);
        viewers.add(viewer.getUniqueId());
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

    private ItemDisplay spawnItemDisplay(Player viewer) {
        JavaPlugin plugin = JavaPlugin.getPlugin(ReinforcementPlugin.class);
        ItemDisplay itemDisplay = itemDisplayOrigin.getWorld().spawn(itemDisplayOrigin, ItemDisplay.class,
                display -> {
                    display.setItemStack(new ItemStack(lastHeadMaterial));
                    display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                    display.setBillboard(Display.Billboard.FIXED);
                    display.setTransformation(new Transformation(
                            new Vector3f(),
                            new Quaternionf(),
                            new Vector3f(REINFORCEMENT_ITEM_SCALE),
                            new Quaternionf()));
                    display.setInvulnerable(true);
                    display.setPersistent(false);
                });
        hologramEntityIds.add(itemDisplay.getUniqueId());
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.getUniqueId().equals(viewer.getUniqueId())) {
                player.hideEntity(plugin, itemDisplay);
            }
        }
        viewer.showEntity(plugin, itemDisplay);
        return itemDisplay;
    }

    private void showMaterialForViewer(Player viewer) {
        JavaPlugin plugin = JavaPlugin.getPlugin(ReinforcementPlugin.class);
        if (lastHeadMaterial == null || lastHeadMaterial.isBlock()) {
            viewer.showEntity(plugin, item);
            return;
        }

        viewer.hideEntity(plugin, item);
        UUID viewerId = viewer.getUniqueId();
        ItemDisplay itemDisplay = itemDisplays.get(viewerId);
        if (itemDisplay == null || !itemDisplay.isValid()) {
            itemDisplay = spawnItemDisplay(viewer);
            itemDisplays.put(viewerId, itemDisplay);
        }
        itemDisplay.setItemStack(new ItemStack(lastHeadMaterial));
        Vector offset = viewerOffsets.get(viewerId);
        if (offset != null) setItemDisplayPosition(itemDisplay, offset);
        viewer.showEntity(plugin, itemDisplay);
    }

    private void hideMaterialForViewer(Player viewer) {
        JavaPlugin plugin = JavaPlugin.getPlugin(ReinforcementPlugin.class);
        viewer.hideEntity(plugin, item);
        ItemDisplay itemDisplay = itemDisplays.remove(viewer.getUniqueId());
        if (itemDisplay != null) {
            viewer.hideEntity(plugin, itemDisplay);
            hologramEntityIds.remove(itemDisplay.getUniqueId());
            if (itemDisplay.isValid()) itemDisplay.remove();
        }
    }

    private void setItemDisplayPosition(ItemDisplay itemDisplay, Vector faceOffset) {
        if (faceOffset.lengthSquared() == 0) return;
        Vector faceNormal = faceOffset.clone().normalize();
        Location itemLocation = itemDisplayOrigin.clone().add(faceNormal.clone().multiply(0.6));
        itemLocation.setDirection(faceNormal);
        itemDisplay.teleport(itemLocation);
    }

    public static void updateMaterialVisibility(Player viewer, boolean showMaterial) {
        for (Hologram hologram : new ArrayList<>(holograms)) {
            UUID viewerId = viewer.getUniqueId();
            if (!hologram.viewers.contains(viewerId)) continue;

            boolean wasHiding = hologram.hideAnimationTasks.containsKey(viewerId);
            hologram.cancelHideAnimation(viewerId);
            hologram.viewerMaterialVisibility.put(viewerId, showMaterial);
            if (showMaterial) hologram.showMaterialForViewer(viewer);
            else hologram.hideMaterialForViewer(viewer);
            if (wasHiding) hologram.hideHologramDelayed(viewer);
        }
    }

    public void hideHologram(Player viewer) {
        if (viewer == null) {
            for (UUID viewerId : new HashSet<>(viewers)) {
                Player activeViewer = Bukkit.getPlayer(viewerId);
                if (activeViewer != null) startHideAnimation(activeViewer);
            }
            return;
        }

        cancelHideDelayed(viewer);
        startHideAnimation(viewer);
    }

    public void hideFrom(Player viewer) {
        JavaPlugin plugin = JavaPlugin.getPlugin(ReinforcementPlugin.class);
        cancelHideAnimation(viewer.getUniqueId());
        cancelHideDelayed(viewer);
        if (item != null && item.isValid()) {
            viewer.hideEntity(plugin, item);
        }
        for (ItemDisplay visibleItemDisplay : itemDisplays.values()) {
            if (visibleItemDisplay.isValid()) viewer.hideEntity(plugin, visibleItemDisplay);
        }
        ItemDisplay itemDisplay = itemDisplays.remove(viewer.getUniqueId());
        if (itemDisplay != null) {
            viewer.hideEntity(plugin, itemDisplay);
            hologramEntityIds.remove(itemDisplay.getUniqueId());
            if (itemDisplay.isValid()) itemDisplay.remove();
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
        viewerOffsets.remove(viewer.getUniqueId());
        viewerMaterialVisibility.remove(viewer.getUniqueId());
        if (viewers.isEmpty()) {
            clearSharedItem();
        }
    }

    public void hideHologramDelayed(Player viewer) {
        JavaPlugin plugin = JavaPlugin.getPlugin(ReinforcementPlugin.class);
        cancelHideDelayed(viewer);
        int taskId = Bukkit.getScheduler().scheduleSyncDelayedTask(plugin, () -> hideHologram(viewer), 40);
        delayHideTimers.put(viewer.getUniqueId(), taskId);
    }

    public void refreshHideDelayForViewers() {
        for (UUID viewerId : new HashSet<>(delayHideTimers.keySet())) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer != null && viewer.isOnline()) {
                hideHologramDelayed(viewer);
            } else {
                Integer taskId = delayHideTimers.remove(viewerId);
                if (taskId != null) Bukkit.getScheduler().cancelTask(taskId);
            }
        }

        for (UUID viewerId : new HashSet<>(hideAnimationTasks.keySet())) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer == null || !viewer.isOnline()) continue;

            int format = viewerFormats.getOrDefault(viewerId, 0);
            boolean showMaterial = viewerMaterialVisibility.getOrDefault(viewerId, true);
            cancelHideAnimation(viewerId);
            showHologram(viewer, format, showMaterial);
            hideHologramDelayed(viewer);
        }
    }

    public void cancelHideDelayed(Player viewer) {
        Integer taskId = delayHideTimers.remove(viewer.getUniqueId());
        if (taskId != null) Bukkit.getScheduler().cancelTask(taskId);
    }

    private void startHideAnimation(Player viewer) {
        UUID viewerId = viewer.getUniqueId();
        if (!viewers.contains(viewerId)) return;

        cancelHideAnimation(viewerId);
        if (item == null || !item.isValid() || lastHeadMaterial == null) {
            hideFrom(viewer);
            return;
        }
        if (!viewerMaterialVisibility.getOrDefault(viewerId, true)) {
            hideFrom(viewer);
            return;
        }

        Location start;
        Location destination;
        Entity animatedItem;
        if (!lastHeadMaterial.isBlock()) {
            ItemDisplay itemDisplay = itemDisplays.remove(viewerId);
            if (itemDisplay == null || !itemDisplay.isValid()) {
                hideFrom(viewer);
                return;
            }
            start = itemDisplay.getLocation().clone();
            destination = itemDisplayOrigin.clone();
            animatedItem = itemDisplay;
        } else {
            start = item.getLocation().clone();
            destination = origin.clone();
            animatedItem = spawnAnimatedItem(viewer, start);
        }
        viewer.hideEntity(JavaPlugin.getPlugin(ReinforcementPlugin.class), item);
        animatedItems.put(viewerId, animatedItem);

        BukkitRunnable animation = new BukkitRunnable() {
            private int ticks;

            @Override
            public void run() {
                if (!viewer.isOnline() || !animatedItem.isValid()) {
                    finishHideAnimation(viewerId, animatedItem);
                    cancel();
                    return;
                }

                double progress = Math.min(1, ++ticks / 6.0);
                double easedProgress = progress * progress;
                Location next = start.clone().add(
                        destination.clone().subtract(start).multiply(easedProgress));
                animatedItem.teleport(next);

                if (ticks >= 6) {
                    finishHideAnimation(viewerId, animatedItem);
                    cancel();
                }
            }
        };
        hideAnimationTasks.put(viewerId, animation.runTaskTimer(
                JavaPlugin.getPlugin(ReinforcementPlugin.class), 0L, 1L));
    }

    private ArmorStand spawnAnimatedItem(Player viewer, Location location) {
        JavaPlugin plugin = JavaPlugin.getPlugin(ReinforcementPlugin.class);
        ArmorStand animatedItem = origin.getWorld().spawn(location, ArmorStand.class, armorStand -> {
            armorStand.setGravity(false);
            armorStand.setCanPickupItems(false);
            armorStand.setVisible(false);
            armorStand.setSilent(true);
            armorStand.setInvulnerable(true);
            armorStand.setMarker(true);
            armorStand.setPersistent(false);
            armorStand.setMetadata("isMarker", new FixedMetadataValue(plugin, true));
            armorStand.getEquipment().setHelmet(new ItemStack(lastHeadMaterial));
        });
        hologramEntityIds.add(animatedItem.getUniqueId());
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.getUniqueId().equals(viewer.getUniqueId())) {
                player.hideEntity(plugin, animatedItem);
            }
        }
        viewer.showEntity(plugin, animatedItem);
        return animatedItem;
    }

    private void finishHideAnimation(UUID viewerId, Entity animatedItem) {
        hideAnimationTasks.remove(viewerId);
        animatedItems.remove(viewerId);
        removeAnimatedItem(animatedItem);
        ArmorStand indicator = indicators.remove(viewerId);
        if (indicator != null) {
            hologramEntityIds.remove(indicator.getUniqueId());
            if (indicator.isValid()) indicator.remove();
        }
        viewers.remove(viewerId);
        viewerFormats.remove(viewerId);
        viewerOffsets.remove(viewerId);
        viewerMaterialVisibility.remove(viewerId);
        if (viewers.isEmpty()) clearSharedItem();
    }

    private void cancelHideAnimation(UUID viewerId) {
        BukkitTask task = hideAnimationTasks.remove(viewerId);
        if (task != null) task.cancel();
        Entity animatedItem = animatedItems.remove(viewerId);
        if (animatedItem != null) removeAnimatedItem(animatedItem);
    }

    private void removeAnimatedItem(Entity animatedItem) {
        hologramEntityIds.remove(animatedItem.getUniqueId());
        if (animatedItem.isValid()) animatedItem.remove();
    }

    private void clearSharedItem() {
        setPositionRelative(new Vector(0, 0, 0));
        if (item != null && item.isValid()) {
            EntityEquipment equipment = item.getEquipment();
            if (equipment != null) equipment.setHelmet(null);
        }
        originOffset = new Vector(0, 0, 0);
        hidden = true;
    }

    public void setPositionRelative(Vector offset) {
        Location destinationLocation = origin.clone().add(offset);
        if (item != null && item.isValid()) {
            if (origin.clone().subtract(destinationLocation).toVector().lengthSquared() > 0) {
                destinationLocation.setDirection(origin.clone().subtract(destinationLocation).toVector());
            }
            item.teleport(destinationLocation);
        }

        for (ArmorStand indicator : indicators.values()) {
            if (!indicator.isValid()) continue;
            Location indicatorLocation = destinationLocation.clone();
            indicatorLocation.add(offset.clone().multiply(1.5f));
            indicatorLocation.add(indicatorOffset);
            indicator.teleport(indicatorLocation);
        }
        originOffset = offset.clone();
    }

    public void setPositionRelative(Vector offset, Player viewer) {
        UUID viewerId = viewer.getUniqueId();
        viewerOffsets.put(viewerId, offset.clone());

        if (lastHeadMaterial == null || lastHeadMaterial.isBlock()) {
            Location destinationLocation = origin.clone().add(offset);
            if (item != null && item.isValid()) {
                if (origin.clone().subtract(destinationLocation).toVector().lengthSquared() > 0) {
                    destinationLocation.setDirection(origin.clone().subtract(destinationLocation).toVector());
                }
                item.teleport(destinationLocation);
            }
        } else {
            ItemDisplay itemDisplay = itemDisplays.get(viewerId);
            if (itemDisplay != null && itemDisplay.isValid()) {
                setItemDisplayPosition(itemDisplay, offset);
            }
        }

        for (Map.Entry<UUID, ArmorStand> entry : indicators.entrySet()) {
            ArmorStand indicator = entry.getValue();
            if (!indicator.isValid()) continue;
            Vector indicatorFaceOffset = viewerOffsets.getOrDefault(entry.getKey(), offset);
            Location indicatorLocation = origin.clone().add(indicatorFaceOffset)
                    .add(indicatorFaceOffset.clone().multiply(1.5f)).add(indicatorOffset);
            indicator.teleport(indicatorLocation);
        }
        originOffset = offset.clone();
    }

    public void destroyHologram() {
        for (int taskId : delayHideTimers.values()) {
            Bukkit.getScheduler().cancelTask(taskId);
        }
        delayHideTimers.clear();
        for (UUID viewerId : new HashSet<>(hideAnimationTasks.keySet())) {
            cancelHideAnimation(viewerId);
        }
        if (item != null) {
            hologramEntityIds.remove(item.getUniqueId());
            item.remove();
        }
        for (ArmorStand indicator : indicators.values()) {
            hologramEntityIds.remove(indicator.getUniqueId());
            indicator.remove();
        }
        for (ItemDisplay itemDisplay : itemDisplays.values()) {
            hologramEntityIds.remove(itemDisplay.getUniqueId());
            itemDisplay.remove();
        }
        indicators.clear();
        itemDisplays.clear();
        viewerFormats.clear();
        viewerOffsets.clear();
        viewerMaterialVisibility.clear();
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