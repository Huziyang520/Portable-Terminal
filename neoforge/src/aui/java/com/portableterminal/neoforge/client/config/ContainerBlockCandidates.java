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
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentInitializers;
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
		Thread binder = new Thread(ContainerBlockCandidates::bindItemComponents, "portableterminal-components");
		binder.setDaemon(true);
		binder.start();
	}

	/**
	 * 提前把物品组件绑上，不然主菜单里（还没加载过任何世界）造不出 ItemStack，图标全空。
	 *
	 * <p>26.3 的物品组件由 {@code DATA_COMPONENT_INITIALIZERS} 统一绑定，正常是
	 * {@code ReloadableServerResources} 在世界加载时做的；这里提前做同一件事，世界加载时会再绑一次，幂等。
	 * 放在后台线程是因为要建上千个组件的映射，别卡住渲染线程。</p>
	 */
	private static void bindItemComponents() {
		try {
			HolderLookup.Provider provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
			for (DataComponentInitializers.PendingComponents<?> pending
				: BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(provider)) {
				pending.apply();
			}
		} catch (Throwable t) {
			PortableTerminalMod.LOGGER.warn("Could not bind item components early; block icons will stay hidden", t);
		}
	}

	/**
	 * 创造模式物品栏里的顺序（物品 → 序号），没有世界时返回空表。
	 *
	 * <p>标签页内容要现建：`displayItems` 在创造屏打开前是空的，而且建它需要世界注册表
	 * （主菜单里物品组件都还没绑定，建 ItemStack 会直接 NPE）。所以只在游戏内建一次并缓存。</p>
	 */
	static Map<Item, Integer> creativeOrder() {
		if (creativeOrder != null) {
			return creativeOrder;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft == null || minecraft.level == null) {
			return Map.of();
		}
		Map<Item, Integer> order = new HashMap<>();
		try {
			LocalPlayer player = minecraft.player;
			if (minecraft.level instanceof ClientLevel clientLevel) {
				CreativeModeTabs.tryRebuildTabContents(
					clientLevel.enabledFeatures(),
					player != null && player.canUseGameMasterBlocks(),
					minecraft.level.registryAccess());
			}
			int index = 0;
			for (CreativeModeTab tab : CreativeModeTabs.allTabs()) {
				for (ItemStack stack : tab.getDisplayItems()) {
					order.putIfAbsent(stack.getItem(), index++);
				}
			}
		} catch (Throwable t) {
			PortableTerminalMod.LOGGER.debug("Could not read the creative tab order", t);
		}
		creativeOrder = order;
		return order;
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
