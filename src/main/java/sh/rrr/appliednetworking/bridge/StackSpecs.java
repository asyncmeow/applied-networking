package sh.rrr.appliednetworking.bridge;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.GenericStack;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.peripheral.IComputerAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Converts between Lua values and AE2 stacks.
 * <p>
 * A stack is given as one of:
 * <ul>
 *     <li>an item id: {@code "minecraft:iron_ingot"} (one item);</li>
 *     <li>a table: {@code {name = "minecraft:iron_ingot", count = 2}}, {@code {fluid = "minecraft:water", amount = 1000}}
 *     or {@code {type = "fluid", name = "minecraft:water", amount = 1000}};</li>
 *     <li>a reference to an item in an inventory: {@code {inventory = "minecraft:chest_0", slot = 3}}. This keeps the
 *     item's components (enchantments, NBT, ...). The amount defaults to the size of the stack in that slot.</li>
 * </ul>
 * Stacks are described back to Lua as {@code {name, type, amount, displayName}}, plus {@code count} for items.
 */
public final class StackSpecs {
    public static final long FLUID_DEFAULT_AMOUNT = AEFluidKey.AMOUNT_BUCKET;

    private StackSpecs() {
    }

    public static GenericStack parse(IComputerAccess computer, @Nullable Object spec, String what) throws LuaException {
        if (spec instanceof String id) {
            return new GenericStack(itemKey(id, what), 1);
        }
        if (!(spec instanceof Map<?, ?> table)) {
            throw new LuaException(what + ": expected an item id or a table, got " + typeName(spec));
        }

        Long amount = optLong(table, "amount", what);
        if (amount == null) amount = optLong(table, "count", what);
        if (amount != null && amount <= 0) throw new LuaException(what + ": amount must be positive");

        Object inventory = table.get("inventory");
        if (inventory != null) {
            if (!(inventory instanceof String inventoryName)) throw new LuaException(what + ": 'inventory' must be a string");
            Long slot = optLong(table, "slot", what);
            if (slot == null) throw new LuaException(what + ": 'slot' is required with 'inventory'");
            var handler = Inventories.get(computer, inventoryName);
            var stack = handler.getStackInSlot(Inventories.slot(handler, (int) (long) slot, what + ": slot"));
            if (stack.isEmpty()) throw new LuaException(what + ": slot " + slot + " of '" + inventoryName + "' is empty");
            return new GenericStack(AEItemKey.of(stack), amount != null ? amount : stack.getCount());
        }

        Object fluid = table.get("fluid");
        Object name = table.get("name");
        Object type = table.get("type");
        if (fluid != null) {
            if (!(fluid instanceof String fluidId)) throw new LuaException(what + ": 'fluid' must be a string");
            return new GenericStack(fluidKey(fluidId, what), amount != null ? amount : FLUID_DEFAULT_AMOUNT);
        }
        if (!(name instanceof String id)) throw new LuaException(what + ": 'name' must be a string");
        if (type == null || "item".equals(type)) {
            return new GenericStack(itemKey(id, what), amount != null ? amount : 1);
        }
        if ("fluid".equals(type)) {
            return new GenericStack(fluidKey(id, what), amount != null ? amount : FLUID_DEFAULT_AMOUNT);
        }
        throw new LuaException(what + ": unknown type '" + type + "' (expected 'item' or 'fluid')");
    }

    /** Parse a stack that has to be a single item (crafting, stonecutting and smithing inputs). */
    public static AEItemKey parseItem(IComputerAccess computer, @Nullable Object spec, String what) throws LuaException {
        var stack = parse(computer, spec, what);
        if (!(stack.what() instanceof AEItemKey item)) throw new LuaException(what + ": must be an item");
        return item;
    }

    /**
     * Parse a list of stacks: a Lua table with keys 1..max. Holes (missing keys) stay empty, so callers can lay out
     * a pattern's slots exactly.
     */
    public static List<@Nullable GenericStack> parseList(IComputerAccess computer, @Nullable Object value, int max, String what) throws LuaException {
        if (!(value instanceof Map<?, ?> table)) throw new LuaException(what + ": expected a table, got " + typeName(value));
        List<GenericStack> result = new ArrayList<>();
        for (var entry : table.entrySet()) {
            int index = index(entry.getKey(), max, what);
            while (result.size() < index) result.add(null);
            result.set(index - 1, parse(computer, entry.getValue(), what + " " + index));
        }
        return result;
    }

    static int index(Object key, int max, String what) throws LuaException {
        if (key instanceof Number number) {
            double d = number.doubleValue();
            if (d == Math.floor(d) && d >= 1 && d <= max) return (int) d;
        }
        throw new LuaException(what + ": keys must be whole numbers from 1 to " + max + ", got " + key);
    }

    public static AEItemKey itemKey(String id, String what) throws LuaException {
        var location = ResourceLocation.tryParse(id);
        var item = location == null ? null : BuiltInRegistries.ITEM.getOptional(location).orElse(null);
        if (item == null || item == Items.AIR) throw new LuaException(what + ": unknown item '" + id + "'");
        return AEItemKey.of(item);
    }

    public static AEFluidKey fluidKey(String id, String what) throws LuaException {
        var location = ResourceLocation.tryParse(id);
        var fluid = location == null ? null : BuiltInRegistries.FLUID.getOptional(location).orElse(null);
        if (fluid == null || fluid == Fluids.EMPTY) throw new LuaException(what + ": unknown fluid '" + id + "'");
        return AEFluidKey.of(fluid);
    }

    @Nullable
    private static Long optLong(Map<?, ?> table, String key, String what) throws LuaException {
        Object value = table.get(key);
        if (value == null) return null;
        if (value instanceof Number number) {
            double d = number.doubleValue();
            if (d == Math.floor(d) && !Double.isInfinite(d)) return (long) d;
        }
        throw new LuaException(what + ": '" + key + "' must be a whole number");
    }

    static String typeName(@Nullable Object value) {
        if (value == null) return "nil";
        if (value instanceof String) return "string";
        if (value instanceof Number) return "number";
        if (value instanceof Boolean) return "boolean";
        if (value instanceof Map) return "table";
        return value.getClass().getSimpleName();
    }

    public static Map<String, Object> describe(GenericStack stack) {
        return describe(stack.what(), stack.amount());
    }

    public static Map<String, Object> describe(AEKey key, long amount) {
        Map<String, Object> result = new HashMap<>();
        result.put("name", key.getId().toString());
        result.put("type", keyTypeName(key.getType()));
        result.put("amount", amount);
        if (key instanceof AEItemKey) result.put("count", amount);
        result.put("displayName", key.getDisplayName().getString());
        return result;
    }

    public static Map<String, Object> describe(ItemStack stack) {
        return describe(AEItemKey.of(stack), stack.getCount());
    }

    private static String keyTypeName(AEKeyType type) {
        if (type == AEKeyType.items()) return "item";
        if (type == AEKeyType.fluids()) return "fluid";
        return type.getId().toString();
    }
}
