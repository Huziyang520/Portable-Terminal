package com.portableterminal.neoforge.client.config;

import java.util.Collection;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.gui.ConfigurationScreen.ConfigurationSectionScreen;
import net.neoforged.neoforge.client.gui.ConfigurationScreen.ConfigurationSectionScreen.Element;

/**
 * 「通用」分区屏，只比原生多一行：「编辑列表」入口。
 *
 * <p>这一行恒定出现；没装晴雪UI 时点它会弹一个说明框，而不是把入口藏起来——
 * 藏起来玩家只会以为是配置项丢了。</p>
 */
public final class BlockListSectionScreen extends ConfigurationSectionScreen {

	private static final String KEY_MISSING_TITLE = "gui.portableterminal.blocklist.missing_ui.title";
	private static final String KEY_MISSING_BODY = "gui.portableterminal.blocklist.missing_ui";

	public BlockListSectionScreen(Screen parent, ModConfig.Type type, ModConfig modConfig, Component title) {
		super(parent, type, modConfig, title);
	}

	@Override
	protected Collection<? extends Element> createSyntheticValues() {
		Button button = Button.builder(Component.translatable(BlockListConfigScreens.KEY_OPEN), pressed -> open())
			.width(Button.DEFAULT_WIDTH)
			.build();
		return List.of(new Element(
			Component.translatable(BlockListConfigScreens.KEY_OPEN),
			Component.translatable(BlockListConfigScreens.KEY_OPEN_TOOLTIP),
			button));
	}

	private void open() {
		if (this.minecraft == null) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		Screen screen = BlockListConfigScreens.createBlockList(this);
		if (screen != null) {
			minecraft.setScreenAndShow(screen);
			return;
		}
		Screen section = this;
		// 说明框允许 ESC：原生 AlertScreen 的 onClose 会掉到「没有界面」，
		// 这里重写 onClose 让 ESC 和「确定」一样回到分区屏。
		minecraft.setScreenAndShow(new AlertScreen(
			() -> minecraft.setScreenAndShow(section),
			Component.translatable(KEY_MISSING_TITLE),
			Component.translatable(KEY_MISSING_BODY),
			CommonComponents.GUI_OK,
			true) {
			@Override
			public void onClose() {
				minecraft.setScreenAndShow(section);
			}
		});
	}
}
