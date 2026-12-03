package com.portableterminal.neoforge;

import com.portableterminal.PortableTerminalClient;
import com.portableterminal.PortableTerminalMod;
import com.portableterminal.client.gui.PortableTerminalScreen;
import com.portableterminal.client.keybind.KeyBindHandler;
import com.portableterminal.menu.ModMenuTypes;
import com.portableterminal.network.TerminalItemsSyncPacket;
import com.portableterminal.platform.ClientSender;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@Mod(value = PortableTerminalMod.MOD_ID, dist = Dist.CLIENT)
public class PortableTerminalNeoForgeClient {

	public PortableTerminalNeoForgeClient(IEventBus modBus, ModContainer container) {
		PortableTerminalClient.initClient();

		// 1.21.x 的客户端发包入口与服务端同在一个类里。
		ClientSender.install(PacketDistributor::sendToServer);

		// 「打开设置」按键：原生配置屏幕只在这里引用，服务端永远加载不到它。
		NeoForgePlatformHelper.installConfigScreenOpener(parent -> {
			if (!(parent instanceof Screen screen)) {
				return false;
			}
			ModContainer self = ModList.get().getModContainerById(PortableTerminalMod.MOD_ID).orElse(null);
			if (self == null) {
				return false;
			}
			Minecraft.getInstance().setScreen(createConfigScreen(self, screen));
			return true;
		});

		modBus.addListener(this::registerPayloads);
		modBus.addListener(this::registerKeyMappings);
		modBus.addListener(this::registerMenuScreens);

		NeoForge.EVENT_BUS.addListener(this::onClientTick);
	}

	private void registerPayloads(RegisterPayloadHandlersEvent event) {
		event.registrar("1").playToClient(TerminalItemsSyncPacket.TYPE, TerminalItemsSyncPacket.CODEC,
			(payload, context) -> context.enqueueWork(() ->
				PortableTerminalClient.handleItemsSync(payload.items())));
	}

	private void registerKeyMappings(RegisterKeyMappingsEvent event) {
		// 本档没有 KeyMapping.Category 对象，分类就是一个翻译键字符串。
		event.register(KeyBindHandler.createMapping(KeyBindHandler.CATEGORY_KEY));
	}

	private void registerMenuScreens(RegisterMenuScreensEvent event) {
		event.register(ModMenuTypes.get(), PortableTerminalScreen::new);
	}

	private void onClientTick(ClientTickEvent.Post event) {
		PortableTerminalClient.tick(Minecraft.getInstance());
	}

	/**
	 * 终端里的「配置」按钮：与模组列表同一个带「编辑列表」入口的工厂。
	 *
	 * <p>编辑器接线类只在带晴雪UI 的构建里编入，共享代码不能直接引用，反射失败就退回原生配置屏。</p>
	 */
	private static Screen createConfigScreen(ModContainer container, Screen parent) {
		try {
			Class<?> screens = Class.forName("com.portableterminal.neoforge.client.config.BlockListConfigScreens");
			return (Screen) screens
				.getMethod("createConfigScreen", ModContainer.class, Screen.class)
				.invoke(null, container, parent);
		} catch (ClassNotFoundException missing) {
			return new ConfigurationScreen(container, parent);
		} catch (Throwable t) {
			PortableTerminalMod.LOGGER.warn("Could not open the block list config screen", t);
			return new ConfigurationScreen(container, parent);
		}
	}
}
