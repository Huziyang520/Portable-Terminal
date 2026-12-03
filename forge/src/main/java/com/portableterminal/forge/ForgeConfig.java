package com.portableterminal.forge;

import com.portableterminal.config.BlockListMode;
import com.portableterminal.config.ConfigSchema;
import com.portableterminal.config.InsertOrder;
import com.portableterminal.config.ModConfig;
import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;
import java.util.function.Predicate;

/**
 * Forge 1.20.1 的 spec。界面由 Neo Configuration Screen Port 提供，它直接读 Forge 的 ConfigTracker，
 * 所以这里只负责登记 spec 与把值刷进运行期快照。
 */
public final class ForgeConfig {

	private static final Predicate<Object> IS_STRING = value -> value instanceof String;

	private static final ForgeConfigSpec SPEC;
	private static final ForgeConfigSpec.BooleanValue MASTER_SWITCH;
	private static final ForgeConfigSpec.BooleanValue CRAFTING;
	private static final ForgeConfigSpec.BooleanValue SHOW_RECIPE_BOOK;
	private static final ForgeConfigSpec.IntValue SCAN_RADIUS;
	private static final ForgeConfigSpec.ConfigValue<List<? extends String>> BLACKLIST;
	private static final ForgeConfigSpec.EnumValue<BlockListMode> LIST_MODE;
	private static final ForgeConfigSpec.ConfigValue<List<? extends String>> WHITELIST;
	private static final ForgeConfigSpec.EnumValue<InsertOrder> INSERT_ORDER;

	static {
		ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
		builder.comment("Portable Terminal settings.").push(ConfigSchema.SECTION_GENERAL);

		MASTER_SWITCH = builder
			.comment("Turns the whole mod off when false.")
			.translation(ConfigSchema.translationKey(ConfigSchema.KEY_MASTER_SWITCH))
			.define(ConfigSchema.KEY_MASTER_SWITCH, ConfigSchema.DEFAULT_MASTER_SWITCH);

		SCAN_RADIUS = builder
			.comment("Container scan radius in blocks.", "Range 0-128.")
			.translation(ConfigSchema.translationKey(ConfigSchema.KEY_SCAN_RADIUS))
			.defineInRange(ConfigSchema.KEY_SCAN_RADIUS, ConfigSchema.DEFAULT_SCAN_RADIUS,
				ConfigSchema.MIN_SCAN_RADIUS, ConfigSchema.MAX_SCAN_RADIUS);

		CRAFTING = builder
			.comment("Shows a 3x3 crafting grid between the terminal and the player inventory.",
				"Reopen the terminal after changing this.")
			.translation(ConfigSchema.translationKey(ConfigSchema.KEY_CRAFTING))
			.define(ConfigSchema.KEY_CRAFTING, ConfigSchema.DEFAULT_CRAFTING);

		SHOW_RECIPE_BOOK = builder
			.comment("Shows the vanilla recipe book button in the crafting grid.")
			.translation(ConfigSchema.translationKey(ConfigSchema.KEY_SHOW_RECIPE_BOOK))
			.define(ConfigSchema.KEY_SHOW_RECIPE_BOOK, ConfigSchema.DEFAULT_SHOW_RECIPE_BOOK);

		BLACKLIST = builder
			.comment("Block ids the terminal ignores, for example minecraft:furnace.")
			.translation(ConfigSchema.translationKey(ConfigSchema.KEY_BLACKLIST))
			.defineListAllowEmpty(ConfigSchema.KEY_BLACKLIST, List.of(), IS_STRING);

		LIST_MODE = builder
			.comment("Which list decides what the terminal may scan.",
				"BLACKLIST = everything except the ignored blocks, WHITELIST = only the allowed blocks.")
			.translation(ConfigSchema.translationKey(ConfigSchema.KEY_LIST_MODE))
			.defineEnum(ConfigSchema.KEY_LIST_MODE, BlockListMode.BLACKLIST);

		WHITELIST = builder
			.comment("Block ids the terminal scans in whitelist mode, for example minecraft:chest.")
			.translation(ConfigSchema.translationKey(ConfigSchema.KEY_WHITELIST))
			.defineListAllowEmpty(ConfigSchema.KEY_WHITELIST, List.of(), IS_STRING);

		INSERT_ORDER = builder
			.comment("Which container gets items first when inserting.",
				"NEAREST = closest first, FARTHEST = farthest first, COORDINATES = by block position.")
			.translation(ConfigSchema.translationKey(ConfigSchema.KEY_INSERT_ORDER))
			.defineEnum(ConfigSchema.KEY_INSERT_ORDER, InsertOrder.NEAREST);

		builder.pop();
		SPEC = builder.build();
	}

	private ForgeConfig() {
	}

	public static ForgeConfigSpec spec() {
		return SPEC;
	}

	public static void applyAll() {
		if (!SPEC.isLoaded()) {
			return;
		}
		ModConfig.applyAll(MASTER_SWITCH.get(), SCAN_RADIUS.get(), List.copyOf(BLACKLIST.get()),
			LIST_MODE.get() == BlockListMode.WHITELIST, List.copyOf(WHITELIST.get()), INSERT_ORDER.get().name(),
			CRAFTING.get(), SHOW_RECIPE_BOOK.get());
	}
}
