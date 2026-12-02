package com.portableterminal.neoforge.client.config;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.portableterminal.PortableTerminalMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.transfer.ResourceHandler;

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
	private static boolean allItemComponentsPrepared;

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
		prepareIconComponents();
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft != null && minecraft.level == null) {
			// 创造顺序要绑全物品组件并构建所有标签页，是首次开界面最重的一步；
			// 主菜单阶段先算好，打开列表时直接读缓存。
			creativeOrder();
		}
	}

	/**
	 * 给候选方块补一份「最小可用」物品组件，让主菜单里也能画出图标。
	 *
	 * <p>26.3 的物品组件由 {@code DATA_COMPONENT_INITIALIZERS} 在<b>世界加载</b>时统一绑定；
	 * 主菜单里没有世界，那份初始化器又依赖数据包标签（例如 {@code damage_type/is_fire}），
	 * 直接建会抛 `Missing tag`，所以这里只绑图标真正需要的两项：模型 id 与堆叠上限。
	 * 已经绑过（游戏内）的一律跳过；世界加载时 vanilla 会用完整组件把这些 holder 重新绑一遍。</p>
	 */
	static void prepareIconComponents() {
		for (Block block : all()) {
			Item item = block.asItem();
			if (item == Items.AIR) {
				continue;
			}
			Holder.Reference<Item> holder = item.builtInRegistryHolder();
			if (holder.areComponentsBound()) {
				continue;
			}
			try {
				holder.bindComponents(DataComponentMap.builder()
					.set(DataComponents.ITEM_MODEL, BuiltInRegistries.ITEM.getKey(item))
					.set(DataComponents.MAX_STACK_SIZE, 64)
					.build());
			} catch (Throwable t) {
				PortableTerminalMod.LOGGER.debug("Could not prepare icon components for {}", block, t);
			}
		}
	}

	/**
	 * 创造模式物品栏里的顺序（物品 → 序号）。
	 *
	 * <p>主菜单里没有世界，标签页内容原本是空的；这里先用最小组件把全部物品「点亮」，
	 * 再逐个标签页构建 displayItems，只取展示顺序，不写回 {@code CACHED_PARAMETERS}，
	 * 进入世界后 vanilla 仍会按真实参数重建。任何标签页构建失败都单独跳过，
	 * 最后用物品注册顺序补齐没进创造的条目（例如技术方块）。</p>
	 */
	static Map<Item, Integer> creativeOrder() {
		Minecraft minecraft = Minecraft.getInstance();
		boolean hasLevel = minecraft != null && minecraft.level != null;
		if (creativeOrder != null && (creativeOrderFromLevel || !hasLevel)) {
			return creativeOrder;
		}
		Map<Item, Integer> order = hasLevel ? creativeOrderFromLevel(minecraft) : creativeOrderWithoutLevel();
		creativeOrder = order;
		creativeOrderFromLevel = hasLevel;
		return order;
	}

	private static Map<Item, Integer> creativeOrderFromLevel(Minecraft minecraft) {
		Map<Item, Integer> order = new HashMap<>();
		try {
			LocalPlayer player = minecraft.player;
			if (minecraft.level instanceof ClientLevel clientLevel) {
				CreativeModeTabs.tryRebuildTabContents(
					clientLevel.enabledFeatures(),
					player != null && player.canUseGameMasterBlocks(),
					minecraft.level.registryAccess());
			}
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
		return mergeWithRegistryOrder(order);
	}

	private static Map<Item, Integer> creativeOrderWithoutLevel() {
		Map<Item, Integer> order = new HashMap<>();
		try {
			prepareAllItemComponents();
			CreativeModeTab.ItemDisplayParameters parameters = new CreativeModeTab.ItemDisplayParameters(
				FeatureFlags.DEFAULT_FLAGS, false,
				RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
			for (CreativeModeTab tab : CreativeModeTabs.allTabs()) {
				if (tab.getType() == CreativeModeTab.Type.SEARCH) {
					continue;
				}
				try {
					tab.buildContents(parameters);
				} catch (Throwable t) {
					PortableTerminalMod.LOGGER.debug("Could not build creative tab {}", tab, t);
				}
				for (ItemStack stack : tab.getDisplayItems()) {
					order.putIfAbsent(stack.getItem(), order.size());
				}
			}
		} catch (Throwable t) {
			PortableTerminalMod.LOGGER.debug("Could not build the creative tab order in the main menu", t);
		}
		return mergeWithRegistryOrder(order);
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

	/** 主菜单里所有物品都缺组件；建创造标签页要 new ItemStack，不补就会 NPE。 */
	private static void prepareAllItemComponents() {
		if (allItemComponentsPrepared) {
			return;
		}
		allItemComponentsPrepared = true;
		for (Item item : BuiltInRegistries.ITEM) {
			Holder.Reference<Item> holder = item.builtInRegistryHolder();
			if (holder.areComponentsBound()) {
				continue;
			}
			try {
				holder.bindComponents(DataComponentMap.builder()
					.set(DataComponents.ITEM_MODEL, BuiltInRegistries.ITEM.getKey(item))
					.set(DataComponents.MAX_STACK_SIZE, 64)
					.build());
			} catch (Throwable t) {
				PortableTerminalMod.LOGGER.debug("Could not prepare components for {}", item, t);
			}
		}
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
			return entity instanceof Container || entity instanceof ResourceHandler<?>;
		} catch (Throwable t) {
			PortableTerminalMod.LOGGER.debug("Skipped block {} while collecting containers", block, t);
			return false;
		}
	}
}
