package com.portableterminal.neoforge.client.config;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

import com.portableterminal.PortableTerminalMod;
import com.portableterminal.config.BlockListMode;
import com.portableterminal.config.spec.PortableTerminalSpec;
import com.portableterminal.util.PinyinSearch;
import com.sighs.apricityui.element.Input;
import com.sighs.apricityui.init.Document;
import com.sighs.apricityui.init.Element;
import com.sighs.apricityui.screen.ApricityScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

/**
 * 容器方块名单的可视化配置页（黑名单 / 白名单）。
 *
 * <p>页面只提供骨架与样式，数据与交互都在这里：26.3 的页面脚本要额外的 Rhino 运行时，
 * 缺了它页面照样能画，但脚本会整段跳过，所以不能把逻辑写进 {@code <script>}。</p>
 *
 * <p>勾选结果直接写回配置 spec 并保存，运行期快照随后由重载事件刷新，不需要重启。</p>
 */
public final class ContainerBlockListScreen extends ApricityScreen {

	private static final String TEMPLATE = "screens/portableterminal_blocklist.html";
	/** 单次最多渲染的行数；更多靠搜索缩小范围，避免一次塞几千个节点拖慢布局。 */
	private static final int MAX_ROWS = 320;

	private static final String KEY_TITLE = "gui.portableterminal.blocklist.title";
	private static final String KEY_MODE_BLACKLIST = "config.portableterminal.list_mode.blacklist";
	private static final String KEY_MODE_WHITELIST = "config.portableterminal.list_mode.whitelist";
	private static final String KEY_HINT_BLACKLIST = "gui.portableterminal.blocklist.hint.blacklist";
	private static final String KEY_HINT_WHITELIST = "gui.portableterminal.blocklist.hint.whitelist";
	private static final String KEY_SEARCH = "gui.portableterminal.blocklist.search";
	private static final String KEY_SELECTED = "gui.portableterminal.blocklist.selected";
	private static final String KEY_EMPTY = "gui.portableterminal.blocklist.empty";
	private static final String KEY_TRUNCATED = "gui.portableterminal.blocklist.truncated";
	private static final String KEY_UNKNOWN = "gui.portableterminal.blocklist.unknown";
	private static final String KEY_MANUAL = "gui.portableterminal.blocklist.manual";
	private static final String KEY_ADD = "gui.portableterminal.blocklist.add";
	private static final String KEY_DONE = "gui.portableterminal.blocklist.done";

	private final Screen parent;

	private boolean wired;
	private boolean whitelistTab;
	private Element listEl;
	private Element countEl;
	private Element hintEl;
	private Element noteEl;
	private Input searchEl;
	private Input manualEl;
	private final List<Row> rows = new ArrayList<>();

	/** 一行候选方块；{@code name} 只用于搜索，{@code id} 是配置里存的字符串。 */
	private record Row(Element element, String id, String name) {
	}

	/** {@code icon} 是物品 id（方块物品不一定和方块同 id，比如带朝向的变体），没有物品时为 null。 */
	private record Entry(String id, String name, String icon) {
	}

	public ContainerBlockListScreen(Screen parent) {
		super(TEMPLATE);
		this.parent = parent;
		this.setPauseGame(false);
		this.setShowDefaultBackground(false);
	}

	@Override
	protected void init() {
		super.init();
		Document document = getLinkedDocument();
		if (document == null) {
			return;
		}
		// 窗口尺寸变化会再走一次 init()，此时页面还活着，不能重复挂监听。
		if (this.wired) {
			return;
		}
		Element list = document.getElementById("pt-list");
		if (list == null) {
			PortableTerminalMod.LOGGER.warn("Block list page has no #pt-list element; showing an empty screen.");
			return;
		}
		this.listEl = list;
		this.countEl = document.getElementById("pt-count");
		this.hintEl = document.getElementById("pt-hint");
		this.noteEl = document.getElementById("pt-note");
		this.searchEl = document.getElementById("pt-search") instanceof Input input ? input : null;
		this.manualEl = document.getElementById("pt-manual") instanceof Input input ? input : null;
		this.whitelistTab = specLoaded() && PortableTerminalSpec.LIST_MODE.get() == BlockListMode.WHITELIST;
		this.wired = true;

		setText(document.getElementById("pt-title"), tr(KEY_TITLE));
		setText(document.getElementById("pt-mode-blacklist"), tr(KEY_MODE_BLACKLIST));
		setText(document.getElementById("pt-mode-whitelist"), tr(KEY_MODE_WHITELIST));
		setText(document.getElementById("pt-add"), tr(KEY_ADD));
		setText(document.getElementById("pt-done"), tr(KEY_DONE));
		if (this.searchEl != null) {
			this.searchEl.setAttribute("placeholder", tr(KEY_SEARCH));
			this.searchEl.addEventListener("input", event -> applyFilter());
		}
		if (this.manualEl != null) {
			this.manualEl.setAttribute("placeholder", tr(KEY_MANUAL));
		}

		bindClick(document, "pt-mode-blacklist", () -> switchTab(false));
		bindClick(document, "pt-mode-whitelist", () -> switchTab(true));
		bindClick(document, "pt-add", this::addManual);
		bindClick(document, "pt-done", this::onClose);

		refresh();
	}

