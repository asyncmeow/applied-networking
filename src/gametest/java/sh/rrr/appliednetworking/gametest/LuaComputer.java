package sh.rrr.appliednetworking.gametest;

import dan200.computercraft.api.ComputerCraftAPI;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.LevelResource;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Runs a Lua test script on a real CC: Tweaked computer inside a game test.
 * <p>
 * The computer runs {@code prelude.lua} (assertion helpers) and then the test script, both copied from
 * {@code data/appliednetworking/lua/}. The computer writes {@code PASS} or {@code FAIL} and a traceback to a result
 * file in its own folder, which the game test then reads. Use a generous {@code timeoutTicks}: while waiting, each
 * tick takes at least 5 ms.
 */
final class LuaComputer {
    private final Path folder;
    private final Path resultFile;
    private @Nullable String result;

    private LuaComputer(Path folder) {
        this.folder = folder;
        this.resultFile = folder.resolve("result.txt");
    }

    /** Place an advanced computer at {@code relativePos}, give it the script as its startup file, and turn it on. */
    static LuaComputer start(GameTestHelper helper, BlockPos relativePos, String scriptName) {
        var server = helper.getLevel().getServer();
        int id = ComputerCraftAPI.createUniqueNumberedSaveDir(server, "computer");
        var folder = server.getWorldPath(LevelResource.ROOT).resolve("computercraft").resolve("computer").resolve(Integer.toString(id));
        try {
            Files.createDirectories(folder);
            // Separate files, so errors name the test file and its real line numbers.
            Files.writeString(folder.resolve("prelude.lua"), resource("prelude.lua"));
            Files.writeString(folder.resolve(scriptName), resource(scriptName));
            Files.writeString(folder.resolve("startup.lua"), "dofile(\"prelude.lua\")\nrunTest(function() dofile(\"" + scriptName + "\") end)\n");
            Files.deleteIfExists(folder.resolve("result.txt"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("computercraft", "computer_advanced"));
        helper.setBlock(relativePos, block);
        var be = helper.getBlockEntity(relativePos);
        if (be == null) throw new GameTestAssertException("No computer block entity");
        var tag = new CompoundTag();
        tag.putInt("ComputerId", id);
        tag.putBoolean("On", true);
        be.loadCustomOnly(tag, helper.getLevel().registryAccess());
        return new LuaComputer(folder);
    }

    /** Throws until the script has created the given file (or finished); use with {@code thenWaitUntil}. */
    void assertSignalled(String file) {
        if (Files.exists(folder.resolve(file))) return;
        if (Files.exists(resultFile)) {
            assertPassed();
            throw new GameTestAssertException("Lua test finished without creating " + file);
        }
        throttle();
        throw new GameTestAssertException("Waiting for the Lua test to create " + file);
    }

    /** Throws while the script is still running; use with {@code thenWaitUntil}. */
    void assertFinished() {
        if (result != null) return;
        try {
            if (Files.exists(resultFile)) {
                var text = Files.readString(resultFile, StandardCharsets.UTF_8);
                if (text.startsWith("PASS") || text.startsWith("FAIL")) {
                    result = text;
                    return;
                }
            }
        } catch (IOException ignored) {
            // Still being written.
        }
        throttle();
        throw new GameTestAssertException("Lua test still running");
    }

    /**
     * The game test server ticks as fast as it can, but the computer runs in real time on its own threads. Slow the
     * server down while we wait, so tick-based timeouts mean something.
     */
    static void throttle() {
        try {
            Thread.sleep(5);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Fails the game test with the Lua error if the script failed. Use it in {@code thenWaitUntil}, not
     * {@code thenExecute}: a failing {@code thenExecute} step does not stop the rest of the sequence, so a later step
     * would hide the Lua error.
     */
    void assertPassed() {
        assertFinished();
        if (!result.startsWith("PASS")) throw new GameTestAssertException("Lua test failed: " + result.substring(4).trim());
    }

    private static String resource(String name) {
        var path = "/data/appliednetworking/lua/" + name;
        try (InputStream stream = LuaComputer.class.getResourceAsStream(path)) {
            if (stream == null) throw new IllegalStateException("Missing test resource " + path);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
