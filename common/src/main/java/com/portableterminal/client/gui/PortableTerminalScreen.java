// Portions of this code (terminal GUI layout, slot rendering)
// are based on work by tom5454 (Tom's Simple Storage Mod),
// distributed under the MIT License. See LICENSE.toms-simple-storage for details.
package com.portableterminal.client.gui;

import com.portableterminal.PortableTerminalClient;
import com.portableterminal.config.ConfigSchema;
import com.portableterminal.config.ModConfig;
import com.portableterminal.menu.PortableTerminalLayout;
import com.portableterminal.menu.PortableTerminalMenu;
import com.portableterminal.network.TerminalCraftActionPacket;
import com.portableterminal.network.TerminalSlotClickPacket;
import com.portableterminal.platform.ClientSender;
import com.portableterminal.platform.Services;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.recipebook.GhostRecipe;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.client.gui.screens.recipebook.RecipeUpdateListener;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * The terminal GUI.
 *
 * <p>面板贴图按「表头 / 一行槽位 / 合成带 / 页脚」四段 1:1 分片：槽位带按行数重复，合成带只在
 * 合成功能开启时出现，因此同一套代码能画出任意行数、两种形态的界面。</p>
 *
 * <p>左侧一列方块按钮是自绘贴图按钮。没有禁用态：状态靠图标与悬浮提示表达。</p>
 *
 * <p>合成带开启时挂原版 {@link RecipeBookComponent}：配方书按钮、面板右移避让、ghost 材料显示与
 * 「点配方自动摆放」全部走原版那一套，取料来源由本模组的设置决定。</p>
 */