	@Override
	public void onClose() {
		Screen target = this.parent;
		super.onClose();
		if (this.minecraft != null) {
			this.minecraft.gui.setScreen(target);
		}
	}

	// ==================== 页面构建 ====================

	private void refresh() {
		if (!this.wired) {
			return;
		}
		updateModeButtons();
		setText(this.hintEl, tr(this.whitelistTab ? KEY_HINT_WHITELIST : KEY_HINT_BLACKLIST));
		renderRows();
		applyFilter();
		updateCount();
	}

	private void updateModeButtons() {
		Document document = getLinkedDocument();
		if (document == null) {
			return;
		}
		Element blacklist = document.getElementById("pt-mode-blacklist");
		Element whitelist = document.getElementById("pt-mode-whitelist");
		if (blacklist != null) {
			blacklist.getClassList().toggle("active", !this.whitelistTab);
		}
		if (whitelist != null) {
			whitelist.getClassList().toggle("active", this.whitelistTab);
		}
	}

	private void renderRows() {
		List<Entry> entries = buildEntries();
		LinkedHashSet<String> selected = currentIds();
		int limit = Math.min(entries.size(), MAX_ROWS);

		StringBuilder html = new StringBuilder(limit * 96);
		for (int i = 0; i < limit; i++) {
			Entry entry = entries.get(i);
			boolean on = selected.contains(entry.id());
			html.append("<div class=\"pt-row");
			if (on) {
				html.append(" on");
			}
			html.append("\" data-id=\"").append(escape(entry.id())).append("\">");
			if (entry.icon() != null) {
				html.append("<item>").append(escape(entry.icon())).append("</item>");
			} else {
				html.append("<div class=\"pt-noicon\"></div>");
			}
			html.append("<span class=\"pt-name\">").append(escape(entry.name())).append("</span>");
			html.append("<span class=\"pt-id\">").append(escape(entry.id())).append("</span>");
			html.append("<span class=\"pt-tick\">\u2713</span>");
			html.append("</div>");
		}
		if (limit == 0) {
			html.append("<div id=\"pt-empty\">").append(escape(tr(KEY_EMPTY))).append("</div>");
		}
		this.listEl.setInnerHTML(html.toString());

		this.rows.clear();
		for (Element row : this.listEl.querySelectorAll(".pt-row")) {
			String id = row.getAttribute("data-id");
			if (id == null) {
				continue;
			}
			String name = id;
			Element nameEl = row.querySelector(".pt-name");
			if (nameEl != null) {
				name = nameEl.getTextContent();
			}
			String searchName = name == null ? id : name;
			this.rows.add(new Row(row, id, searchName));
			row.addEventListener("click", event -> toggle(id));
		}

		setText(this.noteEl, entries.size() > limit ? tr(KEY_TRUNCATED, limit, entries.size()) : "");
	}

	private List<Entry> buildEntries() {
		List<Entry> entries = new ArrayList<>();
		LinkedHashSet<String> selected = currentIds();
		// 名单里有、但不在候选集里的 id（原生列表页手填的、只有能力系统没有 Container 的容器）
		// 必须照样列出来，否则玩家能看到它在配置里却没法取消。
		for (String id : selected) {
			if (ContainerBlockCandidates.isCandidate(id)) {
				continue;
			}
			Block block = lookup(id);
			entries.add(new Entry(id, block != null ? block.getName().getString() : id, iconOf(block)));
		}
		for (Block block : ContainerBlockCandidates.all()) {
			String id = BuiltInRegistries.BLOCK.getKey(block).toString();
			entries.add(new Entry(id, block.getName().getString(), iconOf(block)));
		}
		return entries;
	}

	private void applyFilter() {
		String query = searchText();
		for (Row row : this.rows) {
			boolean show = query.isEmpty() || matches(row, query);
			row.element().setInlineStyleProperty("display", show ? "flex" : "none");
		}
	}

