-- Layout: the bridge is a cable part facing this computer. The same cable bus carries a pattern provider part facing
-- south, and a pattern provider block sits next to it. Blank patterns (16) and dirt in the chest above ("top"); an
-- empty chest below ("bottom").
local bridge = findBridge()
waitFor(function() return bridge.isConnected() end, "the bridge to connect")

local providers = bridge.getPatternProviders()
assertEq(3, #providers, "number of providers (two providers and the bridge itself)")
local block, part
for _, provider in ipairs(providers) do
  if provider.bridge then
    assertEq(bridge.getProviderId(), provider.id, "the bridge lists itself")
  elseif provider.side then part = provider else block = provider end
end
assertTrue(block and part, "one block and one part provider")
assertEq("south", part.side)
assertEq(9, block.slots)
assertEq(0, block.patterns)
assertEq(0, block.priority)
assertEq(true, block.visibleInTerminal)
assertEq("minecraft:overworld", block.dimension)
assertEq("minecraft:overworld/" .. block.x .. "," .. block.y .. "," .. block.z, block.id)
assertEq(part.dimension .. "/" .. part.x .. "," .. part.y .. "," .. part.z .. "/south", part.id)

local function encode(input, output)
  return (bridge.encodeProcessingPattern { source = "top", inputs = { input }, outputs = { output } })
end
local stone = encode("minecraft:cobblestone", "minecraft:stone")
local iron = encode("minecraft:iron_ore", "minecraft:iron_ingot")
local gold = encode("minecraft:gold_ore", "minecraft:gold_ingot")

-- Insert into the first free slot, or a chosen one.
assertEq(1, bridge.insertPattern(block.id, "top", stone))
assertEq(nil, peripheral.call("top", "getItemDetail", stone), "pattern left the chest")
assertEq(5, bridge.insertPattern(block.id, "top", iron, 5))
assertError("is not empty", bridge.insertPattern, block.id, "top", gold, 5)
assertError("is not an encoded pattern", bridge.insertPattern, block.id, "top", 2)
assertError("is empty", bridge.insertPattern, block.id, "top", 27)
assertError("Provider slot out of range", bridge.insertPattern, block.id, "top", gold, 10)
assertError("No pattern provider", bridge.insertPattern, "minecraft:overworld/0,0,0", "top", gold)
assertError("does not exist", bridge.insertPattern, block.id, "nowhere", 1)

local patterns = bridge.getPatterns(block.id)
assertEq("minecraft:stone", patterns[1].primaryOutput.name)
assertEq(1, patterns[1].slot)
assertEq("minecraft:iron_ingot", patterns[5].primaryOutput.name)
assertEq(nil, patterns[2])
for _, provider in ipairs(bridge.getPatternProviders()) do
  if provider.id == block.id then assertEq(2, provider.patterns, "pattern count") end
end

-- Move between providers, and within one.
assertEq(1, bridge.movePattern(block.id, 1, part.id))
assertEq(nil, bridge.getPatterns(block.id)[1])
assertEq("minecraft:stone", bridge.getPatterns(part.id)[1].primaryOutput.name)
assertEq(7, bridge.movePattern(part.id, 1, part.id, 7))
assertEq("minecraft:stone", bridge.getPatterns(part.id)[7].primaryOutput.name)
assertError("is empty", bridge.movePattern, part.id, 1, block.id)
assertError("is not empty", bridge.movePattern, part.id, 7, block.id, 5)

-- Extract into an inventory.
local out = bridge.extractPattern(part.id, 7, "bottom")
assertEq("minecraft:stone", bridge.decodePattern("bottom", out).primaryOutput.name)
assertEq(nil, bridge.getPatterns(part.id)[7])
assertError("is empty", bridge.extractPattern, part.id, 7, "bottom")
assertError("Provider slot out of range", bridge.extractPattern, part.id, 0, "bottom")

-- Fill the part provider with nine patterns; the tenth does not fit.
for i = 1, 9 do
  bridge.insertPattern(part.id, "top", encode("minecraft:gravel", { name = "minecraft:flint", count = i }))
end
assertError("is full", bridge.insertPattern, part.id, "top", gold)
assertError("is full", bridge.movePattern, block.id, 5, part.id)
local count = 0
for _ in pairs(bridge.getPatterns(part.id)) do count = count + 1 end
assertEq(9, count, "patterns in the part provider at the end")
