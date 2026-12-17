-- Assertion helpers for the game tests. The test body runs inside runTest, which writes PASS or FAIL to result.txt.

local function describe(value)
  if type(value) == "table" then return textutils.serialise(value, { compact = true }) end
  return tostring(value)
end

function fail(message)
  error(message, 2)
end

function assertEq(expected, actual, message)
  if expected ~= actual then
    error((message and message .. ": " or "") .. "expected " .. describe(expected) .. ", got " .. describe(actual), 2)
  end
end

function assertTrue(value, message)
  if not value then error(message or "assertion failed", 2) end
end

--- Call fn and check that it fails with an error containing the given text.
function assertError(text, fn, ...)
  local ok, err = pcall(fn, ...)
  if ok then error("expected an error containing '" .. text .. "', but the call succeeded", 2) end
  if not tostring(err):find(text, 1, true) then
    error("expected an error containing '" .. text .. "', got '" .. tostring(err) .. "'", 2)
  end
end

function waitFor(condition, what)
  for _ = 1, 200 do
    if condition() then return end
    sleep(0.05)
  end
  error("timed out waiting for " .. what, 2)
end

function countItems(inventory, name)
  local total = 0
  for _, item in pairs(peripheral.call(inventory, "list")) do
    if item.name == name then total = total + item.count end
  end
  return total
end

function findBridge()
  local bridge
  waitFor(function()
    bridge = peripheral.find("me_pattern_bridge")
    return bridge ~= nil
  end, "the pattern bridge peripheral")
  return bridge
end

function runTest(body)
  local ok, err = xpcall(body, debug.traceback)
  -- Write then rename, so the game test never reads a half-written file.
  local file = fs.open("result.tmp", "w")
  file.write(ok and "PASS" or ("FAIL " .. tostring(err)))
  file.close()
  fs.move("result.tmp", "result.txt")
end
