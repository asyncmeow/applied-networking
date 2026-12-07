-- Layout: blank patterns (8), a named iron ingot stack (3) and dirt in the chest below ("bottom"); an empty chest
-- above ("top"). The bridge block is not on an ME network: encoding works without one.
local bridge = findBridge()
local BLANK = "ae2:blank_pattern"

assertEq(false, bridge.isConnected(), "isConnected")
assertError("not connected to an active ME network", bridge.getPatternProviders)
assertEq(8, countItems("bottom", BLANK), "blank patterns at start")

-- Processing pattern, written back into the source inventory.
local slot, info = bridge.encodeProcessingPattern {
  source = "bottom",
  inputs = { "minecraft:iron_ore", { fluid = "minecraft:water", amount = 500 } },
  outputs = { { name = "minecraft:iron_ingot", count = 2 } },
}
assertEq(7, countItems("bottom", BLANK), "blank patterns after one encode")
assertEq("processing", info.type)
local decoded = bridge.decodePattern("bottom", slot)
assertEq("ae2:processing_pattern", decoded.item.name)
assertEq(true, decoded.valid)
assertEq("minecraft:iron_ingot", decoded.primaryOutput.name)
assertEq(2, decoded.primaryOutput.count)
assertEq(2, #decoded.inputs)
local water
for _, input in ipairs(decoded.inputs) do if input.type == "fluid" then water = input end end
assertTrue(water, "water input")
assertEq("minecraft:water", water.name)
assertEq(500, water.amount)

-- Holes in the input and output tables are kept.
local sparseSlot = bridge.encodeProcessingPattern {
  source = "bottom", destination = "top",
  inputs = { [3] = "minecraft:sand" },
  outputs = { "minecraft:glass", [3] = { name = "minecraft:cobblestone", count = 4 } },
}
local sparse = bridge.decodePattern("top", sparseSlot)
assertEq(nil, sparse.sparseInputs[1])
assertEq("minecraft:sand", sparse.sparseInputs[3].name)
assertEq("minecraft:cobblestone", sparse.sparseOutputs[3].name)
assertEq(4, sparse.sparseOutputs[3].count)

-- An input taken from an inventory slot keeps the item's components; the amount defaults to the stack size.
assertEq(10, bridge.encodeProcessingPattern {
  source = "bottom", destination = "top", destinationSlot = 10,
  inputs = { { inventory = "bottom", slot = 2 } },
  outputs = { "minecraft:diamond" },
}, "destinationSlot")
local named = bridge.decodePattern("top", 10)
assertEq(3, named.inputs[1].count)
assertEq("Special Ingot", named.inputs[1].displayName)

-- Crafting patterns look up the recipe and work out the output.
local _, sticks = bridge.encodeCraftingPattern {
  source = "bottom", destination = "top",
  grid = { [1] = "minecraft:oak_planks", [4] = "minecraft:oak_planks" },
}
assertEq("crafting", sticks.type)
assertEq("minecraft:stick", sticks.primaryOutput.name)
assertEq(4, sticks.primaryOutput.count)
assertEq(false, sticks.substitutes)
assertEq("minecraft:oak_planks", sticks.grid[4].name)
local _, substituted = bridge.encodeCraftingPattern {
  source = "bottom", destination = "top", substitutes = true,
  grid = { [2] = "minecraft:oak_planks", [5] = "minecraft:oak_planks" },
}
assertEq(true, substituted.substitutes)

local _, bricks = bridge.encodeStonecuttingPattern {
  source = "bottom", destination = "top", input = "minecraft:stone", output = "minecraft:stone_bricks",
}
assertEq("stonecutting", bricks.type)
assertEq("minecraft:stone_bricks", bricks.primaryOutput.name)

local _, sword = bridge.encodeSmithingPattern {
  source = "bottom", destination = "top",
  template = "minecraft:netherite_upgrade_smithing_template",
  base = "minecraft:diamond_sword",
  addition = "minecraft:netherite_ingot",
}
assertEq("smithing", sword.type)
assertEq("minecraft:netherite_sword", sword.primaryOutput.name)

assertEq(1, countItems("bottom", BLANK), "blank patterns after seven encodes")

-- Mistakes are reported, and never use up a blank pattern.
assertError("No crafting recipe", bridge.encodeCraftingPattern, { source = "bottom", grid = { [1] = "minecraft:dirt" } })
assertError("at least one ingredient", bridge.encodeCraftingPattern, { source = "bottom", grid = {} })
assertError("No stonecutting recipe", bridge.encodeStonecuttingPattern,
  { source = "bottom", input = "minecraft:stone", output = "minecraft:diamond" })
assertError("No smithing recipe", bridge.encodeSmithingPattern,
  { source = "bottom", template = "minecraft:dirt", base = "minecraft:dirt", addition = "minecraft:dirt" })
assertError("unknown item 'minecraft:not_a_thing'", bridge.encodeProcessingPattern,
  { source = "bottom", inputs = { "minecraft:not_a_thing" }, outputs = { "minecraft:stone" } })
assertError("unknown fluid", bridge.encodeProcessingPattern,
  { source = "bottom", inputs = { { fluid = "minecraft:nope" } }, outputs = { "minecraft:stone" } })
assertError("at least one input", bridge.encodeProcessingPattern,
  { source = "bottom", inputs = {}, outputs = { "minecraft:stone" } })
assertError("primary", bridge.encodeProcessingPattern,
  { source = "bottom", inputs = { "minecraft:dirt" }, outputs = { [2] = "minecraft:stone" } })
assertError("must be a whole number", bridge.encodeProcessingPattern,
  { source = "bottom", inputs = { { name = "minecraft:dirt", count = 1.5 } }, outputs = { "minecraft:stone" } })
assertError("amount must be positive", bridge.encodeProcessingPattern,
  { source = "bottom", inputs = { { name = "minecraft:dirt", count = 0 } }, outputs = { "minecraft:stone" } })
assertError("keys must be whole numbers", bridge.encodeProcessingPattern,
  { source = "bottom", inputs = { foo = "minecraft:dirt" }, outputs = { "minecraft:stone" } })
assertError("is empty", bridge.encodeProcessingPattern,
  { source = "bottom", inputs = { { inventory = "bottom", slot = 27 } }, outputs = { "minecraft:stone" } })
assertError("does not exist", bridge.encodeProcessingPattern,
  { source = "nowhere", inputs = { "minecraft:dirt" }, outputs = { "minecraft:stone" } })
assertError("is not an inventory", bridge.encodeProcessingPattern,
  { source = peripheral.getName(bridge), inputs = { "minecraft:dirt" }, outputs = { "minecraft:stone" } })
assertError("No blank patterns", bridge.encodeProcessingPattern,
  { source = "top", inputs = { "minecraft:dirt" }, outputs = { "minecraft:stone" } })
assertError("No room", bridge.encodeProcessingPattern,
  { source = "bottom", destination = "top", destinationSlot = 10, inputs = { "minecraft:dirt" }, outputs = { "minecraft:stone" } })
assertEq(1, countItems("bottom", BLANK), "blank patterns after failed encodes")

-- The last blank pattern.
bridge.encodeProcessingPattern { source = "bottom", inputs = { "minecraft:dirt" }, outputs = { "minecraft:stone" } }
assertEq(0, countItems("bottom", BLANK), "blank patterns at the end")
assertError("No blank patterns", bridge.encodeProcessingPattern,
  { source = "bottom", inputs = { "minecraft:dirt" }, outputs = { "minecraft:stone" } })

-- decodePattern on something that is not a pattern.
assertEq(nil, bridge.decodePattern("bottom", 3))
assertError("out of range", bridge.decodePattern, "bottom", 99)
