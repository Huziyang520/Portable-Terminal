package com.portableterminal.forge.client.config;

import com.huziyang.neoconfigurationscreenport.forge.ConfigScreenRegistration;
import com.portableterminal.PortableTerminalMod;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.ModList;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;

/**
 * 配置屏的接线点：把原生分区屏换成带「编辑列表」入口的子类。
 *
 * <p>整个类只在带晴雪UI联动的构建里参与编译；其它区间由
 * {@code PortableTerminalForgeClient} 反射探测失败后退回原生配置屏。</p>
 */
public final class BlockListConfigScreens {

	public static final String AUI_MOD_ID = "apricityui";
	public static final String KEY_OPEN = "config.portableterminal.open_block_list";
	public static final String KEY_OPEN_TOOLTIP = "config.portableterminal.open_block_list.tooltip";

	private static boolean warmUpRequested;
	private static boolean warmedUp;

	private BlockListConfigScreens() {
	}

	public static void register(String modId) {
		ConfigScreenRegistration.register(modId, (mod, parent) -> createConfigScreen(modId, parent));
		warmUpOnFirstTick();
	}

	/**
	 * 造一个带「编辑列表」入口的配置屏。
	 *
	 * <p>模组列表和终端里的「配置」按钮必须走同一个工厂，否则从终端进去看不到编辑列表。</p>
	 */
	public static Screen createConfigScreen(String modId, Screen parent) {
		return new ConfigurationScreen(modId, parent, (screen, type, modConfig, title) ->
			new BlockListSectionScreen(screen, type, modConfig, title));
	}

	/** 候选方块要遍历注册表并逐个建方块实体，放在第一次客户端 tick 里跑，别让第一次开界面卡一下。 */
	private static void warmUpOnFirstTick() {
		if (warmUpRequested) {
			return;
		}
		warmUpRequested = true;
		// 1.20.x 没有 ClientTickEvent.Post，只有带 phase 的 ClientTickEvent。
		MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> {
			if (event.phase != TickEvent.Phase.END || warmedUp) {
				return;
			}
			warmedUp = true;
			try {
				ContainerBlockCandidates.warmUp();
			} catch (Throwable t) {
				PortableTerminalMod.LOGGER.debug("Container block warm-up failed", t);
			}
		});
	}

	/**
	 * 打开编辑页；晴雪UI 缺失时返回 {@code null}，由调用方给出提示。
	 *
	 * <p>页面类引用着晴雪UI 的类，缺前置时一碰就是 {@code NoClassDefFoundError}，
	 * 所以先判 mod 是否加载，再兜住链接期错误。</p>
	 */
	public static Screen createBlockList(Screen parent) {
		if (!ModList.get().isLoaded(AUI_MOD_ID)) {
			return null;
		}
		try {
			return new ContainerBlockListScreen(parent);
		} catch (Throwable t) {
			PortableTerminalMod.LOGGER.warn("Could not open the block list editor", t);
			return null;
		}
	}
}
