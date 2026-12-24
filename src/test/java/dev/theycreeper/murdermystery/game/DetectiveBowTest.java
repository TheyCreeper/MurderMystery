package dev.theycreeper.murdermystery.game;

import dev.theycreeper.murdermystery.MurderMystery;
import dev.theycreeper.miniGameManager.utils.PlayerStateChanger;
import dev.theycreeper.murdermystery.model.FakePlayer;
import dev.theycreeper.murdermystery.manager.CorpseManager;
import dev.theycreeper.murdermystery.utils.PlayerStateChangerMM;
import dev.theycreeper.murdermystery.model.MurderMysteryGame;
import dev.theycreeper.murdermystery.model.MurderMysteryZone;
import dev.theycreeper.murdermystery.model.PlayerState;
import dev.theycreeper.murdermystery.model.PlayerType;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DetectiveBowTest {
    @Test
    void detectiveDeathDropsOneBowAndOnlyLivingInnocentCanPickItUp() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
             MockedStatic<MurderMystery> instance = mockStatic(MurderMystery.class);
             MockedStatic<PlayerStateChangerMM> states = mockStatic(PlayerStateChangerMM.class);
             MockedStatic<PlayerStateChanger> sharedStates = mockStatic(PlayerStateChanger.class)) {
            MurderMystery plugin = mock(MurderMystery.class);
            CorpseManager corpses = mock(CorpseManager.class);
            FakePlayer corpse = mock(FakePlayer.class);
            when(corpse.getUuid()).thenReturn(UUID.randomUUID());
            when(corpses.spawn(any(Player.class))).thenReturn(corpse);
            when(plugin.getCorpseManager()).thenReturn(corpses);
            instance.when(MurderMystery::getInstance).thenReturn(plugin);
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of());

            World world = mock(World.class);
            Location location = new Location(world, 1, 2, 3);
            Player detective = player(world, location);
            Player murderer = player(world, location);
            Player deadInnocent = player(world, location);
            Player innocent = player(world, location);
            MurderMysteryZone zone = new MurderMysteryZone();
            zone.setLobbySpawnPoint(location);
            MurderMysteryGame game = spy(new MurderMysteryGame(zone));
            for (Player player : List.of(detective, murderer, deadInnocent, innocent)) game.addPlayer(player);
            game.getMmPlayer(detective).setPlayerType(PlayerType.detective);
            game.getMmPlayer(murderer).setPlayerType(PlayerType.murderer);
            game.getMmPlayer(deadInnocent).setPlayerState(PlayerState.dead);
            ItemDisplay bow = mock(ItemDisplay.class);
            UUID detectiveId = detective.getUniqueId();
            doReturn(bow).when(game).spawnDetectiveBow(location, detectiveId);

            game.killPlayer(detective);
            game.killPlayer(detective);

            assertEquals(PlayerState.dead, game.getPlayerState(detective));
            assertEquals(PlayerType.innocent, game.getPlayerType(detective));
            verify(game).spawnDetectiveBow(location, detectiveId);
            verify(corpses).spawn(detective);
            sharedStates.verify(() -> PlayerStateChanger.spectatePlayer(detective));
            verify(detective.getInventory()).remove(Material.BOW);
            verify(detective.getInventory()).remove(Material.ARROW);
            assertFalse(game.giveBowIfLocValid(detective, bow));
            assertFalse(game.giveBowIfLocValid(murderer, bow));
            assertFalse(game.giveBowIfLocValid(deadInnocent, bow));
            assertFalse(game.giveBowIfLocValid(innocent, mock(ItemDisplay.class)));
            verify(bow, never()).remove();

            assertTrue(game.giveBowIfLocValid(innocent, bow));
            assertEquals(PlayerType.detective, game.getPlayerType(innocent));
            verify(bow).remove();
            assertFalse(game.giveBowIfLocValid(innocent, bow));
        }
    }

    private Player player(World world, Location location) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getWorld()).thenReturn(world);
        when(player.getLocation()).thenReturn(location);
        when(player.getInventory()).thenReturn(mock(PlayerInventory.class));
        return player;
    }
}
