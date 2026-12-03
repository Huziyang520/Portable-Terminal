package com.portableterminal.config;

import java.util.Locale;

import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.TranslatableEnum;

/**
 * 容器方块名单的方向：黑名单（命中则不扫描）或白名单（只扫描命中的）。
 *
 * <p>选项名走 {@link TranslatableEnum}：原生配置屏幕对枚举默认只显示常量名，
 * 实现这个接口才会去查语言文件。</p>
 */
public enum BlockListMode implements TranslatableEnum {
	/** 命中 {@code blacklist} 的方块不扫描。 */
	BLACKLIST,
	/** 只扫描命中 {@code whitelist} 的方块。 */
	WHITELIST;

	@Override
	public Component getTranslatedName() {
		return Component.translatable(ConfigSchema.translationKey(ConfigSchema.KEY_LIST_MODE)
			+ "." + name().toLowerCase(Locale.ROOT));
	}
}
