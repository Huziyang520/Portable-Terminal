package com.portableterminal.neoforge.client.config;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.portableterminal.PortableTerminalMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 「可能是容器」的方块清单，供配置界面勾选。
 *
 * <p>判定方式是给每个带方块实体的方块建一个实例再看它是不是 {@link Container}：只按「有方块实体」
 * 筛会把告示牌、床、旗帜、头颅这些全算进来，而它们跟终端毫无关系。构造方块实体只是普通构造调用，
 * 任何实现抛异常就当作「不是容器」，不影响界面。</p>
 *
 * <p>结果只算一次并缓存：遍历注册表加数百次构造，每次开界面重算没有必要。</p>
 */
final class ContainerBlockCandidates {

	private static List<Block> blocks;
	private static Set<String> ids;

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
			return entity instanceof Container;
		} catch (Throwable t) {
			PortableTerminalMod.LOGGER.debug("Skipped block {} while collecting containers", block, t);
			return false;
		}
	}
}
