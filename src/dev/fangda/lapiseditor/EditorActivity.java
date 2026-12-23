package dev.fangda.lapiseditor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static dev.fangda.lapiseditor.Ui.*;

public final class EditorActivity extends Activity {
    private static final int OPEN_SAVE = 10, CREATE_SAVE = 11;
    private static final Uri SAVES = DocumentsContract.buildDocumentUri(
            "com.android.externalstorage.documents", "primary:Download/Exvius Saves");
    private static final String[] TABS = {"账户信息", "物品修改", "装备", "兵员"};
    private final ExecutorService files = Executors.newSingleThreadExecutor();
    private final String[] queries = {"", "", "", ""};
    private final int[] filters = new int[4], positions = new int[4];
    private final LinearLayout[] tabs = new LinearLayout[4];
    private final Glyph[] symbols = new Glyph[4];
    private final TextView[] captions = new TextView[4];
    private Ui ui;
    private Catalog catalog;
    private EditSession session;
    private GameLink link;
    private boolean needsRead;
    private AlertDialog editPanel;
    private InventoryAdapter adapter;
    private Uri source, deferredOutput;
    private String filename = "", saved = "{}";
    private int tab = 1;
    private boolean busy, switching;
    private LinearLayout open, save, inventory, chips, account;
    private HorizontalScrollView chipScroll;
    private ScrollView accountScroll;
    private EditText search;
    private TextView fileTitle, status, count, column, empty, saveLabel;
    private Glyph clear, saveIcon;
    private ListView list;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Ui(this);
        adapter = new InventoryAdapter(ui);
        getWindow().setDecorFitsSystemWindows(false);
        LinearLayout root = ui.box(true);
        root.setBackgroundColor(BG);
        root.setFocusableInTouchMode(true);
        // The keyboard hands focus to this container after search. It isn't a button.
        root.setDefaultFocusHighlightEnabled(false);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            var bars = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        buildHeader(root);
        accountScroll = new ScrollView(this);
        accountScroll.setVisibility(View.GONE);
        account = ui.box(true);
        ui.pad(account, 16, 14);
        accountScroll.addView(account);
        ui.flex(root, accountScroll);
        buildList(root);
        buildNavigation(root);
        setContentView(root);
        root.requestFocus();
        setBusy(true, "正在加载本地图鉴…");
        if (state != null) {
            tab = state.getInt("tab", 1);
            for (int i = 0; i < 4; i++) {
                queries[i] = state.getString("q" + i, "");
                filters[i] = state.getInt("f" + i, 0);
                positions[i] = state.getInt("p" + i, 0);
            }
        }
        files.execute(() -> {
            try {
                Catalog loaded = new Catalog(getAssets().open("catalog.tsv"), getAssets().open("levels.tsv"));
                EditSession preview = new EditSession(loaded, null);
                postIfAlive(() -> {
                    catalog = loaded;
                    session = preview;
                    setBusy(false, null);
                    showTab(tab);
                    if (deferredInput != null) {
                        Uri chosen = deferredInput;
                        deferredInput = null;
                        load(chosen, null);
                    } else if (state != null && state.containsKey("source")) {
                        load(Uri.parse(state.getString("source")), state);
                    } else if (state != null && state.containsKey("gameToken")) {
                        connect(state);
                    }
                });
            } catch (Exception error) { failure("无法读取本地图鉴", error); }
        });
    }

    private void buildHeader(LinearLayout root) {
        LinearLayout top = ui.box(false);
        ui.pad(top, 12, 8);
        ui.put(root, top, -1, 68);
        open = ui.box(false);
        open.setContentDescription("打开存档");
        ui.flex(top, open);
        ui.surface(open, Color.TRANSPARENT, 12, 0);
        ui.put(open, ui.icon(OPEN, PINK, 27), 38, 44);
        ui.space(open, 6);
        LinearLayout labels = ui.box(true);
        labels.setGravity(Gravity.CENTER_VERTICAL);
        ui.flex(open, labels);
        fileTitle = ui.line("打开存档", 16, INK, true);
        ui.put(labels, fileTitle, -1, -2);
        ui.space(labels, 3);
        status = ui.line("", 12, DIM, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ui.put(labels, status, -1, -2);
        open.setOnClickListener(v -> confirmReplace());
        Glyph help = ui.icon(INFO, DIM, 20);
        help.setContentDescription("使用说明");
        help.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        help.setOnClickListener(v -> help());
        ui.put(top, help, 40, 48);
        ui.space(top, 4);
        save = ui.box(false);
        ui.pad(save, 12, 0);
        ui.put(top, save, -2, 44);
        saveIcon = ui.icon(SAVE, DIM, 18);
        ui.put(save, saveIcon, 18, 22);
        ui.space(save, 6);
        saveLabel = ui.line("另存副本", 14, DIM, true);
        ui.put(save, saveLabel, -2, -2);
        save.setOnClickListener(v -> {
            if (session.source == null || (link != null && session.size() == 0)) connect(null);
            else review();
        });
    }

    private void buildList(LinearLayout root) {
        inventory = ui.box(true);
        ui.flex(root, inventory);
        LinearLayout field = ui.box(false);
        field.setBackground(ui.shape(PANEL, 14, BORDER));
        LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(-1, ui.dp(50));
        space.setMargins(ui.dp(16), ui.dp(6), ui.dp(16), ui.dp(4));
        inventory.addView(field, space);
        search = new EditText(this);
        search.setSingleLine();
        search.setTextColor(INK);
        search.setTextSize(15);
        search.setHintTextColor(DIM);
        search.setBackground(null);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setPadding(ui.dp(14), 0, 0, 0);
        search.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            hideKeyboard();
            return true;
        });
        ui.flex(field, search);
        clear = ui.icon(CLOSE, DIM, 18);
        clear.setContentDescription("清除搜索");
        clear.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        clear.setVisibility(View.GONE);
        clear.setOnClickListener(v -> search.setText(""));
        ui.put(field, clear, 40, -1);
        Glyph find = ui.icon(SEARCH, BLUE, 24);
        find.setContentDescription("搜索");
        find.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        find.setOnClickListener(v -> {
            if (search.length() == 0) {
                search.requestFocus();
                getSystemService(InputMethodManager.class).showSoftInput(search, 0);
            } else hideKeyboard();
        });
        ui.put(field, find, 48, -1);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            public void onTextChanged(CharSequence s, int start, int before, int count) { }
            public void afterTextChanged(Editable text) {
                clear.setVisibility(text.length() == 0 ? View.GONE : View.VISIBLE);
                if (switching || session == null || tab == 0) return;
                queries[tab] = text.toString();
                refresh(true);
            }
        });
        chipScroll = new HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setClipToPadding(false);
        ui.pad(chipScroll, 16, 0);
        chips = ui.box(false);
        chipScroll.addView(chips);
        ui.put(inventory, chipScroll, -1, 49);
        LinearLayout header = ui.box(false);
        ui.pad(header, 16, 0);
        header.setBackgroundColor(0xff17191f);
        TextView icon = ui.line("图标", 12, DIM, false);
        icon.setGravity(Gravity.CENTER);
        ui.put(header, icon, 46, -1);
        ui.space(header, 13);
        count = ui.line("", 12, DIM, true);
        ui.flex(header, count);
        column = ui.line("数量", 12, DIM, true);
        ui.put(header, column, -2, -1);
        ui.put(inventory, header, -1, 32);

        FrameLayout viewport = new FrameLayout(this);
        list = new ListView(this);
        list.setDivider(new ColorDrawable(0xff252731));
        list.setDividerHeight(Math.max(1, ui.dp(0.6f)));
        StateListDrawable pressed = new StateListDrawable();
        pressed.addState(new int[]{android.R.attr.state_pressed}, new ColorDrawable(0x20ffaaca));
        pressed.addState(new int[]{android.R.attr.state_focused}, new ColorDrawable(0x1580c8ff));
        pressed.addState(new int[]{}, new ColorDrawable(Color.TRANSPARENT));
        list.setSelector(pressed);
        list.setDrawSelectorOnTop(true);
        list.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, index, id) -> {
            if (!busy && index < adapter.getCount()) edit(adapter.getItem(index));
        });
        viewport.addView(list);
        empty = ui.text("", 15, DIM, false);
        empty.setGravity(Gravity.CENTER);
        empty.setLineSpacing(ui.dp(6), 1);
        ui.pad(empty, 24, 12);
        viewport.addView(empty);
        list.setEmptyView(empty);
        ui.flex(inventory, viewport);
    }

    private void buildNavigation(LinearLayout root) {
        LinearLayout nav = ui.box(false);
        nav.setBackgroundColor(0xff17191f);
        ui.pad(nav, 8, 8);
        ui.put(root, nav, -1, 78);
        for (int i = 0; i < TABS.length; i++) {
            int index = i;
            if (i > 0) ui.space(nav, 4);
            LinearLayout cell = tabs[i] = ui.box(true);
            cell.setGravity(Gravity.CENTER);
            symbols[i] = ui.icon(i, DIM, 23);
            ui.put(cell, symbols[i], 26, 26);
            ui.space(cell, 3);
            captions[i] = ui.line(TABS[i], 12, DIM, true);
            ui.put(cell, captions[i], -2, -2);
            cell.setOnClickListener(v -> {
                if (session == null || busy) return;
                if (index == tab && tab > 0) list.setSelection(0);
                else showTab(index);
            });
            ui.flex(nav, cell);
        }
    }

    private void showTab(int next) {
        hideKeyboard();
        if (tab != next && tab > 0) positions[tab] = list.getFirstVisiblePosition();
        tab = next;
        for (int i = 0; i < tabs.length; i++) {
            boolean active = tab == i;
            ui.surface(tabs[i], active ? PINK : Color.TRANSPARENT, 15, 0);
            tabs[i].setSelected(active);
            symbols[i].tint(active ? BG : DIM);
            captions[i].setTextColor(active ? BG : DIM);
        }
        accountScroll.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
        inventory.setVisibility(tab == 0 ? View.GONE : View.VISIBLE);
        if (tab == 0) {
            buildAccount();
            return;
        }
        switching = true;
        search.setText(queries[tab]);
        search.setSelection(search.length());
        search.setHint(tab == 3 ? "搜索兵员名、英文名或编号" : tab == 2
                ? "搜索装备名、英文名或编号" : "搜索物品名、英文名或编号");
        switching = false;
        chipScroll.scrollTo(0, 0);
        showFilters();
        refresh(false);
        list.setSelection(Math.max(0, positions[tab]));
    }

    private void showFilters() {
        chips.removeAllViews();
        addFilter(0, "全部");
        if (tab == 1) addFilter(Catalog.ENHANCEMENT, "强化材料");
        if (session.source != null && tab != 3) addFilter(1, "已持有");
        if (session.source != null) addFilter(2, "已修改");
        if (tab == 1) {
            addFilter(Catalog.ITEM, "道具");
            addFilter(Catalog.TICKET, "重要");
            addFilter(Catalog.MATERIA, "能力");
        }
        if (tab == 3 && session.source == null) {
            ui.put(chips, ui.line("打开存档后可编辑已有兵员", 12, DIM, false), -2, -2);
        }
    }

    private void addFilter(int code, String label) {
        boolean active = code == filters[tab];
        TextView chip = ui.button(label, active ? PINK : DIM, active ? DEEP : PANEL, () -> {
            filters[tab] = code;
            hideKeyboard();
            showFilters();
            refresh(true);
        });
        chip.setSelected(active);
        chip.setTextSize(13);
        ui.pad(chip, 8, 0);
        chip.setMinHeight(0);
        ui.put(chips, chip, -2, 34);
        ui.space(chips, 6);
    }

    private void refresh(boolean toTop) {
        if (tab == 0) {
            buildAccount();
            return;
        }
        adapter.filter(session, tab, filters[tab], queries[tab]);
        String prefix = tab == 3 ? "兵员名" : tab == 2 ? "装备名" : "物品名";
        count.setText(prefix + "  ·  " + ui.number(adapter.getCount()));
        column.setText(tab == 3 ? "等级" : filters[tab] == Catalog.ENHANCEMENT ? "通用点数" : "数量");
        empty.setText(filters[tab] == 2 && search.length() == 0 ? "此页还没有修改"
                : search.length() > 0 ? "没有匹配的结果\n试试名称中的一部分或数字编号" : "暂无记录");
        if (toTop) list.setSelection(0);
    }

    private void buildAccount() {
        account.removeAllViews();
        boolean loaded = session.source != null;
        String player = !loaded ? "连接当前存档" : !session.player.isEmpty() ? session.player
                : session.source.profile.isEmpty() ? "当前存档" : session.source.profile;
        ui.put(account, ui.line(player, 24, INK, true), -1, -2);
        ui.space(account, 8);
        String sub = loaded ? (session.rank == 0 ? "" : "等级 " + session.rank + "   ·   ")
                + "兵员 " + session.units.size() + "   ·   " + filename
                : "游戏停在主页，切到修改器，点「连接游戏」即可读取当前存档。也可以打开以前导出的文件。";
        ui.put(account, ui.text(sub, 14, DIM, false), -1, -2);
        ui.space(account, 20);
        if (!loaded) {
            ui.put(account, ui.button("连接游戏", BG, MINT, () -> connect(null)), -1, 48);
            ui.space(account, 8);
            ui.put(account, ui.button("打开存档文件", INK, PANEL, this::confirmReplace), -1, 48);
            ui.space(account, 22);
        }
        currency(EditSession.LAPIS, BLUE);
        currency(EditSession.GIL, GOLD);
        if (loaded) {
            ui.space(account, 6);
            ui.put(account, ui.text("付费宝石  " + ui.number(session.paid) + "  ·  保持原值", 14, DIM, false), -1, -2);
            ui.space(account, 18);
            if (session.size() > 0) {
                ui.put(account, ui.button("查看 " + session.size() + " 项修改", PINK,
                        DEEP, this::review), -1, 48);
                ui.space(account, 8);
                ui.put(account, ui.button("撤销全部修改", DIM, PANEL, this::reset), -1, 48);
            }
        }
        if (link != null && session.size() == 0) {
            if (link.undo) {
                ui.put(account, ui.button("撤回上次写入", GOLD, PANEL, this::undoWrite), -1, 48);
                ui.space(account, 8);
            }
            ui.put(account, ui.button("返回游戏", MINT, PANEL, this::returnToGame), -1, 48);
        }
        ui.space(account, 20);
        if (loaded) ui.put(account, ui.text(link == null
                ? "当前为文件模式。另存副本后回游戏导入，原文件保持不变。"
                : "当前为游戏直连。核对后写入当前槽，返回游戏时重新载入。游戏进度变化前，可撤回最近一次写入。",
                13, DIM, false), -1, -2);
    }

    private void currency(String key, int color) {
        EditSession.Row row = session.all.get(key);
        LinearLayout card = ui.box(false);
        ui.surface(card, PANEL, 16, session.changed(row) ? PINK : BORDER);
        ui.pad(card, 18, 14);
        LinearLayout value = ui.box(true);
        value.setGravity(Gravity.CENTER_VERTICAL);
        ui.flex(card, value);
        ui.put(value, ui.line(row.entry.name, 14, color, true), -1, -2);
        ui.space(value, 6);
        ui.put(value, ui.line(session.source == null ? "—" : ui.number(session.value(row)),
                26, session.changed(row) ? PINK : INK, true), -1, -2);
        if (session.source != null) {
            ui.put(card, ui.icon(EDIT, color, 21), 34, 40);
            card.setOnClickListener(v -> { if (!busy) edit(row); });
        }
        ui.put(account, card, -1, 98);
        ui.space(account, 12);
    }

    private void edit(EditSession.Row row) {
        hideKeyboard();
        Catalog.Entry e = row.entry;
        if (e.material != null) {
            editMaterial(row);
            return;
        }
        boolean money = e.kind == 0, unit = e.kind == Catalog.UNIT;
        LinearLayout box = ui.box(true);
        ui.pad(box, 22, 18);
        if (!money) {
            ui.put(box, ui.text(e.category() + "  ·  " + e.id + (unit && session.source != null
                    ? "\n实例  " + row.key.substring(3) : ""), 13, BLUE, false), -1, -2);
            ui.space(box, 8);
        }
        ui.put(box, ui.text(e.name, 20, INK, true), -1, -2);
        if (!e.english.isEmpty() && !e.english.equals(e.name)) {
            ui.space(box, 4);
            ui.put(box, ui.text(e.english, 13, DIM, false), -1, -2);
        }
        if (!e.detail.isEmpty()) {
            ui.space(box, 10);
            ui.put(box, ui.text(unit && e.limit > 0 ? e.detail + "  ·  等级上限 " + e.limit : e.detail,
                    14, INK, false), -1, -2);
        }
        ui.space(box, 16);
        AlertDialog dialog = panel(box);
        editPanel = dialog;
        dialog.setOnDismissListener(ignored -> { if (editPanel == dialog) editPanel = null; });
        if (!row.editable) {
            ui.put(box, ui.text(session.source == null ? "图鉴预览，打开存档后才能修改。"
                    : "当前记录没有可安全调整的范围，仅供查看。", 14, DIM, false), -1, -2);
            ui.space(box, 12);
            if (session.source == null) {
                ui.put(box, ui.button("打开存档", BG, PINK, () -> {
                    dialog.dismiss();
                    confirmReplace();
                }), -1, 48);
            } else ui.put(box, ui.button("关闭", INK, BORDER, dialog::dismiss), -1, 48);
            dialog.show();
            return;
        }
        String range = "原值 " + ui.number(row.original) + "    ·    范围 " + ui.number(row.min) + " – " + ui.number(row.max);
        ui.put(box, ui.text(range, 13, DIM, false), -1, -2);
        if (unit || row.min > 0) {
            ui.space(box, 6);
            ui.put(box, ui.text(unit ? "修改等级将同步累计经验，本级进度归零。"
                    : "已装备或携带的数量不能扣除。", 13, GOLD, false), -1, -2);
        }
        ui.space(box, 10);
        EditText number = new EditText(this);
        number.setBackground(ui.shape(BG, 12, BORDER));
        number.setInputType(InputType.TYPE_CLASS_NUMBER);
        number.setImeOptions(EditorInfo.IME_ACTION_DONE);
        number.setTextColor(INK);
        number.setSingleLine();
        number.setTextSize(22);
        number.setGravity(Gravity.CENTER);
        number.setContentDescription(unit ? "新等级" : "新数量");
        number.setText(Integer.toString(session.value(row)));
        number.setSelectAllOnFocus(true);
        ui.put(box, number, -1, 54);
        ui.space(box, 8);
        LinearLayout steps = ui.box(false);
        ui.flex(steps, ui.button("原值", DIM, BG, () -> setNumber(number, row.original)));
        for (int step : new int[]{1, unit ? 10 : money ? 10000 : 100}) {
            ui.space(steps, 6);
            String caption = step == 10000 ? "＋１万" : "＋" + step;
            TextView add = ui.button(caption, BLUE, BG, () -> {
                int current = input(number);
                if (current < 0) current = row.min;
                setNumber(number, (int) Math.min(row.max, (long) current + step));
            });
            ui.pad(add, 2, 0);
            ui.flex(steps, add);
        }
        if (!money) {
            ui.space(steps, 6);
            ui.flex(steps, ui.button("上限", BLUE, BG, () -> setNumber(number, row.max)));
        }
        ui.put(box, steps, -1, 42);
        TextView error = ui.text("", 13, PINK, false);
        ui.put(box, error, -1, -2);
        Runnable apply = () -> {
            try {
                stage(row, input(number), dialog);
            } catch (IllegalArgumentException ex) {
                error.setText(ex.getMessage());
            }
        };
        number.setOnEditorActionListener((v, code, event) -> {
            if (code != EditorInfo.IME_ACTION_DONE) return false;
            apply.run();
            return true;
        });
        LinearLayout actions = ui.box(false);
        ui.flex(actions, ui.button("取消", DIM, BORDER, dialog::dismiss));
        ui.space(actions, 10);
        ui.flex(actions, ui.button(link == null ? "应用修改" : "加入修改", BG, PINK, apply));
        ui.put(box, actions, -1, 48);
        dialog.show();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        number.requestFocus();
        number.selectAll();
    }

    private void stage(EditSession.Row row, int value, AlertDialog dialog) {
        if (link != null && session.size() >= 1024 && !session.changed(row))
            throw new IllegalArgumentException("请先写入当前 １０２４ 项，再继续编辑。");
        session.set(row, value);
        dialog.dismiss();
        updateHeader();
        refresh(false);
    }

    private void editMaterial(EditSession.Row row) {
        LinearLayout box = ui.box(true);
        ui.pad(box, 18, 18);
        AlertDialog dialog = panel(box);
        editPanel = dialog;
        dialog.setOnDismissListener(ignored -> { if (editPanel == dialog) editPanel = null; });
        new MaterialPanel(ui, box, dialog, session, row, queries[1], link != null,
                value -> stage(row, value, dialog));
        dialog.show();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    private void setNumber(EditText number, int value) {
        number.setText(Integer.toString(value));
        number.setSelection(number.length());
    }

    private int input(EditText number) {
        try { return Integer.parseInt(number.getText().toString().trim()); }
        catch (NumberFormatException bad) { return -1; }
    }

    private AlertDialog panel(LinearLayout box) {
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(scroll).create();
        dialog.getWindow().setBackgroundDrawable(ui.shape(PANEL, 22, BORDER));
        return dialog;
    }

    private void review() {
        if (busy || session == null || session.size() == 0) return;
        hideKeyboard();
        var rows = session.edited();
        LinearLayout body = ui.box(true);
        ui.pad(body, 18, 16);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(body).create();
        dialog.getWindow().setBackgroundDrawable(ui.shape(PANEL, 22, BORDER));
        TextView heading = ui.line("核对修改  ·  " + GameLink.full(rows.size()), 20, INK, true);
        ui.put(body, heading, -1, -2);
        ui.space(body, 5);
        ui.put(body, ui.line("点条目重新编辑，点右侧箭头撤销", 13, DIM, false), -1, -2);
        ui.space(body, 12);
        ListView changes = new ListView(this);
        changes.setDivider(new ColorDrawable(BORDER));
        changes.setDividerHeight(ui.dp(1));
        changes.setAdapter(new android.widget.BaseAdapter() {
            public int getCount() { return rows.size(); }
            public EditSession.Row getItem(int index) { return rows.get(index); }
            public long getItemId(int index) { return index; }
            public View getView(int index, View recycled, android.view.ViewGroup parent) {
                EditSession.Row row = getItem(index);
                LinearLayout cell = ui.box(false);
                LinearLayout detail = ui.box(true);
                ui.pad(detail, 1, 10);
                cell.addView(detail, new LinearLayout.LayoutParams(0, -2, 1));
                boolean unit = row.entry.kind == Catalog.UNIT;
                String extra = unit ? "  #" + row.key.substring(3) : "";
                ui.put(detail, ui.text(row.entry.name + extra, 15, INK, true), -1, -2);
                ui.space(detail, 4);
                String delta = (unit ? "等级  " : "") + ui.number(row.original) + "   →   "
                        + ui.number(session.value(row)) + (row.entry.material != null ? " 点" : "");
                ui.put(detail, ui.text(delta, 14, PINK, true), -1, -2);
                detail.setOnClickListener(v -> { dialog.dismiss(); edit(row); });
                Glyph undo = ui.icon(RESET, BLUE, 20);
                undo.setContentDescription("撤销" + row.entry.name);
                undo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
                undo.setOnClickListener(v -> {
                    session.revert(row);
                    rows.remove(row);
                    updateHeader();
                    refresh(false);
                    if (rows.isEmpty()) dialog.dismiss();
                    else {
                        heading.setText("核对修改  ·  " + GameLink.full(rows.size()));
                        notifyDataSetChanged();
                    }
                });
                ui.put(cell, undo, 44, 48);
                return cell;
            }
        });
        body.addView(changes, new LinearLayout.LayoutParams(-1, -2, 1));
        ui.space(body, 12);
        if (link != null) {
            ui.put(body, ui.text("写入 " + link.label + "。请确认游戏已停在主页。写入会关闭后台游戏，返回时重新载入，未保存的操作会丢失。",
                    13, GOLD, false), -1, -2);
            ui.space(body, 12);
        }
        LinearLayout actions = ui.box(false);
        ui.flex(actions, ui.button("返回", INK, BORDER, dialog::dismiss));
        ui.space(actions, 10);
        ui.flex(actions, ui.button(link == null ? "另存副本" : "写入游戏", BG, PINK, () -> {
            dialog.dismiss();
            if (link == null) chooseOutput(); else submit(false);
        }));
        ui.put(body, actions, -1, 48);
        dialog.show();
    }

    private void reset() {
        if (busy) return;
        new AlertDialog.Builder(this).setMessage(link == null ? "撤销本次全部修改？已另存的文件不受影响。"
                        : "撤销本次还未写入的全部修改？")
                .setNegativeButton("取消", null)
                .setPositiveButton("全部撤销", (d, index) -> {
                    session.clear();
                    saved = "{}";
                    updateHeader();
                    refresh(true);
                }).show();
    }

    private void help() {
        new AlertDialog.Builder(this).setTitle("使用存档编辑器")
                .setMessage("游戏直连\n１　简中独立版停在主页，切到修改器，点「连接游戏」。\n"
                        + "２　点条目，输入数量或等级，点「加入修改」。\n"
                        + "３　点右上角「写入」，核对当前存档后点「写入游戏」。返回时游戏会重新载入。"
                        + "进度未变时，可在「账户信息」撤回上次写入。\n\n"
                        + "强化材料\n在「物品修改」中搜罐名或点「强化材料」。按个数折算或设置通用点数，之后在游戏中使用。直连需要游戏 ９１４８ 或更高版本。\n\n"
                        + "文件模式\n点左上角打开游戏导出的存档文件。修改后另存副本，在游戏内手动导入。两种模式相互独立。")
                .setPositiveButton("知道了", null).show();
    }

    private void setBusy(boolean value, String message) {
        busy = value;
        updateHeader();
        if (message != null) status.setText(message);
    }

    private void updateHeader() {
        boolean active = !busy && session != null;
        boolean loaded = session != null && session.source != null;
        boolean changed = loaded && session.size() > 0;
        open.setEnabled(active);
        search.setEnabled(active);
        boolean connect = !loaded || (link != null && !changed);
        String action = !loaded ? "连接游戏" : link != null ? changed
                ? "写入 · " + GameLink.full(session.size()) : "重新读取"
                : changed ? "另存 · " + GameLink.full(session.size()) : "另存副本";
        save.setEnabled(active && (changed || connect));
        saveLabel.setText(action);
        saveLabel.setTextColor(changed || connect ? BG : DIM);
        saveIcon.setVisibility(connect ? View.GONE : View.VISIBLE);
        saveIcon.tint(changed ? BG : DIM);
        save.setContentDescription(action);
        ui.surface(save, changed ? PINK : connect ? MINT : PANEL, 12, 0);
        if (!busy) {
            fileTitle.setText(loaded ? filename : "打开存档");
            open.setContentDescription(link == null ? "打开存档" : "直连选项");
            status.setTextColor(changed ? (dirty() ? PINK : MINT) : link != null ? MINT : DIM);
            status.setText(!loaded ? "本地文件 · 图鉴预览" : link != null
                    ? changed ? "游戏直连 · 待写入" : "游戏直连 · 更多操作"
                    : !changed ? "已校验 · 点此切换存档"
                    : dirty() ? GameLink.full(session.size()) + " 项修改未另存" : "已另存副本");
        }
    }

    private boolean dirty() {
        return session != null && session.size() > 0 && !session.snapshot().equals(saved);
    }

    private void confirmReplace() {
        if (busy) return;
        hideKeyboard();
        if (session.source == null) { chooseSource(); return; }
        boolean direct = link != null;
        new AlertDialog.Builder(this).setTitle(direct ? "直连选项" : "切换存档")
                .setItems(new String[]{direct ? "重新读取游戏" : "连接游戏", "打开存档文件"}, (d, i) -> {
                    Runnable run = i == 0 ? () -> connect(null) : this::chooseSource;
                    if (dirty()) warn("切换存档", run); else run.run();
                }).setNegativeButton("取消", null).show();
    }

    private void warn(String action, Runnable run) {
        new AlertDialog.Builder(this).setTitle(link == null ? "还有未另存的修改" : "还有未写入的修改")
                .setMessage("继续" + action + "会丢失当前修改。")
                .setPositiveButton(link == null ? "另存副本" : "核对修改", (d, i) -> review())
                .setNegativeButton("取消", null)
                .setNeutralButton("放弃并" + action, (d, i) -> run.run()).show();
    }

    private void display(GameLink current, boolean keepPosition) {
        if (keepPosition && tab > 0) positions[tab] = list.getFirstVisiblePosition();
        link = current;
        session = current.session;
        filename = current.label;
        source = null;
        deferredOutput = null;
        saved = "{}";
        needsRead = false;
        if (!keepPosition) {
            tab = 0;
            for (int i = 0; i < 4; i++) {
                filters[i] = 0;
                positions[i] = 0;
                queries[i] = "";
            }
        }
        setBusy(false, null);
        showTab(tab);
    }

    private void connect(Bundle state) {
        if (busy || catalog == null) return;
        hideKeyboard();
        setBusy(true, "正在读取当前存档…");
        files.execute(() -> {
            try {
                GameLink current = GameLink.read(this, catalog);
                boolean matching = state != null && current.token.equals(state.getString("gameToken"));
                if (matching) current.session.restore(state.getString("edits", "{}"));
                postIfAlive(() -> {
                    display(current, matching || link != null);
                    if (state != null && !matching && !"{}".equals(state.getString("edits", "{}")))
                        toast("游戏进度已变化，已读取最新存档，未应用旧修改。");
                });
            } catch (Exception error) { failure("无法连接游戏", error); }
        });
    }

    private void undoWrite() {
        if (busy || link == null || !link.undo || session.size() != 0) return;
        new AlertDialog.Builder(this).setTitle("撤回上次写入")
                .setMessage("将" + link.label + "恢复到上次写入前。若游戏进度已经改变，将取消撤回。")
                .setNegativeButton("取消", null)
                .setPositiveButton("确认撤回", (d, i) -> submit(true)).show();
    }

    private void submit(boolean undo) {
        if (busy || link == null) return;
        final GameLink previous = link;
        setBusy(true, undo ? "正在撤回…" : "正在写入游戏…");
        files.execute(() -> {
            try {
                String token = previous.submit(this, undo);
                GameLink current = null;
                EditSession empty = null;
                try { current = GameLink.read(this, catalog); }
                catch (Exception readError) { empty = new EditSession(catalog, null); }
                GameLink verified = current;
                EditSession preview = empty;
                postIfAlive(() -> {
                    if (verified != null) display(verified, true);
                    else {
                        // A confirmed write must not be submitted twice or display stale balances.
                        link = null;
                        session = preview;
                        filename = "";
                        saved = "{}";
                        setBusy(false, null);
                        showTab(0);
                    }
                    boolean checked = verified != null && token.equals(verified.token);
                    new AlertDialog.Builder(this)
                            .setTitle(undo ? "已撤回上次写入" : "已写入游戏")
                            .setMessage(checked ? previous.label + " 已重新读取。返回游戏后会自动载入存档，无需导入文件。"
                                    : "游戏已确认写入，但存档尚未核对。请重新读取后再修改。")
                            .setPositiveButton("返回游戏", (d, i) -> returnToGame())
                            .setNegativeButton(checked ? "继续修改" : "重新读取", (d, i) -> {
                                if (!checked) connect(null);
                            }).show();
                });
            } catch (Exception error) { failure(undo ? "未能撤回" : "未能写入游戏", error); }
        });
    }

    private void returnToGame() {
        if (busy || dirty()) return;
        try {
            startActivity(GameLink.launch(this));
            needsRead = true;
        } catch (Exception error) { failure("请手动打开游戏", error); }
    }

    @Override protected void onResume() {
        super.onResume();
        if (needsRead && link != null && !busy && !dirty()) {
            needsRead = false;
            connect(null);
        }
    }

    @Override protected void onStop() {
        if (link != null && !busy && !dirty() && editPanel == null) needsRead = true;
        super.onStop();
    }

    private Intent documentIntent(String action) {
        return new Intent(action).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(DocumentsContract.EXTRA_INITIAL_URI, SAVES);
    }

    private void chooseSource() {
        startActivityForResult(documentIntent(Intent.ACTION_OPEN_DOCUMENT), OPEN_SAVE);
    }

    private void chooseOutput() {
        String name = filename.replaceFirst("(?i)\\.zip$", "");
        startActivityForResult(documentIntent(Intent.ACTION_CREATE_DOCUMENT)
                .putExtra(Intent.EXTRA_TITLE, name + "_edited.zip"), CREATE_SAVE);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (request == OPEN_SAVE) {
            if (catalog == null) {
                deferredInput = uri;
            } else load(uri, null);
        } else if (request == CREATE_SAVE) {
            if (session == null || busy) deferredOutput = uri;
            else write(uri);
        }
    }

    private Uri deferredInput;
    private void load(Uri uri, Bundle restore) {
        setBusy(true, "正在校验存档…");
        files.execute(() -> {
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) throw new IOException("无法打开所选文件");
                SaveArchive archive = SaveArchive.read(input);
                EditSession loaded = new EditSession(catalog, archive);
                String name = filename(uri);
                if (restore != null) {
                    if (!archive.fingerprint.equals(restore.getString("hash"))) {
                        throw new IOException("原文件已变化，请重新打开");
                    }
                    loaded.restore(restore.getString("edits", "{}"));
                }
                postIfAlive(() -> {
                    session = loaded;
                    link = null;
                    filename = name;
                    source = uri;
                    if (restore == null) {
                        saved = "{}";
                        for (int i = 0; i < 4; i++) {
                            filters[i] = 0;
                            positions[i] = 0;
                            queries[i] = "";
                        }
                    } else saved = restore.getString("saved", "{}");
                    setBusy(false, null);
                    showTab(tab);
                    if (deferredOutput != null) {
                        Uri target = deferredOutput;
                        deferredOutput = null;
                        write(target);
                    }
                });
            } catch (Exception e) { failure("无法读取存档", e); }
        });
    }

    private void write(Uri target) {
        if (session == null || session.size() == 0 || source == null) return;
        if (source.equals(target) || (source.getAuthority() != null && source.getAuthority().equals(target.getAuthority())
                && DocumentsContract.isDocumentUri(this, source) && DocumentsContract.isDocumentUri(this, target)
                && DocumentsContract.getDocumentId(source).equals(DocumentsContract.getDocumentId(target)))) {
            toast("请选择新文件，避免覆盖原存档。");
            return;
        }
        setBusy(true, "正在另存…");
        files.execute(() -> {
            try {
                byte[] bytes = session.export();
                try (OutputStream out = getContentResolver().openOutputStream(target, "wt")) {
                    if (out == null) throw new IOException("无法写入所选位置");
                    out.write(bytes);
                }
                String name = filename(target);
                postIfAlive(() -> {
                    saved = session.snapshot();
                    setBusy(false, null);
                    new AlertDialog.Builder(this).setTitle("已另存副本")
                            .setMessage(name + "\n\n回到游戏的「管理存档」，导入这个 ZIP。建议选择空槽，保留原来的进度。")
                            .setPositiveButton("完成", null).show();
                });
            } catch (Exception e) { failure("无法另存副本", e); }
        });
    }

    private String filename(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getString(0);
        } catch (RuntimeException ignored) { /* Some providers don't expose file names. */ }
        return "ExviusSave.zip";
    }

    private void failure(String title, Exception error) {
        postIfAlive(() -> {
            deferredOutput = null;
            setBusy(false, null);
            String detail = error instanceof JSONException ? "存档字段格式不符合要求" : error.getMessage();
            AlertDialog.Builder notice = new AlertDialog.Builder(this).setTitle(title)
                    .setMessage(detail == null ? "请重新读取当前存档。" : detail);
            if (error instanceof GameLink.Conflict) {
                notice.setNegativeButton("保留修改", null)
                        .setPositiveButton("重新读取", (d, i) -> connect(null));
            } else notice.setPositiveButton("知道了", null);
            notice.show();
        });
    }

    private void postIfAlive(Runnable run) {
        runOnUiThread(() -> { if (!isDestroyed() && !isFinishing()) run.run(); });
    }

    private void hideKeyboard() {
        if (search == null) return;
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus();
    }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
        if (tab > 0) positions[tab] = list.getFirstVisiblePosition();
        for (int i = 0; i < 4; i++) {
            out.putString("q" + i, queries[i]);
            out.putInt("f" + i, filters[i]);
            out.putInt("p" + i, positions[i]);
        }
        if (source != null) {
            out.putString("source", source.toString());
            out.putString("hash", session.source.fingerprint);
            out.putString("edits", session.snapshot());
            out.putString("saved", saved);
        } else if (link != null) {
            out.putString("gameToken", link.token);
            if (session.size() <= 1024) out.putString("edits", session.snapshot());
        }
    }

    @Override public void onBackPressed() {
        if (busy) toast("请稍候…");
        else if (tab > 0 && search.length() > 0) search.setText("");
        else if (dirty()) warn("退出", this::finish);
        else finish();
    }

    @Override protected void onDestroy() {
        files.shutdown();
        adapter.close();
        super.onDestroy();
    }
}
