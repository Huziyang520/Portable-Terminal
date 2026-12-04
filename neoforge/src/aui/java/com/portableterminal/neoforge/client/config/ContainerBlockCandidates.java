package com.portableterminal.neoforge.client.config;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.portableterminal.PortableTerminalMod;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 「可能是容器」的方块清单，供配置界面勾选。
 *
 * <p>只按方块实体类型从注册表静态筛选，<b>不构造任何方块实体实例</b>：构造外来方块实体会触发对方的
 * 静态初始化，在世界/组件尚未绑定时可能失败并污染类，之后游戏再用到就崩。判定为「有方块实体、且
 * 类型不在原版非容器黑名单里」，mod 侧可能混入少量非容器候选，仅影响勾选列表，不影响终端判定。</p>
 *
 * <p>结果只算一次并缓存。</p>
 */
final class ContainerBlockCandidates {

	private static List<Block> blocks;
	private static Set<String> ids;
	private static Map<Item, Integer> creativeOrder;
	private static boolean creativeOrderFromLevel;

	private ContainerBlockCandidates() {
	}

	static List<Block> all() {
		build();
		return blocks;
	}

	static boolean isCandidate(String blockId) {
		build();
		return ids.contains(blockId);
	}

	/** 预热：在第一次客户端 tick 里跑，把首次打开界面的开销挪到看不见的地方。 */
	static void warmUp() {
		build();
	}

	/** 1.21.1 的物品组件在注册期就已绑定，主菜单里建 ItemStack 也不会 NPE，这里无事可做。 */
	static void prepareIconComponents() {
	}

	/**
	 * 创造模式物品栏里的顺序（物品 → 序号）。
	 *
	 * <p>标签页内容由 vanilla 在进入世界时重建，主菜单阶段读到的是空列表；此时退回注册顺序，
	 * 进入世界后按 {@code level} 是否就绪重算一次。任何一步抛异常都只退回注册顺序，不影响界面。</p>
	 */
	static Map<Item, Integer> creativeOrder() {
		Minecraft minecraft = Minecraft.getInstance();
		boolean hasLevel = minecraft != null && minecraft.level != null;
		if (creativeOrder != null && (creativeOrderFromLevel || !hasLevel)) {
			return creativeOrder;
		}
		Map<Item, Integer> order = new HashMap<>();
		try {
			for (CreativeModeTab tab : CreativeModeTabs.allTabs()) {
				if (tab.getType() == CreativeModeTab.Type.SEARCH) {
					continue;
				}
				for (ItemStack stack : tab.getDisplayItems()) {
					order.putIfAbsent(stack.getItem(), order.size());
				}
			}
		} catch (Throwable t) {
			PortableTerminalMod.LOGGER.debug("Could not read the creative tab order", t);
		}
		Map<Item, Integer> merged = mergeWithRegistryOrder(order);
		creativeOrder = merged;
		creativeOrderFromLevel = hasLevel;
		return merged;
	}

	/** 创造列表里没有的物品按注册顺序排在后面，保证排序稳定且不会全部落到同一个 MAX。 */
	private static Map<Item, Integer> mergeWithRegistryOrder(Map<Item, Integer> order) {
		Map<Item, Integer> merged = new HashMap<>(order);
		int next = merged.size();
		for (Item item : BuiltInRegistries.ITEM) {
			if (!merged.containsKey(item)) {
				merged.put(item, next++);
			}
		}
		return merged;
	}

	/** 原版里带方块实体、但并不装物品的方块实体类型，按注册名排除，避免列表里全是告示牌/床/旗帜。 */
	private static final Set<String> NON_CONTAINER_TYPES = Set.of(
		"minecraft:sign", "minecraft:hanging_sign", "minecraft:banner", "minecraft:bed",
		"minecraft:skull", "minecraft:piston", "minecraft:enchanting_table", "minecraft:end_portal",
		"minecraft:end_gateway", "minecraft:beacon", "minecraft:mob_spawner", "minecraft:sculk_sensor",
		"minecraft:calibrated_sculk_sensor", "minecraft:sculk_catalyst", "minecraft:sculk_shrieker",
		"minecraft:beehive", "minecraft:brushable_block", "minecraft:structure_block", "minecraft:jigsaw",
		"minecraft:command_block", "minecraft:comparator", "minecraft:daylight_detector", "minecraft:bell",
		"minecraft:trial_spawner", "minecraft:vault", "minecraft:conduit", "minecraft:campfire");

	private static synchronized void build() {
		if (blocks != null) {
			return;
		}
		List<Block> found = new ArrayList<>();
		for (Block block : BuiltInRegistries.BLOCK) {
			if (!(block instanceof EntityBlock)) {
				continue;
			}
			BlockEntityType<?> type = findEntityType(block.defaultBlockState());
			if (type != null) {
				ResourceLocation key = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type);
				if (key != null && NON_CONTAINER_TYPES.contains(key.toString())) {
					continue;
				}
			}
			found.add(block);
		}
		found.sort((a, b) -> a.getName().getString().compareToIgnoreCase(b.getName().getString()));

		Set<String> collected = new HashSet<>();
		for (Block block : found) {
			collected.add(BuiltInRegistries.BLOCK.getKey(block).toString());
		}
		ids = collected;
		blocks = List.copyOf(found);
	}

	/** 反查方块状态对应的方块实体类型；只查注册表，不构造实例。 */
	private static BlockEntityType<?> findEntityType(BlockState state) {
		for (BlockEntityType<?> type : BuiltInRegistries.BLOCK_ENTITY_TYPE) {
			if (type.isValid(state)) {
				return type;
			}
		}
		return null;
	}
}
