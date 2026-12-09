![Reinforcement Plugin](media/cover.jpeg)

# Reinforcement

Reinforcement is a Paper plugin for adding configurable durability and access controls to blocks. Players can reinforce blocks with configured materials, organize them into groups, and protect areas with Lodestone forcefields.

This fork is maintained by **iSilently**. It builds on the original Reinforcement project by [trevorzucker](https://github.com/trevorzucker/Reinforcement).

**Repository:** [Silent-Alchemist/Reinforcement](https://github.com/Silent-Alchemist/Reinforcement)

## Features

- **Configurable reinforcement tiers:** Choose the material, HP added per use, maximum HP, and maturation time for each tier.
- **Repair and maturation:** Reinforce existing blocks with the matching material. Block-material particles and smoke provide feedback; added HP matures over time, and the hologram shows its maturation status.
- **Groups and permissions:** Organize reinforcements into groups, invite members, assign roles, and customize access to breaking, repairs, doors and switches, containers, and redstone controls.
- **Personal holograms:** Inspect blocks with a stick or use proximity viewing. Each player can choose which details to display; the material icon slides back into the block when its display ends.
- **Automatic reinforcement:** Reinforce eligible blocks as you place them with `/ra`.
- **Lodestone forcefields:** Reinforcing a Lodestone with Netherite creates a forcefield that protects its surrounding area from hostile building and interactions. Deflected actions produce a blue enchantment effect at the affected location.
- **Protected movement and automation:** Reinforced blocks cannot be moved by pistons, gravity, or entity changes. Reinforced containers and hoppers exchange items only with containers reinforced into the same group; hopper minecarts cannot siphon reinforced containers. Reinforcing either half of a double chest protects both halves.
- **Safe redstone defaults:** Pistons, sticky pistons, slime blocks, honey blocks, TNT, dispensers, and droppers cannot be reinforced by default. Gravity blocks such as sand, gravel, anvils, and concrete powder are also blocked in code so they cannot detach from their reinforcement coordinate.
- **Persistent data:** Reinforcements, groups, and personal hologram settings are stored by the plugin.
- **Server administration:** Search and inspect groups, manage reinforcement records, list forcefields, and clean up records left behind by external block edits.

## Requirements

- Paper 1.21.1 or later. The plugin compiles against the Paper 1.21.1 API and declares API version `1.21`.
- Java 21 or later to build the plugin. At runtime, use the Java version required by your Paper server (Java 21 for 1.21.x; Java 25 for Paper 26.1-26.3).

To build the plugin from source, run:

```shell
mvn clean package
```

The plugin JAR is created in `target/`. Place it in the server's `plugins/` directory and start the server. The plugin creates its configuration and data files on first startup.

## Quick start

1. Configure reinforcement tiers in `plugins/Reinforcement/config.yml`.
2. Hold a configured reinforcement material and run `/re` to enable manual reinforcement mode. Use `/re <group>` to reinforce for a group you belong to; with no group argument, your personal group is used.
3. Left-click an eligible block to reinforce it. Left-click an already reinforced block with its matching material to add HP, if you have permission.
4. To reinforce eligible blocks as you build, hold a configured material and run `/ra [group] [cap┃max]`. The cap is the maximum number of material units used per placed block; it defaults to one.
5. Use `/rgroup` to manage groups and `/rsettings` to customize holograms.

![Manual and automatic reinforcement with /re and /ra](media/re-ra-demo.gif)

## Player commands

| Command | Description |
| --- | --- |
| `/re [group]` | Toggle manual reinforcement mode. Defaults to your personal group. |
| `/ra [group] [cap┃max]` | Toggle automatic reinforcement of eligible blocks you place. Requires a configured reinforcement material in your main hand. |
| `/rlink <group>` | Link a block you own to a group by punching it. Use `/rlink off` to stop linking. |
| `/rgroup` or `/rgroup gui` | Open the group manager. |
| `/rgroup create <name>` | Create a group. |
| `/rgroup add <group> <player>` | Invite an online player to a group. They must accept with `/rgroup join <group>`; invites expire after 10 minutes. |
| `/rgroup join <group>` / `/rgroup deny <group>` | Accept or decline a pending group invitation. |
| `/rgroup invites` | Show your pending group invitation and its accept/decline commands. |
| `/rgroup remove <group> <player\|uuid>` | Remove a lower-ranked member by last-known name or UUID, including when they are offline. |
| `/rgroup leave <group>` | Leave a group. The primary owner must transfer ownership first. |
| `/rv` | Toggle nearby reinforcement holograms. By default, visible reinforcements within proximity and line of sight are shown. |
| `/rv showgroup <group>` | Limit proximity viewing to one group's reinforcements by name or ID. Use `/rv showgroup off` to clear the filter. |
| `/rsettings` | Open personal hologram settings. |
| `/re help` | Show the main player command list. |

### Command permissions

| Commands | Permission node | Default access |
| --- | --- | --- |
| `/re`, `/ra`, `/rlink`, `/rv`, `/rgroup`, `/rsettings` | None | All players (no permission check) |
| `/radmin`, `/reinforcement` | `reinforcement.admin` | Server operators (`default: op`) |

Player commands do not currently have individual permission nodes; group-role checks still apply to actions such as inviting or removing members. Server owners can assign or restrict `reinforcement.admin` with a permissions plugin such as LuckPerms.

### Hologram and proximity settings

By default, holograms show only the current HP value. Use `/rsettings` to independently toggle:

- The reinforcement group or owner label
- HP percentage
- Maximum HP
- The reinforcement material icon (on by default)
- Showing only reinforcements that use the material tier in your main hand while `/rv` is enabled

| Hologram Settings GUI (`/rsettings`) |
| :---: |
| ![Personal hologram settings GUI (/rsettings)](media/rsettings-gui.png) |

|  Live Display Preview |
| :---: |
| ![Custom hologram view preview](media/rsettings-view.gif) |

Current HP is always shown when the block's HP is displayed. Settings are saved per player. Group filtering is also saved per player and can be set by group name or ID with `/rv showgroup <group>`.

These display preferences apply to proximity viewing, stick inspection, and holograms shown when inspecting blocks that do not belong to you. Manual and automatic reinforcement feedback (`/re` and `/ra`) continues to show detailed HP information. Maturing blocks retain their maturation indicator.

The `/rv` proximity scan ray-traces up to 8 blocks toward the block the player is looking at, then checks that block and its visible neighbors for reinforcements.

![Proximity hologram viewing with /rv](media/rv-holograms.gif)

## Groups and permissions

Groups have a primary owner, owners, admins, moderators, and members. Group invitations require the target to be online and accepted by that player. A player can send up to 10 invitations per rolling minute; server admins are exempt. Existing pending invitations cannot be overwritten and expire after 10 minutes.

Group Admins and Owners can remove lower-ranked members by name or UUID even when they are offline. The group GUI lets authorized owners manage members, roles, and permission overrides. Group names cannot contain spaces, start with `@`, or use reserved command words such as `gui`, `add`, `remove`, `create`, `join`, and `settings`.

Server admins can use `/radmin` to search groups, inspect and paginate group/member lists, invite online players, change member roles, transfer primary ownership, remove online or offline members, clear reinforcement records, or delete non-personal groups. The group list already supports previous/next-page navigation; member lists are paginated as well.

Permissions cover:

- Breaking or bypassing reinforcement
- Adding or repairing reinforcement
- Doors, trapdoors, gates, buttons, and switches
- Containers
- Redstone controls

Permissions can also be customized for **Everyone**, allowing a group to grant selected interactions to non-members. Group membership and reinforcement ownership persist across restarts.

![Group manager GUI (/rgroup)](media/rgroup-gui.png)

## Lodestone forcefields

A Lodestone reinforced with Netherite becomes a forcefield by default. The forcefield block, required reinforcement tier, horizontal radius, and minimum spacing are configurable; the selected tier must also be present in `reinforcement_blocks`. Set either the block or tier to an empty string to disable forcefields. The default radius is 50 blocks along each horizontal axis (X and Z). By default, forcefields cannot overlap but may be placed immediately beside each other. Forcefields can block hostile block breaking and placement, restricted interactions, liquids, entity-spawning items, and Ender Pearl or Chorus Fruit teleports. They also prevent pistons from moving blocks across the field boundary.

Forcefield HP upkeep begins after maturation. By default, upkeep is processed every 6 hours and a full-health field decays to zero over 14 days. Both values are configurable; setting the days-to-zero value to `0` disables upkeep.

![Lodestone forcefield deflecting hostile actions](media/forcefield-deflection.gif)

## Configuration

`plugins/Reinforcement/config.yml` controls reinforcement tiers and several server-wide behaviors.

### Reinforcement tiers

Each entry in `reinforcement_blocks` uses this format:

```yaml
reinforcement_blocks:
  - [MATERIAL, HP_PER_USE, MAX_HP, MATURATION_MINUTES]
```

The bundled defaults are:

```yaml
reinforcement_blocks:
  - [OBSIDIAN, 10, 20, 15]
  - [IRON_INGOT, 5, 10, 10]
  - [DIAMOND, 250, 1000, 180]
  - [NETHERITE_INGOT, 500, 2000, 240]
```

`reinforcement_not_reinforceable` lists block-name fragments that cannot be reinforced.

### Reinforcement refunds

Materials used by a reinforcement that is still maturing are fully refunded if it is destroyed before maturation completes. This covers the pending reinforcement only; materials from earlier, matured reinforcement are not included. Once matured, owner/group bypass refunds are based on the number of materials invested, scaled by the block's remaining HP and `reinforcement_matured_refund_percent`. The fractional result is rounded randomly, so a fully healthy block returns close to the configured percentage, while damage or decay lowers the refund. The default is 90%. Normal depletion by another player does not return matured reinforcement materials, and administrator cleanup does not refund materials.

The former `reinforcement_block_drop_chance` setting is obsolete; use `reinforcement_matured_refund_percent` instead.

### Block eligibility safeguards

The plugin applies additional hard-coded eligibility rules that cannot be overridden through `reinforcement_not_reinforceable`:

- Gravity blocks are not reinforceable, including sand, gravel, anvils, and concrete powder. Their `Material#hasGravity()` status is checked in the Java implementation.
- Pistons, sticky pistons, moving pistons, piston heads, slime blocks, honey blocks, dispensers, droppers, and TNT are not reinforceable.
- Reinforced blocks are protected from piston movement and falling-block/physics changes.
- Reinforced containers and hoppers are allowed to transfer items only when both are reinforced to the same owner or group. If both sides are unreinforced, vanilla behavior applies. Hopper minecarts cannot extract from or insert into reinforced containers.
- Reinforcing either half of a double chest protects both halves. Players without container permission cannot attach another chest to a reinforced chest.
- Redstone blocks are allowed by the default configuration.

### Other settings

| Setting | Default | Description |
| --- | ---: | --- |
| `reinforcement_owner_bypass` | `false` | Lets the owner break their own ungrouped reinforcement without first depleting its HP. |
| `reinforcement_explosion_strength` | `8` | Maximum reinforcement damage from an explosion; damage decreases with distance from the blast. |
| `reinforcement_blocks_can_burn` | `false` | Controls whether fire can spread to reinforced blocks and damage them. |
| `reinforcement_decay_grace_days` | `30` | Group inactivity grace period before daily HP loss starts; `0` removes the grace period. |
| `reinforcement_decay_percent_per_day` | `10` | Percentage of remaining HP lost per full day after the grace period; set to `0` to disable inactivity decay. |
| `reinforcement_matured_refund_percent` | `90` | Base percentage of invested materials returned when an owner/group member bypasses a matured reinforcement; remaining HP scales the refund. |
| `reinforcement_forcefield_block` | `LODESTONE` | Block type that can register as a forcefield. |
| `reinforcement_forcefield_material` | `NETHERITE_INGOT` | Configured reinforcement tier required for a forcefield. Either this or the block setting can be blank to disable forcefields. |
| `reinforcement_forcefield_radius` | `50` | Horizontal protection radius in blocks; values are clamped to `1`-`256`. |
| `reinforcement_forcefield_minimum_spacing` | `0` | Minimum empty-block gap between forcefield edges; values are clamped to `0`-`512`. `0` prevents overlap while allowing adjacent fields. |
| `reinforcement_damage_on_break_only` | `true` | Tool durability is consumed only when the reinforced block is actually broken. |
| `reinforcement_forcefield_upkeep_interval_hours` | `6` | How often forcefield upkeep is processed. |
| `reinforcement_forcefield_upkeep_days_to_zero` | `14` | Number of days for a full-health forcefield to decay to zero. Set to `0` to disable upkeep. |

## Administrator commands

All commands below require the `reinforcement.admin` permission, which defaults to server operators.

| Command | Description |
| --- | --- |
| `/radmin` | Open the administrator group-management GUI. |
| `/radmin groups [search]` | Search groups by name, ID, or owner. |
| `/radmin group <group>` | Inspect group details and activity information; identify a group by name or `ID:<id>`. |
| `/radmin deletegroup <group>` | Delete a non-personal group and its reinforcement records; identify it by name or `ID:<id>`. |
| `/radmin cleargroup <group>` | Remove a group's reinforcement records while keeping the group and physical blocks; identify it by name or `ID:<id>`. |
| `/radmin forcefields [search]` | List active forcefields. |
| `/radmin removehere` | Remove reinforcement data from the block under your crosshair; the physical block remains. |
| `/radmin remove <world> <x> <y> <z>` | Remove reinforcement data at coordinates. |
| `/radmin purgeair [radius]` | Find and remove orphaned reinforcement records in air. |
| `/radmin confirm` / `/radmin cancel` | Confirm or cancel prompted administrative actions. |
| `/reinforcement reload` | Reload the plugin. |

![Administrator group management GUI (/radmin)](media/radmin-gui.png)