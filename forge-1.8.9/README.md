# NickShower (Forge 1.8.9)

NickShower is a client-side Forge mod for Minecraft 1.8.9. It registers
`/uuid <player name|uuid>` (also `/profile`) and displays the profile's current
name and UUID using Mojang's profile services. The lookup runs off the client
thread so a slow network response does not freeze the game.

Run the command with a player's name to find their UUID, or with a UUID to find
the current name associated with that UUID. Internet access to Mojang's profile
services is required.

Build with JDK 8 using the included Gradle 2.14.1 wrapper:

```sh
./gradlew setupDecompWorkspace build
```

The compiled mod jar is written to `build/libs/`.
t