package com.portableterminal.fabric.client.config;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

import com.portableterminal.PortableTerminalMod;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;

/**
 * 配置屏的接线点：把原生分区屏换成带「编辑列表」入口的子类。
 *
 * <p>编辑页引用着晴雪UI 的类，只在声明了该前置的区间参与编译；前置缺失或当前构建里没有
 * 那几个类时一律返回 {@code null}，由调用方给出说明框。</p>
 */
public final class BlockListConfigScreens {

	public static final String AUI_MOD_ID = "apricityui";
	public static final String KEY_OPEN = "config.portableterminal.open_block_list";
	public static final String KEY_OPEN_TOOLTIP = "config.portableterminal.open_block_list.tooltip";

	private static final String EDITOR_CLASS = "com.portableterminal.fabric.client.config.ContainerBlockListScreen";
	private static final String CANDIDATES_CLASS = "com.portableterminal.fabric.client.config.ContainerBlockCandidates";

	private static boolean warmUpRequested;
	private static boolean warmedUp;

	private BlockListConfigScreens() {
	}

	public static Screen createConfigScreen(Screen parent) {
		return new ConfigurationScreen(PortableTerminalMod.MOD_ID, parent, (screen, type, modConfig, title) ->
			new BlockListSectionScreen(screen, type, modConfig, title));
	}

	/** 候选方块要遍历注册表并逐个建方块实体，放在第一次客户端 tick 里跑，别让第一次开界面卡一下。 */
	public static void warmUpOnFirstTick() {
		if (warmUpRequested) {
			return;
		}
		warmUpRequested = true;
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (warmedUp) {
				return;
			}
			warmedUp = true;
			try {
				// 候选清单类只在带晴雪UI 的构建里存在，只能反射调用；类不在时这里会抛链接错误。
				Method warmUp = Class.forName(CANDIDATES_CLASS).getDeclaredMethod("warmUp");
				warmUp.setAccessible(true);
				warmUp.invoke(null);
			} catch (Throwable t) {
				PortableTerminalMod.LOGGER.debug("Container block warm-up failed", t);
			}
		});
	}

	/**
	 * 打开编辑页；晴雪UI 缺失或当前构建没有编辑页时返回 {@code null}，由调用方给出提示。
	 *
	 * <p>页面类引用着晴雪UI 的类，缺前置时一碰就是 {@code NoClassDefFoundError}，
	 * 所以先判 mod 是否加载，再兜住链接期错误。</p>
	 */
	public static Screen createBlockList(Screen parent) {
		if (!FabricLoader.getInstance().isModLoaded(AUI_MOD_ID)) {
			return null;
		}
		try {
			Constructor<?> constructor = Class.forName(EDITOR_CLASS).getConstructor(Screen.class);
			return (Screen) constructor.newInstance(parent);
		} catch (Throwable t) {
			PortableTerminalMod.LOGGER.warn("Could not open the block list editor", t);
			return null;
		}
	}
}
