# Applied Networking

A NeoForge mod (`sh.rrr.appliednetworking`, mod id `appliednetworking`) that connects Applied Energistics 2 and CC: Tweaked:

- The **Wired Network P2P Tunnel** carries CC: Tweaked wired networks through ME P2P channels, so computers, wired modems, and peripherals on the two ends join one CC network.
- The **ME Pattern Bridge** is a peripheral that lets computers encode patterns, manage the patterns in the pattern providers on an ME network, and act as a pattern provider themselves.

| | Version |
|---|---|
| Minecraft | 1.21.1 |
| NeoForge | 21.1.268 (needs 21.1.169+) |
| AE2 | 19.2.20 (needs 19.2.0+) |
| CC: Tweaked | 1.122.0 (needs 1.115.0+) |

## Wired Network P2P Tunnel

1. Place an ME P2P tunnel and attune it by right-clicking it with a CC **Networking Cable**, **Wired Modem**, or **Full Wired Modem**. You can also find the tunnel in the AE2 creative tab.
2. Link input and outputs with a Memory Card, as with any P2P tunnel.
3. Run a CC cable (or put a wired modem) against the tunnel's face on each end.

While the tunnels have power and a channel, both sides form one wired network: `peripheral.getNames()` on one end lists the peripherals on the other end, and `rednet`/modem messages go through. Input and output only decide which tunnel sets the frequency. The network itself works in both directions, and outputs are linked to each other through the input.

### How it works

Each tunnel owns a CC `WiredNode`:

- The tunnel exposes the node as `WiredElementCapability` on its face through AE2's `RegisterPartCapabilitiesEvent`, so CC cables and modems connect to it the same way they connect to each other. The tunnel also connects to the element in front of it.
- When the tunnel is active and paired, its node is connected to the nodes of the tunnels on the other end. When the tunnel loses power or its channel, or is re-linked, those links are dropped.

The code is in `src/main/java/sh/rrr/appliednetworking/part/WiredP2PTunnelPart.java`.

## ME Pattern Bridge

The bridge comes as a full block (a peripheral on every side) and as a cable part (a peripheral on the face it is attached to), like AE2's pattern provider. Both forms behave the same. Craft the block from a pattern provider, a wired modem and an engineering processor (the part from the cable pattern provider), and convert between the two forms in a crafting grid.

Attach it to a computer directly or through wired modems. Its peripheral type is `me_pattern_bridge`. It uses a channel and 1 AE/t.

```lua
local bridge = peripheral.find("me_pattern_bridge")
```

Inventories are named the same way as for `inventory.pushItems`: by peripheral name (`"top"`, `"minecraft:chest_0"`, ...), and they must be peripherals the computer can see. All methods run on the server thread, so each call takes a tick.

### Stacks

Wherever a method takes a stack, you can give:

| Form | Meaning |
|---|---|
| `"minecraft:iron_ingot"` | One item |
| `{ name = "minecraft:iron_ingot", count = 4 }` | Items (`amount` works too) |
| `{ fluid = "minecraft:water", amount = 500 }` | A fluid, in mB (default 1000) |
| `{ type = "fluid", name = "minecraft:water", amount = 500 }` | The same fluid |
| `{ inventory = "minecraft:chest_0", slot = 3, count = 1 }` | The item in that slot, with its components (enchantments, custom names, ...). The count defaults to the size of the stack in the slot. |

Stacks come back as `{ name, type, amount, displayName }`, plus `count` for items. `type` is `"item"`, `"fluid"`, or the id of another AE2 key type.

### Encoding patterns

Each encode method takes one blank pattern from `source` and puts the encoded pattern into `destination` (the same inventory if left out), in `destinationSlot` or the first slot it fits in. It returns the slot the pattern went into, and the pattern's description (see `decodePattern`). If anything is wrong (unknown items, no matching recipe, no blank patterns, no room), it raises an error and uses up nothing. Encoding does not need an ME network.