public class PortableTerminalScreen extends AbstractContainerScreen<PortableTerminalMenu>
	implements RecipeUpdateListener {

	private static final int COLS = PortableTerminalLayout.COLS;
	private static final int SLOT_SIZE = PortableTerminalLayout.SLOT_SIZE;
	private static final int TERM_LEFT = PortableTerminalLayout.TERM_LEFT;
	private static final int TERM_TOP = PortableTerminalLayout.TERM_TOP;
	private static final int SCROLLBAR_LEFT = PortableTerminalLayout.SCROLLBAR_LEFT;
	private static final int SCROLLBAR_WIDTH = PortableTerminalLayout.SCROLLBAR_WIDTH;
	private static final int SCROLLBAR_TOP = PortableTerminalLayout.SCROLLBAR_TOP;
	private static final int SCROLL_THUMB_MIN = PortableTerminalLayout.SCROLL_THUMB_MIN;
	private static final int BTN_SIZE = PortableTerminalLayout.BTN_SIZE;

	private static final int SEARCH_X = PortableTerminalLayout.SEARCH_X;
	private static final int SEARCH_Y = PortableTerminalLayout.SEARCH_Y;
	private static final int SEARCH_WIDTH = PortableTerminalLayout.SEARCH_WIDTH;
	private static final int SEARCH_HEIGHT = PortableTerminalLayout.SEARCH_HEIGHT;

	/** 按钮列只能待在面板左侧时，书右缘到面板左缘要留出的空隙（列宽 30 + 4）。 */
	private static final int RECIPE_BOOK_GAP = 34;
	/** 按钮列挪到配方面板上方后，书右缘到面板左缘只剩原版那道缝。 */
	private static final int BOOK_PANEL_GAP = 2;
	/** 按钮组底边到配方书顶边的间距。 */
	private static final int BOOK_COLUMN_GAP = 4;
	/** 配方书上方按钮组的列数（7 个按钮排成 4 + 3 两行）。 */
	private static final int BOOK_BUTTON_COLUMNS = 4;
	/** 原版配方书的 x 偏移（{@code RecipeBookComponent} 内部常量 86，界面宽度 147）。 */
	private static final int RECIPE_BOOK_OFFSET = 86;
	/** 原版知识之书按钮的贴图（20×18，按下态在下方 19px）。 */
	private static final ResourceLocation RECIPE_BUTTON_LOCATION =
		new ResourceLocation("textures/gui/recipe_button.png");

	private static final int COL_THUMB         = 0xFFC6C6C6;
	private static final int COL_TEXT          = 0xFF404040;
	private static final int COL_SCROLL_THUMB2 = 0xFF808080;
	/** 滚动条沟槽：左右各 1px 描边 + 中间填充，颜色取自面板贴图里的沟槽。 */
	private static final int COL_GROOVE_EDGE  = 0xFF000000;
	private static final int COL_GROOVE_FILL  = 0xFF2B2B2B;
	/** 面板底色（页脚首行那条沟槽封口黑线要用它盖掉）。 */
	private static final int COL_PANEL_BG     = 0xFFC6C6C6;
	/** 槽位行底部那条原版白线：贴图里这一分行没带，靠绘制补齐。 */
	private static final int COL_SLOT_BOTTOM  = 0xFFFFFFFF;

	/** 合成带是否显示（来自客户端配置，打开界面时定死；改配置需要重开终端）。 */
	private final boolean crafting;
	private final TerminalRecipeBook recipeBook;
	private boolean widthTooNarrow;

	private int rows;
	private int guiWidth;
	private int guiHeight;

	private EditBox searchBox;
	private String lastSearchText = "";
	private int lastMouseX;
	private int lastMouseY;
	private boolean draggingScrollbar = false;
	/** 左键按下时落到的终端槽位（-1 = 未按下 / 没有落在槽位上）。 */
	private int pressSlot = -1;
	/** 按下时是否按住 shift；拖拽经过新槽位时沿用这个取值，保持与首格动作一致。 */
	private boolean pressShift = false;
	/** 指针真的滑到另一格之后才升级成拖拽：单击路径完全不受影响。 */
	private boolean draggingQuickMove = false;
	private int lastQuickMoveSlot = -1;

	// 滚动条状态缓存：仅在用户主动滚动时更新，数据同步不触发重算，彻底避免闪烁
	private int cachedTotalRows;
	private int cachedScrollOffset;
	private int cachedMaxScroll;
	private boolean scrollbarDirty = true;
	/** JEI 每帧都会问一次避让区域，缓存住；布局/配方书状态一变就失效。 */
	private List<Rect2i> cachedExclusionAreas;

	public PortableTerminalScreen(PortableTerminalMenu menu, Inventory playerInventory, Component title) {
		this(menu, playerInventory, title, ModConfig.craftingEnabled);
	}

	private PortableTerminalScreen(PortableTerminalMenu menu, Inventory playerInventory, Component title,
			boolean crafting) {
		super(menu, playerInventory, title);
		this.crafting = crafting;
		this.recipeBook = new TerminalRecipeBook(menu);
		this.rows = PortableTerminalLayout.clampRows(menu.getRows());
		this.guiWidth = PortableTerminalLayout.IMAGE_WIDTH;
		this.guiHeight = PortableTerminalLayout.imageHeight(this.rows, crafting);
		// 1.20.1 的尺寸是这两个 protected 字段，而不是构造器参数。
		this.imageWidth = this.guiWidth;
		this.imageHeight = this.guiHeight;
		this.cachedTotalRows = this.rows;
		this.titleLabelX = PortableTerminalLayout.PADDING;
		this.titleLabelY = 5;
		this.inventoryLabelX = PortableTerminalLayout.PADDING;
		this.inventoryLabelY = PortableTerminalLayout.invTop(this.rows, crafting) - 11;
	}

	// ==================== 初始化 ====================

	/** 合成带 + 配方书都开启时，配方书才有意义。 */
	private boolean recipeBookEnabled() {
		return this.crafting && ModConfig.showRecipeBook;
	}

	private boolean recipeBookOpen() {
		return recipeBookEnabled() && this.recipeBook.isVisible();
	}

	@Override
	protected void init() {
		super.init();
		// 面板高度跟着显示行数走，所以自己按 guiHeight 居中，不用原版的 imageHeight 居中。
		this.cachedExclusionAreas = null;
		this.rows = Math.min(this.rows, maxRowsForScreen());
		this.menu.applyViewLayout(this.rows, this.crafting);
		// 客户端自己那份菜单不会收到打开包里的偏好，这里按本地状态对齐一次（服务端由打开包带上）
		this.menu.setCraftingModes(ModConfig.craftSource, ModConfig.clearDestination);
		this.guiHeight = PortableTerminalLayout.imageHeight(this.rows, this.crafting);
		this.imageHeight = this.guiHeight;
		this.inventoryLabelY = PortableTerminalLayout.invTop(this.rows, this.crafting) - 11;
		this.topPos = (this.height - this.guiHeight) / 2;

		this.widthTooNarrow = this.width < 379;
		this.recipeBook.init(this.width, this.height, this.minecraft, this.widthTooNarrow, this.menu);
		this.addWidget(this.recipeBook);
		this.leftPos = screenLeft();

		// 打开界面即接管服务器同步包；关闭时归还（见 onClose）
		PortableTerminalClient.setSyncReceiver(this::onItemsSynced);

		this.searchBox = new EditBox(
			this.font,
			this.leftPos + SEARCH_X,
			this.topPos + SEARCH_Y,
			SEARCH_WIDTH,
			SEARCH_HEIGHT,
			Component.translatable("gui.portableterminal.search_hint")
		);
		this.searchBox.setMaxLength(60);
		this.searchBox.setBordered(true);
		this.searchBox.setValue(lastSearchText);
		this.searchBox.setResponder(this::onSearchChanged);
		this.addRenderableWidget(this.searchBox);

		addRecipeBookButton();
		addClearGridButton();
		createButtons();
		this.menu.updateTerminalSlots();
	}

	/**
	 * 行数上限按屏幕高度算：整块面板（表头 + 槽位带 + 合成带 + 页脚）不得超出屏幕，
	 * 否则会把背包行裁掉。下限仍是 3 行。
	 */
	private int maxRowsForScreen() {
		int fixed = PortableTerminalLayout.imageHeight(0, this.crafting);
		int fit = (this.height - fixed) / SLOT_SIZE;
		return Math.max(PortableTerminalLayout.MIN_ROWS,
			Math.min(PortableTerminalLayout.MAX_ROWS, fit));
	}

	/**
	 * 配方书打开且屏幕够宽时面板整体右移，给书让出位置。
	 *
	 * <p>书的实际位置由 {@code (width - 147) / 2 - 86} 决定，所以面板左缘按书的右缘算，
	 * 不能沿用原版 {@code updateScreenPosition}（那是按 176 宽界面写死的）。按钮列挪到书上方时
	 * 中间只留原版那道缝，否则要留出按钮列的宽度。</p>
	 */
	private int screenLeft() {
		if (recipeBookOpen() && !this.widthTooNarrow) {
			int bookLeft = bookLeftOnScreen();
			int bookRight = bookLeft + RecipeBookComponent.IMAGE_WIDTH;
			int left = bookRight + (buttonsAboveBook() ? BOOK_PANEL_GAP : RECIPE_BOOK_GAP);
			int maxLeft = this.width - this.guiWidth;
			return Math.max(0, Math.min(left, maxLeft));
		}
		return (this.width - this.guiWidth) / 2;
	}

	// ==================== 左侧按钮列定位 ====================

	/**
	 * 配方书打开时按钮组一律挪到书上方的空白里，面板因此可以紧贴书。
	 *
	 * <p>横排而不是竖排：书上方只有一窄条，竖排 7 个按钮放不下（屏幕 GUI 高不够时整列会压到书上）。</p>
	 */
	private boolean buttonsAboveBook() {
		return recipeBookOpen() && !this.widthTooNarrow;
	}

	private int bookLeftOnScreen() {
		return (this.width - RecipeBookComponent.IMAGE_WIDTH) / 2 - RECIPE_BOOK_OFFSET;
	}

	private int bookTopOnScreen() {
		return (this.height - RecipeBookComponent.IMAGE_HEIGHT) / 2;
	}

	private int bookButtonRows() {
		return (PortableTerminalLayout.BUTTON_COUNT + BOOK_BUTTON_COLUMNS - 1) / BOOK_BUTTON_COLUMNS;
	}

	private int bookButtonGroupWidth() {
		return BOOK_BUTTON_COLUMNS * PortableTerminalLayout.BTN_PITCH - PortableTerminalLayout.BTN_GAP;
	}

	private int bookButtonGroupHeight() {
		return bookButtonRows() * PortableTerminalLayout.BTN_PITCH - PortableTerminalLayout.BTN_GAP;
	}

	/** 按钮组左缘：书上方时居中于书上，否则贴在面板左外侧。 */
	private int buttonColumnLeft() {
		if (buttonsAboveBook()) {
			return bookLeftOnScreen()
				+ (RecipeBookComponent.IMAGE_WIDTH - bookButtonGroupWidth()) / 2;
		}
		return this.leftPos + PortableTerminalLayout.SORT_BTN_X;
	}

	/**
	 * 按钮组顶边。
	 *
	 * <p>贴面板放时列底不得压到副手槽（外框比槽位再向外 5px），行数少的面板整列上移补足；
	 * 上移到面板顶边仍不够时保持顶边，此时面板本身已经低于列高。</p>
	 */
	private int buttonColumnTop() {
		if (buttonsAboveBook()) {
			return Math.max(0, bookTopOnScreen() - BOOK_COLUMN_GAP - bookButtonGroupHeight());
		}
		int columnHeight = PortableTerminalLayout.buttonColumnHeight();
		int avoidBottom = this.topPos + PortableTerminalLayout.offhandY(this.rows, this.crafting) - 5;
		int top = this.topPos + PortableTerminalLayout.SORT_BTN_Y;
		if (avoidBottom - columnHeight < top) {
			top = Math.max(this.topPos, avoidBottom - columnHeight);
		}
		return top;
	}

	private int buttonGroupWidth() {
		return buttonsAboveBook() ? bookButtonGroupWidth() : BTN_SIZE;
	}

	private int buttonGroupHeight() {
		return buttonsAboveBook() ? bookButtonGroupHeight() : PortableTerminalLayout.buttonColumnHeight();
	}

	/** 按钮组内第 {@code index} 个按钮的屏幕坐标（横排时 4 个一行）。 */
	private int[] buttonPosition(int index) {
		if (buttonsAboveBook()) {
			int col = index % BOOK_BUTTON_COLUMNS;
			int row = index / BOOK_BUTTON_COLUMNS;
			return new int[] {
				buttonColumnLeft() + col * PortableTerminalLayout.BTN_PITCH,
				buttonColumnTop() + row * PortableTerminalLayout.BTN_PITCH
			};
		}
		return new int[] {
			buttonColumnLeft(),
			buttonColumnTop() + index * PortableTerminalLayout.BTN_PITCH
		};
	}

	/** 点在按钮组占用的那块矩形里（用于把「书左侧空白」的吞点击让开）。 */
	private boolean isInButtonColumn(double mouseX, double mouseY) {
		int x = buttonColumnLeft();
		int y = buttonColumnTop();
		return mouseX >= x && mouseX < x + buttonGroupWidth()
			&& mouseY >= y && mouseY < y + buttonGroupHeight();
	}

	/** 配方书按钮贴在合成带左端（与工作台一样靠左）；关闭合成时挪出屏幕。 */
	private int[] recipeBookButtonPosition() {
		if (!this.crafting) {
			return new int[] {-10000, -10000};
		}
		int bandTop = this.topPos + PortableTerminalLayout.craftBandTop(this.rows);
		return new int[] {
			this.leftPos + PortableTerminalLayout.RECIPE_BUTTON_X,
			bandTop + PortableTerminalLayout.RECIPE_BUTTON_Y
		};
	}

	private void addRecipeBookButton() {
		if (!recipeBookEnabled()) {
			return;
		}
		int[] pos = recipeBookButtonPosition();
		this.addRenderableWidget(new ImageButton(pos[0], pos[1],
			PortableTerminalLayout.RECIPE_BUTTON_WIDTH, PortableTerminalLayout.RECIPE_BUTTON_HEIGHT,
			0, 0, 19, RECIPE_BUTTON_LOCATION, button -> {
				this.recipeBook.toggleVisibility();
				// 面板位置、搜索框、左侧按钮、配方书按钮全都跟着书的状态走，重建一次最稳。
				this.rebuildWidgets();
			}));
	}

	/** 九宫格右上格右边的「清空合成栏」按键：比左侧按钮小一圈，居中在原占位上。 */
	private void addClearGridButton() {
		if (!this.crafting) {
			return;
		}
		int bandTop = this.topPos + PortableTerminalLayout.craftBandTop(this.rows);
		int inset = (BTN_SIZE - PortableTerminalLayout.CLEAR_GRID_BTN_SIZE) / 2;
		this.addRenderableWidget(new IconButton(
			this.leftPos + PortableTerminalLayout.CLEAR_GRID_BTN_X + inset,
			bandTop + PortableTerminalLayout.CLEAR_GRID_BTN_Y + inset,
			PortableTerminalLayout.CLEAR_GRID_BTN_SIZE,
			() -> PortableTerminalLayout.CLEAR_GRID_SPRITE, false,
			() -> Component.translatable("gui.portableterminal.clear_grid"),
			() -> false,
			this::clearCraftingGrid));
	}

	private void createButtons() {
		// 按钮位置统一由 buttonPosition 算：行数变化、配方书开关都会挪动整组。
		// 顺序即 layout 里的 SORT_MODE / SORT_DIR / ROWS_UP / ROWS_DOWN / CRAFT_SRC / CLEAR_DST / CONFIG。

		// 排序类型：图标就是当前类型，点击循环切换
		int[] mode = buttonPosition(0);
		this.addRenderableWidget(new IconButton(
			mode[0], mode[1],
			() -> PortableTerminalLayout.sortIconSprite(this.menu.getSortMode()), false,
			() -> this.menu.getSortName(this.menu.getSortMode()),
			() -> false,
			this.menu::cycleSortMode));

		// 排序方向：正序 / 倒序
		int[] dir = buttonPosition(1);
		this.addRenderableWidget(new IconButton(
			dir[0], dir[1],
			() -> this.menu.isSortAscending()
				? PortableTerminalLayout.SORT_ASC_SPRITE : PortableTerminalLayout.SORT_DESC_SPRITE, true,
			() -> Component.translatable(this.menu.isSortAscending()
				? "gui.portableterminal.sort.asc" : "gui.portableterminal.sort.desc"),
			() -> false,
			this.menu::toggleSortDirection));

		int[] up = buttonPosition(2);
		this.addRenderableWidget(new IconButton(
			up[0], up[1],
			() -> PortableTerminalLayout.PLUS_SPRITE, true,
			() -> Component.translatable("gui.portableterminal.rows.up"),
			() -> false,
			() -> changeRows(1)));
		int[] down = buttonPosition(3);
		this.addRenderableWidget(new IconButton(
			down[0], down[1],
			() -> PortableTerminalLayout.MINUS_SPRITE, true,
			() -> Component.translatable("gui.portableterminal.rows.down"),
			() -> false,
			() -> changeRows(-1)));

		int[] src = buttonPosition(4);
		this.addRenderableWidget(new IconButton(
			src[0], src[1],
			() -> PortableTerminalLayout.CRAFT_SOURCE_SPRITES[this.menu.getCraftSource()], true,
			() -> Component.translatable("gui.portableterminal.craft_source."
				+ ConfigSchema.CRAFT_SOURCE_KEYS[this.menu.getCraftSource()]),
			() -> false,
			this::cycleCraftSource));

		int[] dst = buttonPosition(5);
		this.addRenderableWidget(new IconButton(
			dst[0], dst[1],
			() -> PortableTerminalLayout.CLEAR_DEST_SPRITES[this.menu.getClearDestination()], true,
			() -> Component.translatable("gui.portableterminal.clear_dest."
				+ ConfigSchema.CLEAR_DEST_KEYS[this.menu.getClearDestination()]),
			() -> false,
			this::toggleClearDestination));

		int[] config = buttonPosition(6);
		this.addRenderableWidget(new IconButton(
			config[0], config[1],
			() -> PortableTerminalLayout.CONFIG_SPRITE, true,
			() -> Component.translatable("gui.portableterminal.open_config"),
			() -> false,
			() -> Services.PLATFORM.openConfigScreen(this)));
	}

	private void cycleCraftSource() {
		int next = (this.menu.getCraftSource() + 1) % ConfigSchema.CRAFT_SOURCE_COUNT;
		this.menu.setCraftingModes(next, this.menu.getClearDestination());
		ModConfig.craftSource = next;
		ModConfig.saveState();
		ClientSender.sendToServer(TerminalCraftActionPacket.setModes(next, this.menu.getClearDestination()));
	}

	private void toggleClearDestination() {
		int next = (this.menu.getClearDestination() + 1) % ConfigSchema.CLEAR_DEST_COUNT;
		this.menu.setCraftingModes(this.menu.getCraftSource(), next);
		ModConfig.clearDestination = next;
		ModConfig.saveState();
		ClientSender.sendToServer(TerminalCraftActionPacket.setModes(this.menu.getCraftSource(), next));
	}

	private void clearCraftingGrid() {
		ClientSender.sendToServer(TerminalCraftActionPacket.clearGrid());
	}

	/**
	 * 切换显示行数。
	 *
	 * <p>槽位总数固定，行数只是布局：就地重建槽位与面板尺寸即可，**不重开界面**。
	 * 重开（{@code Minecraft.setScreen}）会让原版 {@code MouseHandler.releaseMouse()}
	 * 把光标挪到窗口正中，那不是按键该有的行为。</p>
	 */
	private void changeRows(int delta) {
		int next = Math.max(PortableTerminalLayout.MIN_ROWS,
			Math.min(maxRowsForScreen(), PortableTerminalLayout.clampRows(this.rows + delta)));
		if (next == this.rows) {
			return;
		}
		this.rows = next;
		this.scrollbarDirty = true;
		ModConfig.setRows(next);
		this.menu.applyViewLayout(next, this.crafting);
		this.guiHeight = PortableTerminalLayout.imageHeight(this.rows, this.crafting);
		this.imageHeight = this.guiHeight;
		this.inventoryLabelY = PortableTerminalLayout.invTop(next, this.crafting) - 11;
		this.topPos = (this.height - this.guiHeight) / 2;
		this.leftPos = screenLeft();
		this.cachedExclusionAreas = null;
		this.rebuildWidgets();
	}

	private void onItemsSynced(List<ItemStack> items) {
		this.menu.setAggregatedItemsFromServer(items);
		// 物品数变了，滑块长度/位置都得跟着重算，否则会一直显示开界面那一帧的旧比例。
		this.scrollbarDirty = true;
	}

	private void onSearchChanged(String value) {
		this.lastSearchText = value;
		this.menu.applySearchFilter(value);
		// 搜索结果的行数变了，滑块长度要跟着重算。
		this.scrollbarDirty = true;
	}

	@Override
	public void onClose() {
		PortableTerminalClient.setSyncReceiver(null);
		super.onClose();
	}

	// ==================== 配方书 ====================

	@Override
	public void recipesUpdated() {
		if (recipeBookEnabled()) {
			this.recipeBook.recipesUpdated();
		}
	}

	@Override
	public RecipeBookComponent getRecipeBookComponent() {
		return this.recipeBook;
	}

	@Override
	protected void containerTick() {
		super.containerTick();
		this.recipeBook.tick();
	}

	@Override
	protected void slotClicked(Slot slot, int slotId, int buttonNum, ClickType clickType) {
		super.slotClicked(slot, slotId, buttonNum, clickType);
		this.recipeBook.slotClicked(slot);
	}

	@Override
	public boolean charTyped(char codePoint, int modifiers) {
		return (recipeBookOpen() && this.recipeBook.charTyped(codePoint, modifiers))
			|| super.charTyped(codePoint, modifiers);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (this.searchBox != null && this.getFocused() == this.searchBox) {
			if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
				this.searchBox.setFocused(false);
				this.setFocused(null);
				return true;
			}
			this.searchBox.keyPressed(keyCode, scanCode, modifiers);
			return true;
		}
		// 配方书自己的搜索框与「ESC 关书」先处理，剩下的才交回原版（含 ESC 关界面）。
		// 注意只在书真的画出来时才转发，否则书的数据仍是「打开」状态会白吃一次 ESC。
		if (recipeBookOpen() && this.recipeBook.keyPressed(keyCode, scanCode, modifiers)) {
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	protected boolean isHovering(int left, int top, int w, int h, double xm, double ym) {
		// 屏幕太窄时配方书压住面板，此时面板上的槽位不该再响应悬停
		return (!this.widthTooNarrow || !recipeBookOpen()) && super.isHovering(left, top, w, h, xm, ym);
	}

	@Override
	protected boolean hasClickedOutside(double mx, double my, int xo, int yo, int button) {
		// 左侧按钮列与副手槽都在面板外：它们也算「界面内」，否则点副手会被当成点外面，
		// 原版就会关界面并把光标上的物品丢掉。
		// 左侧按钮列的位置随行数 / 配方书状态变化（可能跑到书上方的屏幕顶端），一并算进来。
		int minX = Math.min(buttonColumnLeft(), this.leftPos + PortableTerminalLayout.OFFHAND_X - 5) - 2;
		int minY = Math.min(yo, buttonColumnTop());
		int maxX = xo + this.guiWidth;
		boolean outside = mx < minX || my < minY || mx >= maxX || my >= yo + this.guiHeight;
		if (!recipeBookOpen()) {
			// 书没显示（或配置关掉了）时不能问它：它会答「点在书里」，导致点外面关不掉终端
			return outside;
		}
		return this.recipeBook.hasClickedOutside(mx, my, this.leftPos, this.topPos, this.guiWidth, this.guiHeight,
			button) && outside;
	}

	// ==================== 背景：四段面板贴图 ====================

	/**
	 * 外部 UI（JEI）需要避让的区域，屏幕坐标系：面板本身、按钮组，以及打开着的配方书。
	 */
	public List<Rect2i> getExclusionAreas() {
		if (this.cachedExclusionAreas != null) {
			return this.cachedExclusionAreas;
		}
		List<Rect2i> areas = new ArrayList<>();
		areas.add(new Rect2i(this.leftPos, this.topPos, this.guiWidth, this.guiHeight));
		// 按钮组：位置与排布随行数、配方书状态变化，按实际坐标报，别用固定常量。
		areas.add(new Rect2i(buttonColumnLeft(), buttonColumnTop(), buttonGroupWidth(), buttonGroupHeight()));
		// 副手槽连同它的外框（比槽位外扩 5px）。
		areas.add(new Rect2i(this.leftPos + PortableTerminalLayout.OFFHAND_X - 5,
			this.topPos + PortableTerminalLayout.offhandY(this.rows, this.crafting) - 5,
			SLOT_SIZE + 8, SLOT_SIZE + 8));
		if (recipeBookOpen()) {
			areas.add(new Rect2i(bookLeftOnScreen(), bookTopOnScreen(),
				RecipeBookComponent.IMAGE_WIDTH, RecipeBookComponent.IMAGE_HEIGHT));
		}
		this.cachedExclusionAreas = List.copyOf(areas);
		return this.cachedExclusionAreas;
	}

	/**
	 * 1.20.1 没有 GUI sprite 图集：blitSprite 的等价写法是带纹理尺寸的 {@code blit} 子矩形版本。
	 * 参数顺序与原 blitSprite(贴图, 源宽, 源高, u, v, x, y, 宽, 高) 一一对应。
	 */
	private static void blitRegion(GuiGraphics gfx, ResourceLocation texture, int srcW, int srcH, int u, int v, int x, int y, int w, int h) {
		gfx.blit(texture, x, y, (float) u, (float) v, w, h, srcW, srcH);
	}

	@Override
	protected void renderBg(GuiGraphics gfx, float partialTick, int mouseX, int mouseY) {
		this.lastMouseX = mouseX;
		this.lastMouseY = mouseY;

		ResourceLocation texture = this.crafting
			? PortableTerminalLayout.PANEL_CRAFTING_SPRITE : PortableTerminalLayout.PANEL_SPRITE;
		int srcW = PortableTerminalLayout.PANEL_SOURCE_WIDTH;
		int srcH = this.crafting
			? PortableTerminalLayout.PANEL_CRAFTING_SOURCE_HEIGHT : PortableTerminalLayout.PANEL_SOURCE_HEIGHT;
		int footerSrcY = this.crafting
			? PortableTerminalLayout.PANEL_FOOTER_CRAFTING_SRC_Y
			: PortableTerminalLayout.PANEL_FOOTER_SRC_Y;
		int headerH = PortableTerminalLayout.PANEL_HEADER_HEIGHT;
		int x = this.leftPos;
		int y = this.topPos;

		// 同一张贴图分四段 1:1 贴：表头 / 一行槽位（按行数重复）/ 合成带 / 页脚。
		// 不能用九宫格缩放：它会按目标高度的一半钳制每条边，页脚高于面板一半时中间带
		// 会被取成长度不对的片段，格子与物品就会错位（行数越少越明显）。
		blitRegion(gfx, texture, srcW, srcH, 0, 0, x, y, this.guiWidth, headerH);
		for (int row = 0; row < this.rows; row++) {
			int bandTop = y + headerH + row * SLOT_SIZE;
			blitRegion(gfx, texture, srcW, srcH, 0, PortableTerminalLayout.PANEL_ROW_BAND_SRC_Y,
				x, bandTop, this.guiWidth, SLOT_SIZE);
			// 该分段末行是收边色，补回原版每格底部那条白线（两侧留 1px 间隔色）
			for (int col = 0; col < COLS; col++) {
				int slotX = x + TERM_LEFT + col * SLOT_SIZE;
				gfx.fill(slotX, bandTop + SLOT_SIZE - 1, slotX + SLOT_SIZE - 1,
					bandTop + SLOT_SIZE, COL_SLOT_BOTTOM);
			}
		}
		if (this.crafting) {
			blitRegion(gfx, texture, srcW, srcH, 0, PortableTerminalLayout.PANEL_CRAFT_BAND_SRC_Y,
				x, y + PortableTerminalLayout.craftBandTop(this.rows),
				this.guiWidth, PortableTerminalLayout.CRAFT_BAND_HEIGHT);
		}
		int footerTop = y + PortableTerminalLayout.footerTop(this.rows, this.crafting);
		blitRegion(gfx, texture, srcW, srcH, 0, footerSrcY,
			x, footerTop, this.guiWidth, PortableTerminalLayout.PANEL_FOOTER_HEIGHT);
		drawScrollbarRail(gfx, footerTop);

		// 副手槽在面板之外：原版圆角小面板外框 + 槽位底
		int offX = x + PortableTerminalLayout.OFFHAND_X;
		int offY = y + PortableTerminalLayout.offhandY(this.rows, this.crafting);
		drawFramePanel(gfx, offX - 5, offY - 5, SLOT_SIZE + 8, SLOT_SIZE + 8);
		blitRegion(gfx, PortableTerminalLayout.SLOT_SPRITE, SLOT_SIZE, SLOT_SIZE, 0, 0,
			offX - 1, offY - 1, SLOT_SIZE, SLOT_SIZE);

		// GUI 绘制全程关闭深度测试，遮挡只由「谁先画」决定；同批次里渲染类型的提交顺序
		// 又不等于绘制顺序（按批处理 flush）。面板画完先 flush()，把背景这一批钉在屏幕上，
		// 免得后面的槽位 / 文字批次抢到前面去。
		gfx.flush();
		drawScrollbarThumb(gfx);
	}

	/**
	 * 滚动条沟槽：按轨道矩形整条重绘。
	 *
	 * <p>贴图里的沟槽只画在首行槽位的那一段、两端各有一条封口黑线；行数一变，这两条
	 * 短横线就变成挂在沟槽上下的孤立黑线，中段还会断开。重绘成一条通长的凹槽即可，
	 * 颜色与贴图里的一致。页脚首行的封口线先按面板底色盖掉。</p>
	 */
	private void drawScrollbarRail(GuiGraphics gfx, int footerTop) {
		int sx = this.leftPos + SCROLLBAR_LEFT;
		gfx.fill(sx, footerTop, sx + SCROLLBAR_WIDTH, footerTop + 1, COL_PANEL_BG);

		int railTop = this.topPos + SCROLLBAR_TOP - 1;
		int railBottom = railTop + PortableTerminalLayout.scrollbarHeight(this.rows);
		gfx.fill(sx, railTop, sx + SCROLLBAR_WIDTH, railBottom, COL_GROOVE_EDGE);
		gfx.fill(sx + 1, railTop, sx + SCROLLBAR_WIDTH - 1, railBottom, COL_GROOVE_FILL);
	}

	/**
	 * 用面板贴图的边角，画一个带原版圆角边框的小面板（副手槽的外框）。
	 * 全部取自同一张贴图，四角就是原版容器的 7×7 角块。
	 */
	private void drawFramePanel(GuiGraphics gfx, int x, int y, int w, int h) {
		int srcW = PortableTerminalLayout.PANEL_SOURCE_WIDTH;
		int srcH = PortableTerminalLayout.PANEL_SOURCE_HEIGHT;
		// 内部
		blitRegion(gfx, PortableTerminalLayout.PANEL_SPRITE, srcW, srcH, 3, 3, x + 3, y + 3, w - 6, h - 6);
		// 四条直边
		blitRegion(gfx, PortableTerminalLayout.PANEL_SPRITE, srcW, srcH, 7, 0, x + 7, y, w - 14, 3);
		blitRegion(gfx, PortableTerminalLayout.PANEL_SPRITE, srcW, srcH, 7, srcH - 3, x + 7, y + h - 3, w - 14, 3);
		blitRegion(gfx, PortableTerminalLayout.PANEL_SPRITE, srcW, srcH, 0, 7, x, y + 7, 3, h - 14);
		blitRegion(gfx, PortableTerminalLayout.PANEL_SPRITE, srcW, srcH, srcW - 3, 7, x + w - 3, y + 7, 3, h - 14);
		// 四角
		blitRegion(gfx, PortableTerminalLayout.PANEL_SPRITE, srcW, srcH, 0, 0, x, y, 7, 7);
		blitRegion(gfx, PortableTerminalLayout.PANEL_SPRITE, srcW, srcH, srcW - 7, 0, x + w - 7, y, 7, 7);
		blitRegion(gfx, PortableTerminalLayout.PANEL_SPRITE, srcW, srcH, 0, srcH - 7, x, y + h - 7, 7, 7);
		blitRegion(gfx, PortableTerminalLayout.PANEL_SPRITE, srcW, srcH, srcW - 7, srcH - 7, x + w - 7, y + h - 7, 7, 7);
	}

	/**
	 * 滚动条：沿用原来的浅灰滑块，只把位置钳进轨道内（以前按比例算高度会滑出轨道下沿）。
	 */
	private void drawScrollbarThumb(GuiGraphics gfx) {
		int sx = this.leftPos + SCROLLBAR_LEFT;
		int sy = this.topPos + SCROLLBAR_TOP;
		int trackHeight = PortableTerminalLayout.scrollbarHeight(this.rows);

		if (scrollbarDirty) {
			cachedTotalRows = Math.max(this.menu.getTotalRows(), this.rows);
			cachedScrollOffset = this.menu.getScrollOffset();
			cachedMaxScroll = this.menu.getMaxScroll();
			scrollbarDirty = false;
		}

		int inner = trackHeight - 2;
		int thumbH = Math.min(inner, Math.max(SCROLL_THUMB_MIN, inner * this.rows / Math.max(1, cachedTotalRows)));
		int thumbY = sy + 1;
		if (cachedMaxScroll > 0 && inner > thumbH) {
			thumbY = sy + 1 + (inner - thumbH) * cachedScrollOffset / cachedMaxScroll;
		}
		// 钳制：滑块（含描边）不得越过轨道上下沿
		thumbY = Math.max(sy + 1, Math.min(sy + trackHeight - 1 - thumbH, thumbY));
		gfx.fill(sx + 1, thumbY, sx + SCROLLBAR_WIDTH - 1, thumbY + thumbH, COL_THUMB);
		gfx.fill(sx + SCROLLBAR_WIDTH - 2, thumbY, sx + SCROLLBAR_WIDTH - 1, thumbY + thumbH, COL_SCROLL_THUMB2);
		gfx.fill(sx + 1, thumbY + thumbH - 1, sx + SCROLLBAR_WIDTH - 1, thumbY + thumbH, COL_SCROLL_THUMB2);
	}

	@Override
	public void render(GuiGraphics gfx, int mouseX, int mouseY, float partialTick) {
		// 1.20.1 的 AbstractContainerScreen.render 只调 renderBg，不调 renderBackground
		// （1.20.2 起才由原版自己画那层压暗背景），所以这里手动补上，与 1.20.2+ 的观感一致。
		this.renderBackground(gfx);
		// 压暗层是一整屏的 fill 批次，面板是贴图批次；不先落屏的话两者在帧末的刷新顺序不保证，
		// 切行数重开界面时就会出现「呼吸」闪烁（1.20.2+ 由原版自己画这层，我们这档必须手动 flush）。
		gfx.flush();

		// 与 CraftingScreen 同一顺序：书 → 内容 → ghost → 提示框 → 书的提示框
		if (recipeBookOpen() && this.widthTooNarrow) {
			this.renderBg(gfx, partialTick, mouseX, mouseY);
			this.recipeBook.render(gfx, mouseX, mouseY, partialTick);
		} else {
			this.recipeBook.render(gfx, mouseX, mouseY, partialTick);
			super.render(gfx, mouseX, mouseY, partialTick);
			// 最后一个参数是「结果槽的 ghost 是否放大 4px」：终端合成带很紧凑，放大后会压到箭头上。
			this.recipeBook.renderGhostRecipe(gfx, this.leftPos, this.topPos, false, partialTick);
		}
		// 1.20.1 的 AbstractContainerScreen.render 不调 renderTooltip，具体界面各自调用
		// （原版箱子屏 ContainerScreen.render 就是这么写的）；漏掉这一句终端就没有提示框。
		this.renderTooltip(gfx, mouseX, mouseY);
		this.recipeBook.renderTooltip(gfx, this.leftPos, this.topPos, mouseX, mouseY);
	}

	@Override
	protected void renderLabels(GuiGraphics gfx, int mouseX, int mouseY) {
		gfx.drawString(this.font, this.title, this.titleLabelX, this.titleLabelY, COL_TEXT, false);
		gfx.drawString(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, COL_TEXT, false);
		drawTerminalCounts(gfx);
	}

	/** 终端槽位数量压到耐久/容量条之上（原版同层会被条盖住）。 */
	private void drawTerminalCounts(GuiGraphics gfx) {
		gfx.flush();
		var pose = gfx.pose();
		pose.pushPose();
		pose.translate(0.0F, 0.0F, 300.0F);
		for (PortableTerminalMenu.TerminalSlot slot : this.menu.getTerminalSlots()) {
			ItemStack stack = slot.getItem();
			// 只有带耐久/容量条的物品数量才会被条盖住；无条物品原版已画对，重绘反而会和原版叠加出重影。
			if (stack.isEmpty() || stack.getCount() == 1 || !stack.isBarVisible()) {
				continue;
			}
			String text = String.valueOf(stack.getCount());
			int x = slot.x + 19 - 2 - this.font.width(text);
			int y = slot.y + 6 + 3;
			gfx.drawString(this.font, text, x, y, 0xFFFFFFFF, true);
		}
		pose.popPose();
	}

	// ==================== 鼠标交互 ====================

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		boolean hasShift = Screen.hasShiftDown();

		if (recipeBookOpen()) {
			if (this.recipeBook.mouseClicked(mouseX, mouseY, button)) {
				this.setFocused(this.recipeBook);
				return true;
			}
			if (this.widthTooNarrow) {
				// 书压住整个面板：除书以外的地方不再响应
				return true;
			}
			// 书左边的空白一并吞掉，别穿透到面板外的按钮；按钮组本身要放过去
			if (mouseX < this.leftPos - RECIPE_BOOK_GAP && !isInButtonColumn(mouseX, mouseY)) {
				return true;
			}
		}

		if (isInSearchBox(mouseX, mouseY)) {
			this.setFocused(this.searchBox);
			this.searchBox.setFocused(true);
			this.searchBox.mouseClicked(mouseX, mouseY, button);
			return true;
		}

		if (this.getFocused() == this.searchBox) {
			this.searchBox.setFocused(false);
			this.setFocused(null);
		}

		if (isInScrollbar(mouseX, mouseY) && button == 0) {
			draggingScrollbar = true;
			scrollToMouse(mouseY);
			return true;
		}

		int hoveredSlot = getHoveredTerminalSlot((int) mouseX, (int) mouseY);
		if (hoveredSlot >= 0 && button != 2) {
			// 单击路径必须保持原样：一次点击只发一次 TerminalSlotClickPacket。
			// 拖拽只是「按下之后再滑到别的格子」时附加的行为（见 mouseDragged），
			// 所以这里绝不能提前把 draggingQuickMove 置真，否则释放事件和单点语义都会被改掉。
			pressSlot = hoveredSlot;
			pressShift = hasShift;
			draggingQuickMove = false;
			lastQuickMoveSlot = hoveredSlot;
			clickTerminalSlot(hoveredSlot, button, hasShift);
			return true;
		}

		return super.mouseClicked(mouseX, mouseY, button);
	}

	/** 对某个终端槽位执行一次点击动作（与单点完全相同；拖拽经过其它槽位时重复调用）。 */
	private void clickTerminalSlot(int slotIndex, int button, boolean hasShift) {
		ItemStack carried = this.menu.getCarried();
		if (button != InputConstants.MOUSE_BUTTON_MIDDLE && !carried.isEmpty()) {
			ClientSender.sendToServer(TerminalSlotClickPacket.deposit());
			return;
		}

		ItemStack shown = this.menu.getTerminalSlots().get(slotIndex).getItem();
		if (shown.isEmpty()) {
			return;
		}

		ItemStack template = shown.copy();
		template.setCount(1);
		ClientSender.sendToServer(new TerminalSlotClickPacket(template, wireButton(button), hasShift));
	}

	/**
	 * 协议里 0=左键（整组）、1=右键（半组）、其余按键原样。
	 * 1.20.1 的 GLFW 编号与协议值相同，这里仍显式归一，避免各线按键语义漂移。
	 */
	private static int wireButton(int button) {
		if (button == InputConstants.MOUSE_BUTTON_LEFT) return 0;
		if (button == InputConstants.MOUSE_BUTTON_RIGHT) return 1;
		return button;
	}

	/** 拖拽经过的新槽位触发一次点击动作；同一格只触发一次。 */
	private void quickMoveHoveredSlot(int mouseX, int mouseY) {
		int slotIndex = getHoveredTerminalSlot(mouseX, mouseY);
		if (slotIndex < 0 || slotIndex == lastQuickMoveSlot) {
			return;
		}
		lastQuickMoveSlot = slotIndex;
		clickTerminalSlot(slotIndex, 0, pressShift);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		if (draggingScrollbar) {
			scrollToMouse(mouseY);
			return true;
		}
		// 拖拽只在「已按下某格 + 指针进入另一格」时升级，单击因此保持原有的单发语义。
		if (pressSlot >= 0 && pressShift && !draggingQuickMove) {
			int slotIndex = getHoveredTerminalSlot((int) mouseX, (int) mouseY);
			if (slotIndex >= 0 && slotIndex != pressSlot) {
				draggingQuickMove = true;
				quickMoveHoveredSlot((int) mouseX, (int) mouseY);
				return true;
			}
		} else if (draggingQuickMove) {
			quickMoveHoveredSlot((int) mouseX, (int) mouseY);
			return true;
		}
		return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (draggingScrollbar) {
			draggingScrollbar = false;
			return true;
		}
		// 释放语义一律交回原版：这里只是清掉自己记的按压状态，绝不吞事件。
		pressSlot = -1;
		draggingQuickMove = false;
		lastQuickMoveSlot = -1;
		return super.mouseReleased(mouseX, mouseY, button);
	}

	private void scrollToMouse(double mouseY) {
		scrollbarDirty = true;
		int maxScroll = this.menu.getMaxScroll();
		if (maxScroll <= 0) return;
		int trackHeight = PortableTerminalLayout.scrollbarHeight(this.rows);
		int inner = trackHeight - 2;
		int thumbH = Math.min(inner, Math.max(SCROLL_THUMB_MIN,
			inner * this.rows / Math.max(1, Math.max(this.menu.getTotalRows(), this.rows))));
		int trackTop = this.topPos + SCROLLBAR_TOP + 1 + thumbH / 2;
		double ratio = (mouseY - trackTop) / (double) (inner - thumbH);
		this.menu.setScrollOffset((int) Math.round(ratio * maxScroll));
	}

	private boolean isInSearchBox(double mouseX, double mouseY) {
		int x = this.leftPos + SEARCH_X;
		int y = this.topPos + SEARCH_Y;
		return mouseX >= x && mouseX < x + SEARCH_WIDTH && mouseY >= y && mouseY < y + SEARCH_HEIGHT;
	}

	private boolean isInScrollbar(double mouseX, double mouseY) {
		int x = this.leftPos + SCROLLBAR_LEFT;
		int y = this.topPos + SCROLLBAR_TOP;
		return mouseX >= x && mouseX < x + SCROLLBAR_WIDTH
			&& mouseY >= y && mouseY < y + PortableTerminalLayout.scrollbarHeight(this.rows);
	}

	/**
	 * 终端格命中的唯一依据是槽位自己的矩形：槽位坐标由布局给出，屏幕上再偏移面板原点。
	 * 不再按常量重算网格，避免布局与命中区各算一套。
	 */
	private int getHoveredTerminalSlot(int mouseX, int mouseY) {
		List<PortableTerminalMenu.TerminalSlot> slots = this.menu.getTerminalSlots();
		for (int i = 0; i < slots.size(); i++) {
			PortableTerminalMenu.TerminalSlot slot = slots.get(i);
			if (slot.x < 0 || slot.y < 0) continue;
			int sx = this.leftPos + slot.x;
			int sy = this.topPos + slot.y;
			if (mouseX >= sx && mouseX < sx + SLOT_SIZE && mouseY >= sy && mouseY < sy + SLOT_SIZE) {
				return i;
			}
		}
		return -1;
	}

	// 1.20.1 的鼠标滚轮回调只有 3 个参数（scrollX 是 1.20.2 才加进来的）。
	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
		int termX = this.leftPos + TERM_LEFT;
		int termY = this.topPos + TERM_TOP;
		int termW = COLS * SLOT_SIZE + SCROLLBAR_WIDTH + 4;
		int termH = this.rows * SLOT_SIZE;

		if (mouseX >= termX && mouseX < termX + termW && mouseY >= termY && mouseY < termY + termH) {
			scrollbarDirty = true;
			int currentOffset = this.menu.getScrollOffset();
			if (scrollY > 0) {
				this.menu.setScrollOffset(currentOffset - 1);
			} else if (scrollY < 0) {
				this.menu.setScrollOffset(currentOffset + 1);
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollY);
	}

	/**
	 * 原版配方书的接入点。
	 *
	 * <p>本档的 {@code RecipeBookComponent} 是具体类，直接 new 即可；但它的
	 * {@code addItemToSlot} 会按「网格槽在槽位表里的下标」直接取 {@code menu.slots.get(i)}，
	 * 而终端的合成槽排在槽位表末尾（前面是终端与背包），ghost 材料就会画到终端格上。
	 * 这里只改下标来源，其余全部沿用原版。</p>
	 */
	private static final class TerminalRecipeBook extends RecipeBookComponent {
		private final PortableTerminalMenu terminalMenu;

		TerminalRecipeBook(PortableTerminalMenu menu) {
			this.terminalMenu = menu;
		}

		/**
		 * 原版实现按「槽位表下标 = 网格下标」取值（工作台的 0 号槽就是结果槽），终端的结果槽与网格
		 * 都在槽位表末尾，照搬会把 ghost 画到终端格上；这里只把「取哪个槽」换成合成区的槽。
		 */
		@Override
		public void setupGhostRecipe(net.minecraft.world.item.crafting.Recipe<?> recipe, List<Slot> slots) {
			ItemStack result = recipe.getResultItem(this.minecraft.level.registryAccess());
			this.ghostRecipe.setRecipe(recipe);
			Slot resultSlot = this.terminalMenu.getResultSlot();
			if (resultSlot != null) {
				this.ghostRecipe.addIngredient(Ingredient.of(result), resultSlot.x, resultSlot.y);
			}
			this.placeRecipe(this.menu.getGridWidth(), this.menu.getGridHeight(),
				this.menu.getResultSlotIndex(), recipe, recipe.getIngredients().iterator(), 0);
		}

		@Override
		public void addItemToSlot(Iterator<Ingredient> ingredients, int slot, int x, int y, int gridSize) {
			// 与父类一致：无论该格是否为空都要先把材料从迭代器里取出来。
			Ingredient ingredient = ingredients.next();
			List<Slot> grid = this.terminalMenu.getInputGridSlots();
			if (ingredient.isEmpty() || slot < 0 || slot >= grid.size()) {
				return;
			}
			Slot gridSlot = grid.get(slot);
			GhostRecipe ghost = this.ghostRecipe;
			ghost.addIngredient(ingredient, gridSlot.x, gridSlot.y);
		}
	}

	/**
	 * 左侧的方块贴图按钮。
	 *
	 * <p>底图可选（排序类型键直接用类型图标当键面），上面叠图标，永不禁用；
	 * 状态全部靠图标与悬浮提示表达。</p>
	 */
	private class IconButton extends AbstractButton {
		private final Supplier<ResourceLocation> icon;
		private final boolean drawBase;
		private final Supplier<Component> tooltip;
		private final BooleanSupplier highlighted;
		private final Runnable action;
		private Component lastTooltipText;

		IconButton(int x, int y, Supplier<ResourceLocation> icon, boolean drawBase, Supplier<Component> tooltip,
				BooleanSupplier highlighted, Runnable action) {
			this(x, y, BTN_SIZE, icon, drawBase, tooltip, highlighted, action);
		}

		/** 自定义尺寸（清空合成栏那类小按钮）：贴图按按钮自身尺寸 1:1 铺满。 */
		IconButton(int x, int y, int size, Supplier<ResourceLocation> icon, boolean drawBase,
				Supplier<Component> tooltip, BooleanSupplier highlighted, Runnable action) {
			super(x, y, size, size, Component.empty());
			this.icon = icon;
			this.drawBase = drawBase;
			this.tooltip = tooltip;
			this.highlighted = highlighted;
			this.action = action;
			refreshTooltip();
		}

		/** 提示文字只在状态变化（构造 / 点击之后）时重建，onPress 里调一次就够了。 */
		private void refreshTooltip() {
			if (this.tooltip == null) {
				return;
			}
			Component tip = this.tooltip.get();
			if (!tip.equals(this.lastTooltipText)) {
				this.lastTooltipText = tip;
				this.setTooltip(Tooltip.create(tip));
			}
		}

		@Override
		public void onPress() {
			this.action.run();
			refreshTooltip();
		}

		@Override
		protected void renderWidget(GuiGraphics gfx, int mouseX, int mouseY, float partialTick) {
			if (this.drawBase) {
				blitRegion(gfx, PortableTerminalLayout.BUTTON_SPRITE,
					this.getWidth(), this.getHeight(), 0, 0,
					this.getX(), this.getY(), this.getWidth(), this.getHeight());
			}
			ResourceLocation sprite = this.icon.get();
			if (sprite != null) {
				blitRegion(gfx, sprite, this.getWidth(), this.getHeight(), 0, 0,
					this.getX(), this.getY(), this.getWidth(), this.getHeight());
			}
			if (this.highlighted.getAsBoolean()) {
				blitRegion(gfx, PortableTerminalLayout.HIGHLIGHT_SPRITE,
					this.getWidth(), this.getHeight(), 0, 0,
					this.getX(), this.getY(), this.getWidth(), this.getHeight());
			}
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput out) {
			// 方块按钮，无需朗读文本
		}
	}
}
