package dev.theycreeper.murdermystery.model;

import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

public class ItemDisplayCollideEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private final ItemDisplay itemDisplay;
    private boolean cancelled;

    public ItemDisplayCollideEvent(Player player, ItemDisplay itemDisplay) {
        this.player = player;
        this.itemDisplay = itemDisplay;
    }

    public Player getPlayer() {
        return player;
    }

    public ItemDisplay getItemDisplay() {
        return itemDisplay;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        this.cancelled = cancel;
    }

    @NotNull
    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
