# FTB Quests AE2 Bridge (Forge 1.20.1)

FTB Quests item tasks also count items stored in your **Applied Energistics 2** network, not only your inventory.

- **Open any ME terminal** and its network is counted right away (and every 5 s while it stays open).
- Or carry a **linked wireless terminal** (AE2 or ae2wtlib) while in range of a Wireless Access Point - counted every 5 s.
- Progress = inventory + network, only ever goes up, and applies to the whole FTB party.
- Read-only: nothing is taken from the network. Tasks with `consume_items` are unchanged.
- `/ftbqae2bridge check` forces a check.

Made for Monifactory 0.14.0. Needs Forge 1.20.1, FTB Quests 2001.4.x and AE2 15.4.x.

## Install

Put the jar in the `mods` folder of the server (players don't need it) or of your game for single player.
Back up `world/ftbquests` first: tasks already satisfied by your ME system complete at once.

## Build

With JDK 17: `gradlew build` → `build/libs/ftbqae2bridge-1.0.0.jar`.
