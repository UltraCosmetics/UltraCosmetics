package be.isach.ultracosmetics.listeners;

import be.isach.ultracosmetics.UltraCosmetics;
import be.isach.ultracosmetics.config.SettingsManager;
import be.isach.ultracosmetics.menu.MenuItemHandler;
import be.isach.ultracosmetics.util.ItemFactory;
import be.isach.ultracosmetics.util.SmartLogger;
import be.isach.ultracosmetics.util.UnmovableItemProvider;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCreativeEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;

public class UnmovableItemListener implements Listener {
    private final Set<UnmovableItemProvider> providers = ConcurrentHashMap.newKeySet();
    private final UltraCosmetics ultraCosmetics;

    public UnmovableItemListener(UltraCosmetics ultraCosmetics) {
        this.ultraCosmetics = ultraCosmetics;
        if (SettingsManager.getConfig().getBoolean("Menu-Item.Enabled")) {
            providers.add(new MenuItemHandler(ultraCosmetics));
        }
    }

    public void addProvider(UnmovableItemProvider provider) {
        providers.add(provider);
    }

    public void removeProvider(UnmovableItemProvider provider) {
        providers.remove(provider);
    }

    public boolean forEachProvider(Player player, Function<UnmovableItemProvider, Boolean> func) {
        boolean action = false;
        for (UnmovableItemProvider provider : providers) {
            if (provider.getPlayer() == null || provider.getPlayer() == player) {
                action |= func.apply(provider);
            }
        }
        return action;
    }

    public void forEachProviderWithItem(Player player, ItemStack stack, Consumer<UnmovableItemProvider> func,
                                        Runnable elseTracked) {
        boolean acted = forEachProvider(player, p -> {
            if (!p.itemMatches(stack)) {
                return false;
            }
            func.accept(p);
            return true;
        });
        if (!acted && ItemFactory.isMarked(stack)) {
            elseTracked.run();
        }
    }

    public boolean isImmovable(Player player, ItemStack itemStack) {
        // Can't really use lambda methods here since we want to return
        // when we've found the item.
        for (UnmovableItemProvider provider : providers) {
            if (provider.getPlayer() == null || provider.getPlayer() == player) {
                if (provider.itemMatches(itemStack)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean slotCheck(UnmovableItemProvider provider, int slot, Player player) {
        if (provider.getSlot() != slot) {
            provider.moveItem(slot, player);
            return false;
        }
        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onItemDrop(PlayerDropItemEvent event) {
        ItemStack item = event.getItemDrop().getItemStack();
        forEachProviderWithItem(event.getPlayer(), item, p -> {
            if (slotCheck(p, event.getPlayer().getInventory().getHeldItemSlot(), event.getPlayer())) {
                p.handleDrop(event);
            }
        }, () -> {
            event.setCancelled(true);
            ultraCosmetics.getScheduler()
                    .runAtEntityLater(event.getPlayer(), () -> event.getPlayer().getInventory().remove(item), 1);
        });
    }

    @SuppressWarnings("deprecation")
    @EventHandler
    public void cancelMove(InventoryClickEvent event) {
        Player player = (Player) event.getWhoClicked();
        boolean action = forEachProvider(player, p -> {
            if (p.itemMatches(event.getCurrentItem())) {
                slotCheck(p, event.getSlot(), player);
            } else if (event.getClick() == ClickType.NUMBER_KEY &&
                    p.itemMatches(player.getInventory().getItem(event.getHotbarButton()))) {
                slotCheck(p, event.getHotbarButton(), player);
            } else {
                return false;
            }
            event.setCancelled(true);
            player.updateInventory();
            p.handleClick(player);
            return true;
        });
        if (!action) {
            if (ItemFactory.isMarked(event.getCurrentItem())) {
                event.setCancelled(true);
                event.setCurrentItem(null);
                ultraCosmetics.getSmartLogger().write(SmartLogger.LogLevel.WARNING,
                        "Deleted untracked UC item from inventory of " + player.getName());
            }
            if (ItemFactory.isMarked(event.getCursor())) {
                event.setCancelled(true);
                event.setCursor(null);
                ultraCosmetics.getScheduler().runAtEntity(player, t -> player.updateInventory());
                ultraCosmetics.getSmartLogger().write(SmartLogger.LogLevel.WARNING,
                        "Deleted untracked UC item from inventory of " + player.getName());
            }
        }
    }

    @EventHandler
    public void cancelMove(InventoryCreativeEvent event) {
        Player player = (Player) event.getWhoClicked();
        forEachProvider(player, p -> {
            if (p.itemMatches(event.getCurrentItem())) {
                slotCheck(p, event.getSlot(), player);
            } else if (!p.itemMatches(event.getCursor())) {
                return false;
            }
            event.setCancelled(true);
            // Close the inventory because clicking again results in the event being handled client side
            player.closeInventory();
            p.handleClick(player);
            return true;
        });
    }

    @EventHandler
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        // Prevent losing the item when clicking on an entity.
        // This can happen in a number of different ways, so we just cancel the event unless it's a player,
        // because some gadgets target players and so clicking on a player may be useful.
        if (event.getRightClicked() instanceof Player) {
            return;
        }
        PlayerInventory inv = event.getPlayer().getInventory();
        ItemStack item = event.getHand() == EquipmentSlot.HAND ? inv.getItemInMainHand() : inv.getItemInOffHand();
        forEachProviderWithItem(event.getPlayer(), item, p -> {
            slotCheck(p, inv.getHeldItemSlot(), event.getPlayer());
            event.setCancelled(true);
        }, () -> {
            inv.remove(item);
            event.setCancelled(true);
        });
    }

    @EventHandler
    public void onPlayerInteractArmorStand(PlayerArmorStandManipulateEvent event) {
        // Not really sure why a separate listener is required here
        onPlayerInteractEntity(event);
    }

    @EventHandler
    public void onClick(PlayerInteractEvent event) {
        if (event.getAction() == Action.PHYSICAL || event.getItem() == null) {
            return;
        }
        PlayerInventory inv = event.getPlayer().getInventory();
        forEachProviderWithItem(event.getPlayer(), event.getItem(), p -> {
            if (slotCheck(p, inv.getHeldItemSlot(), event.getPlayer())) {
                p.handleInteract(event);
            }
        }, () -> {
            event.setCancelled(true);
            inv.remove(event.getItem());
            ultraCosmetics.getSmartLogger().write(SmartLogger.LogLevel.WARNING,
                    "Removed untracked UC item from inventory of " + event.getPlayer().getName());
        });
    }

    @EventHandler
    public void onPlayerSwapoffHand(PlayerSwapHandItemsEvent event) {
        boolean action = forEachProvider(event.getPlayer(), p -> {
            if (p.itemMatches(event.getMainHandItem()) || p.itemMatches(event.getOffHandItem())) {
                event.setCancelled(true);
                return true;
            }
            return false;
        });
        if (!action) {
            if (ItemFactory.isMarked(event.getMainHandItem())) {
                event.setMainHandItem(null);
                event.setCancelled(true);
            }
            if (ItemFactory.isMarked(event.getOffHandItem())) {
                event.setOffHandItem(null);
                event.setCancelled(true);
            }
        }
    }
}
