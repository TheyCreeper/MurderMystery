# MurderMystery

## Map editing

Use `/mmnew <map>` to create a map, or `/mmedit <map>` to edit an existing
one. The editor displays the saved map and gold-area boundaries and loads its
barriers. Use the menu tools to change them; green wool saves, and red wool
cancels. Your inventory, game mode, and location are restored when editing
ends. Only one map can be edited at a time, and games cannot start while an
editor is active. Saving stores the map data and its schematic together; if
either fails, neither update is committed.

Map editing is available only on origin servers. Gold areas and off-limits
blocks must be inside the map boundaries, and their database coordinates are
stored as offsets from the map's first corner. Destination servers resolve
those offsets against the pasted map.

Existing absolute gold and off-limits coordinates are not migrated and cannot
be loaded in the new format; recreate those map entries before using them.

On an origin server, `/mmupdatemaps <map>` copies the map scheme's saved
map boundaries from `map_zone` into the database as a schematic. On a
destination server, the command pastes it into the loaded world named `world`
over multiple ticks. Destination locations may have a null world UUID because
the destination server selects that world locally. The map scheme must already
exist, and WorldEdit must be installed. A failed or interrupted paste may leave
the world partially updated; rerunning the command pastes it again and may
duplicate entities from completed batches. Games and map editing are blocked
while a paste is running.

Back up the database before upgrading. The plugin migrates `map_scheme` to
remove the origin corner columns; upgrade origin and destination servers
together when they share a database. SQLite migrations stop rather than discard
custom columns, indexes, or triggers on that table.

## Parties

- `/party invite <player>` creates a party if needed and invites an online player.
- `/party <player> [player...]` invites one or more online players. `/p` is an alias for `/party`.
- `/party accept <leader>` or `/party decline <leader>` responds to an invitation.
- `/party list` shows the leader and members; `/party leave` leaves the party.
- The leader can use `/party kick <player>` and `/party disband`.

Only the leader can invite players or start a party game with `/mmstart <map>`.
Party subcommands take precedence over player names; use `/party invite <player>`
to invite a player whose name matches a subcommand.
All current party members join; without a party, only the player starting the
game joins. The existing permission for `/mmstart` still applies.
Stopping a game with `/mmstop` restores participants' saved inventories, game
modes, and locations. Players who disconnect during a game are restored too.
At the start of a game, players are spread deterministically across distinct
safe locations in the gold areas, one block above each area's first corner.
Locations need safe floors, headroom and solid blocks overhead; covered outdoor
areas can also qualify. The game cannot start without enough suitable locations
for every player. The search is limited to 100,000 gold-area columns (including
overlaps), so larger areas must be reduced before starting.

Detectives and innocents can shoot the murderer with a bow to win. Shooting an
innocent or detective eliminates both the shooter and their teammate.
Detectives regain an arrow five seconds after each shot, with an action bar
countdown; innocents with bows do not regain arrows this way.

Players leave their parties when they disconnect. If the leader leaves or
disconnects, leadership passes to the longest-standing remaining member and
pending invitations are cancelled. Parties and invitations are not saved
across plugin restarts. Party changes after a game starts do not change that
game's participants.
