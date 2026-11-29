package com.portableterminal.platform;

import java.nio.file.Path;

import com.portableterminal.inventory.ItemAccess;
import net.minecraft.core.BlockPos;
import com.portableterminal.platform.TerminalPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * The only loader-specific surface the shared code depends on.
 * Implementations are discovered through {@link Services}.
 */
public interface IPlatformHelper {

	/** Human readable loader name, used for logging only. */
	String getPlatformName();

	/** Directory where the client config file lives (`config/` on both loaders). */
	Path getConfigDir();

	boolean isModLoaded(String modId);

	/**
	 * 模组展示名（搜索用 {@code @mod}）；加载器查不到该 id 时返回 {@code null}。
	 * 默认返回 null，未实现的加载器退化为只按命名空间匹配。
	 */
	default String getModDisplayName(String modId) {
		return null;
	}

	boolean isDevelopmentEnvironment();

	/** Server to client delivery. Safe to call from the logical server on both loaders. */
	void sendToPlayer(ServerPlayer player, TerminalPayload payload);

	/**
	 * 取某个方块位置上的物品栏视图。
	 *
	 * <p>只按原版 {@code Container} 检索会漏掉大量模组容器：它们一般只通过各加载器的能力系统
	 * 暴露物品栏，并不实现 {@code Container}。这里由各加载器去查自己的能力并薄适配成 common 的
	 * {@link ItemAccess}（Fabric：{@code ItemStorage.SIDED}；NeoForge：{@code Capabilities.Item.BLOCK}），
	 * 通用规则在 common，两端不各写一套，也不针对任何具体模组。</p>
	 *
	 * @return 该位置的能力适配；该位置没有物品栏则返回 {@code null}
	 */
	ItemAccess findItemAccess(Level level, BlockPos pos);

	default String getEnvironmentName() {
		return isDevelopmentEnvironment() ? "development" : "production";
	}

	/**
	 * 打开本模组的配置界面；平台没有可用的配置界面时返回 {@code false}，调用方据此决定是否给出提示。
	 *
	 * <p>参数是 {@code Object} 而不是 {@code Screen}：这个接口在专用服务端也会被加载，
	 * 而 {@code Screen} 是客户端类。</p>
	 */
	default boolean openConfigScreen(Object parent) {
		return false;
	}
}
