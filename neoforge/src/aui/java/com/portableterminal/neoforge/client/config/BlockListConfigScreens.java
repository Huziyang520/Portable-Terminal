package com.portableterminal.neoforge.client.config;

import net.minecraft.client.gui.screens.Screen;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/**
 * 配置屏的接线点：把原生分区屏换成带入口按钮的子类。
 *
 * <p>整个类只在带晴雪UI联动的构建里参与编译；其它区间由
 * {@code PortableTerminalNeoForge} 反射探测失败后退回原生配置屏。</p>
 */
public final class BlockListConfigScreens {

	public static final String AUI_MOD_ID = "apricityui";
	public static final String KEY_OPEN = "config.portableterminal.open_block_list";
	public static final String KEY_OPEN_TOOLTIP = "config.portableterminal.open_block_list.tooltip";

	private BlockListConfigScreens() {
	}

	public static void register(ModContainer container) {
		container.registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) ->
			new ConfigurationScreen(mod, parent, (screen, type, modConfig, title) ->
				new BlockListSectionScreen(screen, type, modConfig, title)));
	}

	public static Screen createBlockList(Screen parent) {
		return new ContainerBlockListScreen(parent);
	}
}