```lua
-- Processing pattern. Inputs and outputs are lists; holes are kept, so { [3] = ... } fills the third slot.
-- Up to 81 inputs and 27 outputs. The first output is the primary output.
local slot, pattern = bridge.encodeProcessingPattern {
  source = "minecraft:chest_0", destination = "minecraft:chest_1",
  inputs = { "minecraft:iron_ore", { fluid = "minecraft:water", amount = 500 } },
  outputs = { { name = "minecraft:iron_ingot", count = 2 } },
}

-- Crafting pattern. grid is the 3x3 grid, slots 1-9 row by row; the recipe and output are looked up.
bridge.encodeCraftingPattern {
  source = "minecraft:chest_0",
  grid = { [1] = "minecraft:oak_planks", [4] = "minecraft:oak_planks" },
  substitutes = false,       -- optional: allow substitute inputs
  fluidSubstitutes = false,  -- optional: allow fluids in place of buckets etc.
}

bridge.encodeStonecuttingPattern { source = "minecraft:chest_0", input = "minecraft:stone", output = "minecraft:stone_bricks" }

bridge.encodeSmithingPattern {
  source = "minecraft:chest_0",
  template = "minecraft:netherite_upgrade_smithing_template",
  base = "minecraft:diamond_sword",
  addition = "minecraft:netherite_ingot",
}
```

`decodePattern(inventory, slot)` describes the encoded pattern in a slot, or returns `nil` if the slot holds none:

```lua
{
  type = "processing",       -- or "crafting", "stonecutting", "smithing", "other" (addon patterns)
  valid = true,              -- false if AE2 cannot decode it (e.g. its recipe is gone); then only item is set
  item = { name = "ae2:processing_pattern", ... },
  inputs = { { name = "minecraft:iron_ore", type = "item", amount = 1, count = 1, displayName = "Iron Ore" }, ... },
  outputs = { ... },
  primaryOutput = { ... },
  -- processing: sparseInputs, sparseOutputs (keyed by slot)
  -- crafting: grid (keyed by slot), substitutes, fluidSubstitutes
  -- stonecutting and smithing: substitutes
}
```

Inputs that accept substitutes have an `alternatives` list.

### Managing pattern providers

These need the bridge to be powered and to have a channel (`bridge.isConnected()`). They see every pattern provider on the bridge's ME network: blocks, parts, and addon providers, the same ones the Pattern Access Terminal lists.

```lua
for _, provider in ipairs(bridge.getPatternProviders()) do
  print(provider.id, provider.name, provider.patterns .. "/" .. provider.slots)
end
```

Each provider is `{ id, name, dimension, x, y, z, side, slots, patterns, priority, active, visibleInTerminal, bridge }`. `id` is `"<dimension>/<x>,<y>,<z>"` for blocks and `"<dimension>/<x>,<y>,<z>/<side>"` for parts, for example `"minecraft:overworld/10,64,-3/north"`. `name` is the name the Pattern Access Terminal shows (the custom name, or the machine the provider faces). `side` is only set for parts. `active` is whether the provider has power and a channel. `bridge` is true for pattern bridges.

| Method | Does |
|---|---|
| `getPatterns(id)` | The patterns in a provider, keyed by slot. Each is described as by `decodePattern`, plus `slot`. |
| `insertPattern(id, inventory, slot [, providerSlot])` | Moves the encoded pattern in `slot` of `inventory` into the provider, into `providerSlot` (which must be empty) or the first empty slot. Returns the provider slot. |
| `extractPattern(id, providerSlot, inventory [, slot])` | Moves a pattern out of a provider into an inventory. Returns the inventory slot. |
| `movePattern(fromId, fromSlot, toId [, toSlot])` | Moves a pattern between providers, or between slots of one provider. Returns the new slot. |

Like the encode methods, these raise an error and change nothing if the move is impossible (empty or occupied slot, full provider, not an encoded pattern, ...).

The bridge itself is in this list too (with `bridge = true`): see below.

### The bridge as a pattern provider

The bridge holds up to 36 patterns of its own, like a pattern provider. They show up in the Pattern Access Terminal, and you manage them with the methods above, using the bridge's own id from `bridge.getProviderId()`. Any kind of pattern works, crafting patterns included (turtles can craft).

When AE2 wants one of these patterns made, the bridge does not push the inputs anywhere. It keeps them in a **job** and queues an event on every computer it is attached to:

```lua
local event, bridgeName, jobId, job = os.pullEvent("me_craft_request")
```

Each computer gets the event once, even if it sees the bridge under more than one name. A job is `{ id, inputs, outputs, pattern, requestedAt }`: `inputs` are the stacks the job still holds, `outputs` what the pattern makes, `pattern` the pattern's description, and `requestedAt` the game time it arrived.

