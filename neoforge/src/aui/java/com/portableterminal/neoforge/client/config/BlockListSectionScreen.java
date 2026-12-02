package com.portableterminal.neoforge.client.config;

import java.util.Collection;
import java.util.List;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.gui.ConfigurationScreen.ConfigurationSectionScreen;
import net.neoforged.neoforge.client.gui.ConfigurationScreen.ConfigurationSectionScreen.Element;

/**
 * 「通用」分区屏，只比原生多一行：容器方块名单的可视化配置入口。
 *
 * <p>没有装晴雪UI 时这一行不出现，配置项本身仍然能在原生列表页里编辑。</p>
 */
public final class BlockListSectionScreen extends ConfigurationSectionScreen {

	public BlockListSectionScreen(Screen parent, ModConfig.Type type, ModConfig modConfig, Component title) {
		super(parent, type, modConfig, title);
	}

	@Override
	protected Collection<? extends Element> createSyntheticValues() {
		if (!ModList.get().isLoaded(BlockListConfigScreens.AUI_MOD_ID)) {
			return List.of();
		}
		Button button = Button.builder(Component.translatable(BlockListConfigScreens.KEY_OPEN), pressed -> open())
			.width(Button.DEFAULT_WIDTH)
			.build();
		return List.of(new Element(
			Component.translatable(BlockListConfigScreens.KEY_OPEN),
			Component.translatable(BlockListConfigScreens.KEY_OPEN_TOOLTIP),
			button));
	}

	private void open() {
		Screen screen = BlockListConfigScreens.createBlockList(this);
		if (screen != null && this.minecraft != null) {
			this.minecraft.gui.setScreen(screen);
		}
	}
}
