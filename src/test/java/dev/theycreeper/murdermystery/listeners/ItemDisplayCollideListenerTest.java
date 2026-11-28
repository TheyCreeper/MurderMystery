package dev.theycreeper.murdermystery.listeners;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.murdermystery.model.MurderMysteryGame;
import dev.theycreeper.murdermystery.manager.MMGameManager;
import dev.theycreeper.murdermystery.model.ItemDisplayCollideEvent;
import org.bukkit.Material;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ItemDisplayCollideListenerTest {
    @Test
    void rejectedBowPickupIsCancelledAndAcceptedPickupIsNot() {
        try (MockedStatic<MurderMystery> instance = mockStatic(MurderMystery.class)) {
            MurderMystery plugin = mock(MurderMystery.class);
            MMGameManager manager = mock(MMGameManager.class);
            MurderMysteryGame game = mock(MurderMysteryGame.class);
            Player player = mock(Player.class);
            ItemDisplay bow = mock(ItemDisplay.class);
            ItemStack item = mock(ItemStack.class);
            instance.when(MurderMystery::getInstance).thenReturn(plugin);
            when(plugin.getGameManager()).thenReturn(manager);
            when(manager.getPlayerGame(player)).thenReturn(game);
            when(bow.getItemStack()).thenReturn(item);
            when(item.getType()).thenReturn(Material.BOW);
            when(game.giveBowIfLocValid(player, bow)).thenReturn(false, true);
            ItemDisplayCollideListener listener = new ItemDisplayCollideListener();

            ItemDisplayCollideEvent rejected = new ItemDisplayCollideEvent(player, bow);
            listener.itemCollideEvent(rejected);
            assertTrue(rejected.isCancelled());

            ItemDisplayCollideEvent accepted = new ItemDisplayCollideEvent(player, bow);
            listener.itemCollideEvent(accepted);
            assertFalse(accepted.isCancelled());
        }
    }
}