To serve a job:

1. `bridge.exportInputs(jobId, target)` moves the job's inputs into `target`: items into its inventory, fluids into its tank. It returns the stacks moved; anything that did not fit stays in the job, so call it again later.
2. Make the outputs, with turtles or machines or anything else.
3. Put the outputs into the ME network. Any route works (an interface, an import bus, ...), because AE2 hands inserted items to the crafting CPU waiting for them first. `bridge.importToNetwork(source [, slot])` does it from a peripheral: it moves the items (from every slot, or just `slot`) and fluids out of `source` into the network and returns the stacks moved.
4. `bridge.finishJob(jobId)` forgets the job. The job must not hold any inputs any more.

`bridge.cancelJob(jobId)` instead returns the job's remaining inputs to the network and forgets the job. AE2's crafting CPU still waits for the outputs, so cancel the craft in AE2 as well.

Other methods:

| Method | Does |
|---|---|
| `getJobs()` | The open jobs, oldest first |
| `getJob(id)` | One job, or `nil` |
| `getMaxJobs()`, `setMaxJobs(n)` | How many open jobs the bridge takes before it tells AE2 it is busy (default 16). `1` works like a pattern provider's blocking mode. |
| `getPriority()`, `setPriority(n)` | The priority AE2 uses to choose between providers of the same pattern |

While no computer is attached, the bridge tells AE2 it is busy, so no jobs arrive. Jobs, patterns and settings are saved with the bridge. When the bridge is broken, its patterns and the items held by open jobs drop; fluids held by open jobs are lost.

Events can be missed. As with every CC event, if one arrives while the program is inside a peripheral call, CC drops it. So wake on the event or a timer, and look at `getJobs()` each time:

```lua
local bridge = peripheral.find("me_pattern_bridge")
while true do
  for _, job in ipairs(bridge.getJobs()) do
    -- serve the job: exportInputs, craft, importToNetwork, finishJob
  end
  local timer = os.startTimer(5)
  repeat
    local event, arg = os.pullEvent()
  until event == "me_craft_request" or (event == "timer" and arg == timer)
end
```

## Building

```bash
./gradlew build
```

The build needs JDK 21. If your default `java` is newer, set `JAVA_HOME` to JDK 21. `./gradlew runClient` starts a dev client with AE2, GuideME, and CC: Tweaked loaded.

The tunnel icon is generated by `tools/make_texture.py`, the pattern bridge textures by `tools/make_pattern_bridge_textures.py`.

## Tests

```bash
./gradlew runGameTestServer
```

`src/gametest` holds in-game tests that are kept out of the mod jar.

The P2P tunnel test builds two tunnels joined by a creative energy cell and puts a CC cable on each end. Then it checks three things:

- A peripheral on one end isn't visible on the other end before the tunnels are linked.
- It becomes visible once they share a frequency.
- It goes away again when the tunnels lose power.

The pattern bridge tests place a real CC computer next to the bridge and run a Lua script on it (`src/gametest/resources/data/appliednetworking/lua/`), which reports back through a file in the computer's folder. `encoding.lua` covers every encode method, `decodePattern`, and the error cases. `providers.lua` lists, inserts, moves, and extracts patterns with a provider block and a provider part; the Java side then checks that AE2's crafting service sees the result. `virtual.lua` makes the bridge a pattern provider, and the Java side asks AE2 for a craft through it: the script serves three jobs (exporting inputs, returning outputs, finishing) and cancels a fourth, and the Java side then checks the network's contents. Java-only tests cover fluids, the job limit, the busy state without a computer, the event, saving and loading, and drops. Other tests check which sides the bridge is a peripheral on, and that the recipes and loot table load.

## Continuous integration

`.github/workflows/ci.yml` builds the mod and runs the game tests on every pull request and every push to `main`. If the game tests fail, the server logs are uploaded as the `gametest-logs` artifact.

## Releasing

Push a version tag:

```bash
git tag v1.0.0 && git push origin v1.0.0
```

You can also publish a release with a new `v...` tag from GitHub's web UI (Releases, then "Draft a new release", then create the tag on publish); the workflow then attaches the jar to that release.

`.github/workflows/release.yml` builds the mod with that version (the tag without the `v`), runs the game tests, and attaches `appliednetworking-<version>.jar` to a new GitHub release.