	private boolean matches(Row row, String query) {
		if (PinyinSearch.matches(row.name(), query)) {
			return true;
		}
		return row.id().toLowerCase(Locale.ROOT).contains(query);
	}

	private void updateCount() {
		setText(this.countEl, tr(KEY_SELECTED, currentIds().size()));
	}

	// ==================== 交互 ====================

	private void switchTab(boolean whitelist) {
		if (this.whitelistTab == whitelist) {
			return;
		}
		this.whitelistTab = whitelist;
		if (specLoaded()) {
			PortableTerminalSpec.LIST_MODE.set(whitelist ? BlockListMode.WHITELIST : BlockListMode.BLACKLIST);
			PortableTerminalSpec.SPEC.save();
		}
		refresh();
	}

	private void toggle(String blockId) {
		LinkedHashSet<String> selected = currentIds();
		if (!selected.remove(blockId)) {
			selected.add(blockId);
		}
		write(selected);
		if (ContainerBlockCandidates.isCandidate(blockId)) {
			for (Row row : this.rows) {
				if (row.id().equals(blockId)) {
					row.element().getClassList().toggle("on", selected.contains(blockId));
				}
			}
		} else {
			// 手填的额外条目一旦取消就从列表里消失，需要重建。
			refresh();
			return;
		}
		updateCount();
	}

	private void addManual() {
		if (this.manualEl == null) {
			return;
		}
		String raw = this.manualEl.getValue();
		raw = raw == null ? "" : raw.trim();
		if (raw.isEmpty()) {
			return;
		}
		String id = raw.indexOf(':') >= 0 ? raw : "minecraft:" + raw;
		Block block = lookup(id);
		if (block == null) {
			setText(this.noteEl, tr(KEY_UNKNOWN, raw));
			return;
		}
		String normalized = BuiltInRegistries.BLOCK.getKey(block).toString();
		LinkedHashSet<String> selected = currentIds();
		if (selected.add(normalized)) {
			write(selected);
			refresh();
		}
	}

	// ==================== 配置读写 ====================

	private static boolean specLoaded() {
		return PortableTerminalSpec.SPEC.isLoaded();
	}

	private LinkedHashSet<String> currentIds() {
		LinkedHashSet<String> ids = new LinkedHashSet<>();
		if (!specLoaded()) {
			return ids;
		}
		List<? extends String> raw = this.whitelistTab ? PortableTerminalSpec.WHITELIST.get()
			: PortableTerminalSpec.BLACKLIST.get();
		for (String id : raw) {
			if (id != null && !id.isBlank()) {
				ids.add(id.trim());
			}
		}
		return ids;
	}

	private void write(Collection<String> ids) {
		if (!specLoaded()) {
			return;
		}
		List<String> value = new ArrayList<>(ids);
		if (this.whitelistTab) {
			PortableTerminalSpec.WHITELIST.set(value);
		} else {
			PortableTerminalSpec.BLACKLIST.set(value);
		}
		PortableTerminalSpec.SPEC.save();
	}

	// ==================== 小工具 ====================

	private String searchText() {
		if (this.searchEl == null) {
			return "";
		}
		String value = this.searchEl.getValue();
		return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
	}

	private static Block lookup(String blockId) {
		Identifier key = Identifier.tryParse(blockId);
		return key == null ? null : BuiltInRegistries.BLOCK.getOptional(key).orElse(null);
	}

	private static String iconOf(Block block) {
		if (block == null) {
			return null;
		}
		Item item = block.asItem();
		if (item == Items.AIR) {
			return null;
		}
		// 主菜单里还没加载过任何世界时物品组件尚未绑定，构造 ItemStack 会直接 NPE；
		// 晴雪UI 的 <item> 元素会在 tick 里解析文本并构造 ItemStack，所以这种状态下不给图标。
		if (!item.builtInRegistryHolder().areComponentsBound()) {
			return null;
		}
		return BuiltInRegistries.ITEM.getKey(item).toString();
	}

	private static void bindClick(Document document, String elementId, Runnable action) {
		Element element = document.getElementById(elementId);
		if (element != null) {
			element.addEventListener("click", event -> action.run());
		}
	}

	private static void setText(Element element, String text) {
		if (element != null) {
			element.setTextContent(text == null ? "" : text);
		}
	}

	private static String tr(String key, Object... args) {
		return Component.translatable(key, args).getString();
	}

	private static String escape(String text) {
		if (text == null) {
			return "";
		}
		return text.replace("&", "&amp;")
			.replace("<", "&lt;")
			.replace(">", "&gt;")
			.replace("\"", "&quot;");
	}
}
