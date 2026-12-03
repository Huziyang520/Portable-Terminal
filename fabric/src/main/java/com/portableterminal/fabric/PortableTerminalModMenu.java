package com.portableterminal.fabric;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * Fabric 侧模组列表的「配置」按钮。
 *
 * <p>真实界面由 {@link com.portableterminal.fabric.client.config.BlockListConfigScreens} 组装；
 * 工厂在打开列表时才构造界面，客户端初始化阶段不碰任何第三方配置类。</p>
 */
public class PortableTerminalModMenu implements ModMenuApi {

	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return parent -> com.portableterminal.fabric.client.config.BlockListConfigScreens.createConfigScreen(parent);
	}
}
