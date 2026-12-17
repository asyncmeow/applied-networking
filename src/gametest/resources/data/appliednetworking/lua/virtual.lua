-- Layout: the bridge is a cable part facing this computer, on a network with an ME drive and a crafting CPU. The chest
-- above ("top") holds blank patterns, 4 cobblestone (slot 2) and one stone in each of slots 3-5, standing in for
-- whatever the computer's turtles would make. The chest below ("bottom") is the work chest.
--
-- The game test asks AE2 for 4 stone once this script writes ready.txt. The bridge takes one job at a time; the
-- script serves three and cancels the fourth.
local bridge = findBridge()
waitFor(function() return bridge.isConnected() end, "the bridge to connect")

-- Wait for a new job. CC drops events that arrive while a program is inside a peripheral call, so a
-- me_craft_request event can be missed: wake on the event or a timer, and look at getJobs() each time.
local seen = {}
local function waitForRequest()
  local deadline = os.clock() + 60
  while os.clock() < deadline do
    for _, job in ipairs(bridge.getJobs()) do
      if not seen[job.id] then
        seen[job.id] = true
        return job.id, job
      end
    end
    local timer = os.startTimer(0.2)
    while true do
      local event, a, b, c = os.pullEvent()
      if event == "me_craft_request" then
        -- Whenever the event does arrive, it must describe the job.
        assertEq(peripheral.getName(bridge), a, "event names the bridge")
        assertEq(b, c.id, "event's job id")
        assertEq("minecraft:cobblestone", c.inputs[1].name, "event's job inputs")
        break
      elseif event == "timer" and a == timer then
        break
      end
    end
  end
  error("no craft request arrived", 2)
end

-- Put the cobblestone into the network.
local moved = bridge.importToNetwork("top", 2)
assertEq(1, #moved)
assertEq("minecraft:cobblestone", moved[1].name)
assertEq(4, moved[1].count)
assertEq(0, countItems("top", "minecraft:cobblestone"))
assertEq(0, #bridge.importToNetwork("top", 2), "nothing left to import")

-- The bridge is a pattern provider with 36 slots.
local id = bridge.getProviderId()
local self
for _, provider in ipairs(bridge.getPatternProviders()) do
  if provider.id == id then self = provider end
end
assertTrue(self, "the bridge lists itself")
assertEq(true, self.bridge)
assertEq(36, self.slots)

local slot = bridge.encodeProcessingPattern { source = "top", inputs = { "minecraft:cobblestone" }, outputs = { "minecraft:stone" } }
assertEq(1, bridge.insertPattern(id, "top", slot))
assertEq("minecraft:stone", bridge.getPatterns(id)[1].primaryOutput.name)

assertEq(16, bridge.getMaxJobs(), "default job limit")
bridge.setMaxJobs(1)
assertEq(1, bridge.getMaxJobs())
assertError("at least 1", bridge.setMaxJobs, 0)
bridge.setPriority(5)
assertEq(5, bridge.getPriority())
assertEq(0, #bridge.getJobs())
assertError("No job 42", bridge.exportInputs, 42, "bottom")

local file = fs.open("ready.txt", "w")
file.close()

for n = 1, 3 do
  local jobId, job = waitForRequest()
  assertEq(jobId, job.id)
  assertEq(1, #job.inputs)
  assertEq("minecraft:cobblestone", job.inputs[1].name)
  assertEq(1, job.inputs[1].count)
  assertEq("minecraft:stone", job.outputs[1].name)
  assertEq("processing", job.pattern.type)
  local jobs = bridge.getJobs()
  assertEq(1, #jobs, "one job at a time")
  assertEq(jobId, jobs[1].id)

  assertError("still holds inputs", bridge.finishJob, jobId)
  assertError("is not an inventory or tank", bridge.exportInputs, jobId, peripheral.getName(bridge))
  assertError("does not exist", bridge.exportInputs, jobId, "nowhere")
  local exported = bridge.exportInputs(jobId, "bottom")
  assertEq(1, #exported)
  assertEq(1, exported[1].count)
  assertEq(0, #bridge.getJob(jobId).inputs)
  assertEq(n, countItems("bottom", "minecraft:cobblestone"))

  -- Hand the "crafted" stone back; AE2 gives it to the waiting crafting CPU.
  assertEq(1, bridge.importToNetwork("top", 2 + n)[1].count)
  bridge.finishJob(jobId)
  assertEq(nil, bridge.getJob(jobId))
end

-- Cancelling returns the inputs to the network.
local jobId = waitForRequest()
assertEq(1, #bridge.getJobs())
bridge.cancelJob(jobId)
assertEq(0, #bridge.getJobs())
assertError("No job", bridge.finishJob, jobId)
assertEq(3, countItems("bottom", "minecraft:cobblestone"))
