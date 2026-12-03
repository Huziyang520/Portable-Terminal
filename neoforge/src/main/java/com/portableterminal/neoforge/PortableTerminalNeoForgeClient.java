package com.portableterminal.neoforge;

import com.portableterminal.PortableTerminalClient;
import com.portableterminal.PortableTerminalMod;
import com.portableterminal.client.gui.PortableTerminalScreen;
import com.portableterminal.client.keybind.KeyBindHandler;
import com.portableterminal.menu.ModMenuTypes;
import com.portableterminal.network.TerminalCraftActionPacket;
import com.portableterminal.network.TerminalPlaceRecipePacket;
import com.portableterminal.network.TerminalItemsSyncPacket;
import com.portableterminal.platform.ClientSender;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@Mod(value = PortableTerminalMod.MOD_ID, dist = Dist.CLIENT)
public class PortableTerminalNeoForgeClient {

	public PortableTerminalNeoForgeClient(IEventBus modBus, ModContainer container) {
		PortableTerminalClient.initClient();

		ClientSender.install(ClientPacketDistributor::sendToServer);

		// 界面里的「配置」按钮：与模组列表走同一个带「编辑列表」入口的工厂，否则从终端进去看不到编辑列表。
		NeoForgePlatformHelper.setConfigScreenFactory(parent -> {
			if (!(parent instanceof net.minecraft.client.gui.screens.Screen screen)) {
				return null;
			}
			return createConfigScreen(container, screen);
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

		event.registrar("1").playToServer(TerminalCraftActionPacket.TYPE, TerminalCraftActionPacket.CODEC,
			(payload, context) -> context.enqueueWork(() ->
				TerminalCraftActionPacket.handleServer((net.minecraft.server.level.ServerPlayer) context.player(), payload)));

		event.registrar("1").playToServer(TerminalPlaceRecipePacket.TYPE, TerminalPlaceRecipePacket.CODEC,
			(payload, context) -> context.enqueueWork(() ->
				TerminalPlaceRecipePacket.handleServer((net.minecraft.server.level.ServerPlayer) context.player(), payload)));
	}

	private void registerKeyMappings(RegisterKeyMappingsEvent event) {
		KeyMapping.Category category = new KeyMapping.Category(KeyBindHandler.CATEGORY_ID);
		event.registerCategory(category);
		event.register(KeyBindHandler.createMapping(category));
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
	private static net.minecraft.client.gui.screens.Screen createConfigScreen(
			net.neoforged.fml.ModContainer container, net.minecraft.client.gui.screens.Screen parent) {
		try {
			Class<?> screens = Class.forName("com.portableterminal.neoforge.client.config.BlockListConfigScreens");
			return (net.minecraft.client.gui.screens.Screen) screens
				.getMethod("createConfigScreen", net.neoforged.fml.ModContainer.class,
					net.minecraft.client.gui.screens.Screen.class)
				.invoke(null, container, parent);
		} catch (ClassNotFoundException missing) {
			return new net.neoforged.neoforge.client.gui.ConfigurationScreen(container, parent);
		} catch (Throwable t) {
			PortableTerminalMod.LOGGER.warn("Could not open the block list config screen", t);
			return new net.neoforged.neoforge.client.gui.ConfigurationScreen(container, parent);
		}
	}
}
