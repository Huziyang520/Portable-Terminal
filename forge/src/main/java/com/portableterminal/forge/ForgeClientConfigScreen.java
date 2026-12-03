package com.portableterminal.forge;

import com.portableterminal.PortableTerminalMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;

/**
 * 终端界面上的「打开配置」按钮。
 *
 * <p>界面由前置 Neo Configuration Screen Port 提供（运行期由玩家安装，不进 jar），与模组列表里的
 * 「配置」按钮是同一个界面。这个类只在客户端加载：{@link ForgePlatformHelper} 先判 dist 才会调用，
 * 专用服务端上不会解析到这里引用的客户端类。</p>
 */
final class ForgeClientConfigScreen {

	private ForgeClientConfigScreen() {
	}

	static boolean open(Object parent) {
		if (!(parent instanceof Screen screen)) {
			return false;
		}
		Minecraft.getInstance().setScreen(createConfigScreen(screen));
		return true;
	}

	/**
	 * 与模组列表同一个带「编辑列表」入口的工厂；未编入编辑器源集时退回原生配置屏。
	 *
	 * <p>缺少编辑列表正是因为终端入口原来直接 new 了原生屏，绕过了 section 工厂。</p>
	 */
	private static Screen createConfigScreen(Screen parent) {
		try {
			Class<?> screens = Class.forName("com.portableterminal.forge.client.config.BlockListConfigScreens");
			return (Screen) screens
				.getMethod("createConfigScreen", String.class, Screen.class)
				.invoke(null, PortableTerminalMod.MOD_ID, parent);
		} catch (ClassNotFoundException missing) {
			return new ConfigurationScreen(PortableTerminalMod.MOD_ID, parent);
		} catch (Throwable t) {
			PortableTerminalMod.LOGGER.warn("Could not open the block list config screen", t);
			return new ConfigurationScreen(PortableTerminalMod.MOD_ID, parent);
		}
	}
}
