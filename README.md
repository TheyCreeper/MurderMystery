# MurderMystery

## MiniGameManager integration

Install PartyLib, MiniGameManager and MurderMystery on the same Paper server.
MurderMystery registers the game ID `murdermystery` automatically.
Configure their shared database in `plugins/PartyLib/config.yml`. Existing
MurderMystery databases must be backed up and migrated into that database;
the plugin's old MySQL settings are no longer used.

1. In MiniGameManager, run `/addgame murdermystery`, then
   `/addmap murdermystery <map-name>` and `/editmap murdermystery <map-name>`.
2. In that original map world, build the map and use `/mmnew <map-name>` to
   save its MurderMystery zone, lobby spawn, gold areas, and off-limits blocks.
   The names must match, and the zone must describe the original map world:
   its coordinates are applied to the manager's world copy.
3. Use `/savexit` after saving the map. Players join with
   `/queue murdermystery`. Players wait at the MurderMystery lobby spawn with
   a queue scoreboard; `/queue leave` returns a player to their previous location.
   MiniGameManager controls the countdown through its
   `queue-countdown-seconds` setting. MurderMystery's `min-player` setting
   controls the minimum (at least two), and the maximum is 16. Only one
   MurderMystery game can run at a time.

Manage parties with PartyLib's `/party` commands. MiniGameManager queues all
members of the invoking player's PartyLib party. `/mmstop` stops the current
MurderMystery game. Manual map selection, `/mmstart`, WorldEdit schematic
copying and cross-server transfers are no longer supported.

For local development, this project's composite Gradle build expects
`../MiniGameManager` and its `../PartyLib` sibling.

Open MurderMystery in IntelliJ IDEA and refresh the Gradle project so that all
three builds are imported. In the Gradle tool window, right-click `runServer`
and choose **Debug**. The task builds and installs PartyLib and MiniGameManager
before starting Paper, and run-paper loads MurderMystery's JAR. Breakpoints in
all three projects can then be used in the same debug session. Remove older
copies of these plugins from `run/plugins` if their JAR filenames change.

## Map editing

Use `/mmnew <map>` to create a map, or `/mmedit <map>` to edit an existing
one. The editor displays the saved map and gold-area boundaries and loads its
barriers. Use the menu tools to change them; green wool saves, and red wool
cancels. Your inventory, game mode, and location are restored when editing
ends. Only one map can be edited at a time, and games cannot start while an
editor is active. Saving stores only the game-specific map settings; the
world itself is managed and copied by MiniGameManager. Gold areas and
off-limits blocks must be inside the map boundaries, and their database
coordinates are stored as offsets from the map's first corner.

Existing absolute gold and off-limits coordinates are not migrated and cannot
be loaded in the new format; recreate those map entries before using them.

Existing databases must be reset or migrated before use: the old `map_scheme`
table may reference location rows that are now managed independently. This
plugin no longer creates, uses, migrates or deletes the legacy schematic and
pending-transfer tables.

## Gameplay

Stopping a game with `/mmstop` restores participants' saved inventories, game
modes, and locations. Players who disconnect during a game are restored too.
At the start of a game, players are spread deterministically across distinct
safe locations in the gold areas, one block above each area's first corner.
Large areas are sampled first for faster startup; if the sample does not contain
enough safe locations, the remaining columns are searched too.
Locations need safe floors and headroom, but do not require a roof. The game
cannot start without enough suitable locations for every player. The search is
limited to 100,000 gold-area columns (including
overlaps), so larger areas must be reduced before starting.

Detectives and innocents can shoot the murderer with a bow to win. Shooting an
innocent or detective eliminates both the shooter and their teammate.
Detectives regain an arrow five seconds after each shot, with an action bar
countdown; innocents with bows do not regain arrows this way.
