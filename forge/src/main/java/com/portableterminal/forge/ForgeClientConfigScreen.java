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
		Minecraft.getInstance().setScreen(new ConfigurationScreen(PortableTerminalMod.MOD_ID, screen));
		return true;
	}
}
