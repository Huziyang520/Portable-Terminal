package com.portableterminal.neoforge.client.config;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.portableterminal.PortableTerminalMod;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * 「可能是容器」的方块清单，供配置界面勾选。
 *
 * <p>判定方式是给每个带方块实体的方块建一个实例，看它是不是 {@link Container} 或
 * {@link IItemHandler}：只按「有方块实体」筛会把告示牌、床、旗帜、头颅这些全算进来，而它们跟终端
 * 毫无关系。构造方块实体只是普通构造调用，任何实现抛异常就当作「不是容器」，不影响界面。</p>
 *
 * <p>结果只算一次并缓存：遍历注册表加数百次构造，每次开界面重算没有必要。</p>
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

	private static synchronized void build() {
		if (blocks != null) {
			return;
		}
		List<Block> found = new ArrayList<>();
		for (Block block : BuiltInRegistries.BLOCK) {
			if (!(block instanceof EntityBlock entityBlock)) {
				continue;
			}
			if (holdsItems(block, entityBlock)) {
				found.add(block);
			}
		}
		found.sort((a, b) -> a.getName().getString().compareToIgnoreCase(b.getName().getString()));

		Set<String> collected = new HashSet<>();
		for (Block block : found) {
			collected.add(BuiltInRegistries.BLOCK.getKey(block).toString());
		}
		ids = collected;
		blocks = List.copyOf(found);
	}

	private static boolean holdsItems(Block block, EntityBlock entityBlock) {
		BlockState state = block.defaultBlockState();
		try {
			BlockEntity entity = entityBlock.newBlockEntity(BlockPos.ZERO, state);
			return entity instanceof Container || entity instanceof IItemHandler;
		} catch (Throwable t) {
			PortableTerminalMod.LOGGER.debug("Skipped block {} while collecting containers", block, t);
			return false;
		}
	}
}
