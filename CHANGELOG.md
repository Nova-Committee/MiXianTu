# MiXianTu 1.1

Minecraft 26.1.2 · NeoForge 26.1.2.130+ · Java 25

## Highlights

- Added a shared free-flight API for players, NPCs and other living entities. Integrations can grant temporary access, check regional permissions, apply speed and altitude limits, charge upkeep and handle controlled descent.
- Added an entity-free cultivation API. Look up realms, minor stages and progress from cumulative experience, and inspect breakthrough requirements without spending resources or triggering a tribulation.
- Fixed a flight issue that could cause a player to fall after a client stall.

## Improvements and fixes

- Realm queries now reuse a cumulative experience index for each aura until the registry cache reloads.
- Improved compatibility with older formation ownership data and UUIDs stored as strings for flying swords and storm clouds.
- Updated held-item lookups on data reload and removed the prefilled test ID from the secret realm editor.

## Upgrading from 1.0.4

- Update Saturn to 1.7.0 or newer. Install Jupiter and ApricityUI separately. NPCOverhaul remains optional.
- Update both client and server. Back up your world before upgrading.

## For addon developers

- **Breaking change** — Replace the first parameter of `FlightAltitude.ceiling` with `LivingEntity` and recompile custom altitude implementations and direct callers. Built-in altitude datapacks need no changes.
- Use `FreeFlightPermissionEvent` to restrict flight at a position. Non-player controllers still handle navigation, gravity and collisions.
- `CultivationChain` requires fixed experience thresholds. Reacquire the view after a registry reload. A result of `REQUIRES_CONTEXT` means the actual breakthrough still needs an entity or world context.
