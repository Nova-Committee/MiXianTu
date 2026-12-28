# MiXianTu

**English** | [简体中文](README-zh.md)

MiXianTu is a **cultivation mod framework**: it provides the **generic rules and runtime** that cultivation gameplay
needs — cultivation, aura environment, realms and resources, abilities, formations, tribulations,
economy — without prescribing any particular setting or numbers.

The framework includes generic items and blocks. Datapacks, KubeJS and content mods supply progression, balance values
and gameplay definitions, while MiXianTu's data tables and item bindings connect them to the framework.

- **Players**: installing the mod on its own only gives you framework items, Curios slots, HUD and commands; what you
  can actually play depends on the datapack or content pack you use.
- **Content and mod authors**: define your own cultivation rules, aura distribution, abilities, formations, crafts and
  item bindings with datapacks, KubeJS or the Java API, without changing the mod itself.

## Links

- **[Documentation](https://docs.iafenvoy.com/en/docs/mod/mxt)**: player, datapack, KubeJS and Java development guides.
- **[Datapack Visual Editor](https://datapack.mcdev.tech/)**: edit this mod's datapacks in the browser as a form, with
  field descriptions and registry completion, so you never have to write JSON by hand.

## Features

### For Players

- **Keybinds**: `C` toggles cultivation mode, `Z` opens the character information panel, `R` opens the wheel and `V`
  activates the selected entry. Arrow keys switch wheel pages. You can change all keybinds in the Controls settings.
- **Blocks**: Spirit Crafting Table, Exchange Station, Trade Station, Cheque Table, Display Stands, Spirit Stone Ore and
  Spirit Stone Block. Spirit herb definitions add growth and harvesting rules to existing blocks.
- **Items**: materials such as Lesser to Supreme Spirit Stones, Spirit Iron, Spirit Wood and Cinnabar; generic items
  such as Spirit Ring, Spirit Stone Bag, Spirit Vessel, Identification Mirror, Technique Book, Jade Slip, Blank Talisman
  Paper, Talisman Brush, Talisman, Contract Scroll, Beast Taming Bell, Spirit Beast Bag, Formation Plate, Wooden and
  Stone Tokens, and Secret Realm Token.
- **Talismans**: inscribed carriers store aura and invoke their abilities when charged or used. Definitions control
  targeting, costs, consumption and durability; shared brushes, pigments and blank paper are included.
- **Display Stand**: displays items and activates charged talismans from the stand's own position.
- **Slots**: Curios equipment slots with character rendering and keybinds for swapping equipment with the main hand.
- **Commands**: the `/mxt` family (registry validation, resource and aura queries, cultivation status, breakthrough
  and more) and `/display` to show equipment.

The actual gameplay content — realm values, aura distribution, abilities, formations and recipes — is provided by
datapacks or content packs; installing the mod alone does not give you a complete progression.

### For Datapack / Mod / Modpack Authors

- **Datapacks**: define resources, realms, aura, abilities, formations, crafts, economy and other rules with native
  datapack registries; they are validated on load and synced to the client.
- **Item integration**: bind existing items to abilities, pills, resources and aura fuel. Item components carry
  per-stack quality, elements, pill data and technique reading progress; spirit stones can receive aura from their
  holder.
- **KubeJS**: extension points for actions, conditions, costs, number providers, target selectors and trigger matchers,
  the `MxtEvents` server lifecycle events, and the `MxtTriggers` custom trigger signals a script can
  publish and subscribe to; register items from a script first and let the binding tables handle them.
- **Java API**: interfaces for data table registration, attachments, networking, screens and client rendering.

See the [Documentation](https://docs.iafenvoy.com/en/docs/mod/mxt/tutorial/) for more information.

## Core Mod Content

### Shared rules and resources

| Module | Description |
| --- | --- |
| Datapack rules | Combine Saturn conditions, actions, triggers, formulas and costs to control loading and runtime behavior. |
| Resources | Define recovery and costs for cultivation experience, spiritual power and other resources. Show balances on the HUD. |
| Elements and reactions | Define elemental affinities, resistances and reactions, including trigger sources and consumption. |
| Ambient aura | Set aura levels by dimension, biome and block. Time and formations affect local readings, particles, fog and HUD feedback. |
| Item binding and quality | Attach attributes, passive effects and abilities to existing items. Resolve quality from stack components, item definitions or registry defaults, in that order. |
| Abilities | Configure targets, costs, cooldowns, duration and triggers. Add sword arcs, meteors or beams. |
| Friends and targeting | Resolve temporary and permanent friendships by UUID. Mods and scripts can contribute decisions. FTB Teams supports offline teammates. |

### Characters and progression

| Module | Description |
| --- | --- |
| Spirit roots and physiques | Set acquisition rules and exclusions that affect cultivation speed, abilities, attributes and damage. |
| Techniques | Learn active and passive abilities from manuals. Set prerequisites, costs and cooldowns for switching focus within a group. |
| Cultivation and realms | Gain experience through meditation and advance through realms and minor stages. Query progress without an entity or adjust lifespan through Reincarnation. |
| Creature progression | Define attributes, inner cores and level chains in creature profiles. Let spirit beasts grow through proficiency. |
| Contracts and commands | Form contracts and use a bell to command spirit beasts to follow, wander, guard or return. Store them in a spirit beast bag. |
| Character screen and wheel | Inspect equipment, contracts and resources. Hold R to select an ability or aura. Secondary wheels reflect equipment and contracted beasts. |

### Combat and exploration

| Module | Description |
| --- | --- |
| Curses | Apply recurring effects to characters and configure how they trigger and clear. |
| Energy shields | Deploy stationary or mobile shields with separate entry and exit rules, projectile interception and visible cracks as durability drops. |
| Formations | Build area effects that consume resources over time and temporarily grant buffs or debuffs. |
| Free flight | Set speeds, altitude limits, upkeep and controlled descent on ability loss. Players and other living entities can share flight rules. |
| Tribulations | Sequence actions, delays and checks during breakthroughs. Scale difficulty by realm and aura and define separate outcomes. |
| Souls | Preserve an entity snapshot as a translucent apparition on death. Support command-based creation, retrieval and expiry. |
| Secret realms | Create instanced dimensions with custom terrain, structures, spawn points, capacity and time limits. Summon portals with tokens and export layouts. |

### Equipment, crafting and trade

| Module | Description |
| --- | --- |
| Equipment slots | Equip back, waist and artifact slots, display equipment on the character and swap items with the main hand by hotkey. |
| Artifacts and mounted flight | Store spiritual power and grant abilities through items. Configure speed, seats, fuel and appearance for flying artifacts. |
| Spirit crafting table | Combine ingredients according to a recipe and charge aura when the output is collected. |
| Spirit herbs | Give existing blocks growth and harvest rules. Determine yield quality from plant age. |
| Pills and medicinal properties | Define medicinal properties, uses, cooldowns and toxicity. Integrate custom heat sources. |
| Talismans | Define carriers, infusion and activation rules, including targets, costs, consumption and durability. |
| Currency and trade | Assign denominations to items and support exchange, change, direct trades, trading stations and checks. |

Reincarnation is optional and provides lifespan, aging, reincarnation and past-life queries. Datapacks can adjust
lifespan through breakthrough success actions. Reincarnation's attachment tags determine which data survives
reincarnation. By default, that data is cleared.

Supported Yes Steve Model packs can switch to the meditation pose during cultivation. To hide the notice shown
when you join a world, turn off **Client Settings → Compatibility → YSM Compatibility Notice**.
For model pack setup, see [Yes Steve Model Compatibility](https://docs.iafenvoy.com/en/docs/mod/mxt/player-guide/ysm).

## Addons

The following optional addons provide workstation blocks and production workflows. Each requires MiXianTu and can be
installed independently of the others. Shared tools, materials, carriers and outputs remain in the core mod, and addon
items appear in the MiXianTu creative tab. Datapacks or content packs define the production recipes and parameters.

| Addon                                                                              | Features                                                                                                                   |
|------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------|
| [Alchemy Workstations](https://www.curseforge.com/minecraft/mc-mods/alchemy-workstations)     | Modular furnaces, walls and input/output bins, with furnace and wall definitions, temperature control and alchemy recipes. |
| [Forging Workstations](https://www.curseforge.com/minecraft/mc-mods/mxt-forging)   | Forge tables, forging workflows, blueprints, methods and tool/blueprint bindings.                                          |
| [Talisman Workstations](https://www.curseforge.com/minecraft/mc-mods/mxt-talisman) | Drawing workstations, guided talisman tracing, stroke scoring, quality grading and drawing recipes.                        |

## FAQ

### What dependencies are required?

| Dependency                                         | Requirement                                     |
|----------------------------------------------------|-------------------------------------------------|
| Jupiter, Saturn 1.7.0+, ApricityUI                        | Required; install separately.                   |
| Curios, Ponder, Catnip and other bundled libraries | Included; no separate installation needed.      |
| Reincarnation                                      | Optional; lifespan and reincarnation.           |
| KubeJS                                             | Optional; scripted content.                     |
| JEI, Jade                                          | Optional; recipe browsing and in-game tooltips. |

Install any dependencies required by the optional mods you choose.

### Why does nothing change in game after installing the mod?

The mod only provides the framework, generic items, slots, HUD and commands; it contains no realm values, abilities or
recipes. You need a datapack or content pack (including content written with KubeJS) before real gameplay appears.

## Licensing

The source code is open source under the **AGPL-3.0**. All resource files in `assets/` directories are **All Rights
Reserved** and are excluded from the source code license.

Because of AGPL's copyleft requirements, addons that form derivative or combined works with MiXianTu generally must
also be distributed under AGPL-3.0. To use a different license, including ARR, contact the author for separate
authorization.

## Got Ideas, Want to Contribute, or Have More Questions?

Join our [Discord](https://discord.gg/NDzz2upqAk) to discuss.
