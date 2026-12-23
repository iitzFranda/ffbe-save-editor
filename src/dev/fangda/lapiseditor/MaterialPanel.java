package dev.fangda.lapiseditor;

import android.app.AlertDialog;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.IntConsumer;

import static dev.fangda.lapiseditor.Ui.*;

/** The number of pots is an input unit. Only the resulting common balance is staged. */
final class MaterialPanel {
    private final Ui ui;
    private final Enhancement material;
    private final int balance;
    private int variant;
    private boolean absolute;
    private final TextView title, rate;
    private final TextView[] choices;
    private TextView byCount, byTotal, result;
    private LinearLayout shortcuts;
    private EditText number;
    private String countText = "1", totalText;

    MaterialPanel(Ui ui, LinearLayout box, AlertDialog dialog, EditSession session,
                  EditSession.Row row, String query, boolean linked, IntConsumer stage) {
        this.ui = ui;
        material = row.entry.material;
        variant = material.variant(query);
        balance = session.value(row);
        totalText = Integer.toString(balance);
        absolute = session.changed(row);
        String subtitle = "强化材料  ·  " + material.label;
        if (row.editable) subtitle += "  ·  " + ui.number(balance) + " 点";
        ui.put(box, ui.text(subtitle, 13, MINT, true), -1, -2);
        ui.space(box, 6);
        title = ui.text("", 21, INK, true);
        rate = ui.text("", 13, DIM, false);
        ui.put(box, title, -1, -2);
        ui.space(box, 6);
        ui.put(box, rate, -1, -2);
        ui.space(box, 12);

        String[] names = material.variants.length == 4 ? new String[]{"小型", "普通", "巨型", "王"}
                : material.variants.length == 3 ? new String[]{"迷你", "普通", "国王"}
                : new String[]{"迷你", "普通"};
        LinearLayout variants = ui.box(false);
        choices = new TextView[names.length];
        for (int i = 0; i < choices.length; i++) {
            int index = i;
            choices[i] = chip(variants, names[i], () -> {
                variant = index;
                select();
                if (number != null) mode(false);
            });
            choices[i].setContentDescription(material.variants[i].name);
        }
        ui.put(box, variants, -1, 40);
        select();
        ui.space(box, 12);
        if (!row.editable) {
            String hint = linked ? "当前游戏没有提供强化材料余额。请覆盖升级至简中版 ９１４８ 或更高版本。"
                    : "连接游戏或打开存档文件后，可增加通用强化点数。";
            ui.put(box, ui.text(hint, 14, GOLD, false), -1, -2);
            ui.space(box, 16);
            ui.put(box, ui.button("关闭", INK, BORDER, dialog::dismiss), -1, 46);
            return;
        }
        LinearLayout modes = ui.box(false);
        byCount = chip(modes, "按个数增加", () -> mode(false));
        byTotal = chip(modes, "设置总点数", () -> mode(true));
        ui.put(box, modes, -1, 42);
        ui.space(box, 10);
        number = new EditText(box.getContext());
        number.setBackground(ui.shape(BG, 12, BORDER));
        number.setInputType(InputType.TYPE_CLASS_NUMBER);
        number.setImeOptions(EditorInfo.IME_ACTION_DONE);
        number.setTextColor(INK);
        number.setSingleLine();
        number.setTextSize(22);
        number.setGravity(Gravity.CENTER);
        number.setSelectAllOnFocus(true);
        ui.put(box, number, -1, 52);
        ui.space(box, 8);
        shortcuts = ui.box(false);
        ui.put(box, shortcuts, -1, 38);
        ui.space(box, 10);
        result = ui.text("", 15, MINT, true);
        ui.put(box, result, -1, -2);
        ui.space(box, 6);
        ui.put(box, ui.text("只改通用点数，不生成实体材料，不改变兵员。请回游戏自行强化。", 13, DIM, false), -1, -2);
        ui.space(box, 14);
        Runnable apply = () -> {
            try { stage.accept(target()); }
            catch (IllegalArgumentException bad) { error(bad.getMessage()); }
        };
        LinearLayout actions = ui.box(false);
        ui.flex(actions, ui.button("取消", DIM, BORDER, dialog::dismiss));
        ui.space(actions, 8);
        ui.flex(actions, ui.button(linked ? "加入修改" : "应用修改", BG, PINK, apply));
        ui.put(box, actions, -1, 46);
        number.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) { preview(); }
        });
        number.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            apply.run();
            return true;
        });
        mode(absolute);
        number.requestFocus();
        number.selectAll();
    }

    private TextView chip(LinearLayout parent, String label, Runnable tap) {
        if (parent.getChildCount() != 0) ui.space(parent, 6);
        TextView view = ui.button(label, BLUE, BG, tap);
        ui.pad(view, 2, 0);
        view.setMinHeight(0);
        ui.flex(parent, view);
        return view;
    }

    private void active(TextView view, boolean selected) {
        ui.surface(view, selected ? DEEP : BG, 10, selected ? PINK : 0);
        view.setTextColor(selected ? PINK : DIM);
        view.setSelected(selected);
    }

    private void select() {
        Catalog.Entry entry = material.variants[variant];
        title.setText(entry.name);
        rate.setText("编号 " + entry.id + "  ·  每个 " + ui.number(material.gains[variant]) + " 点");
        for (int i = 0; i < choices.length; i++) active(choices[i], i == variant);
    }

    private void mode(boolean total) {
        if (number.length() != 0) {
            if (absolute) totalText = number.getText().toString();
            else countText = number.getText().toString();
        }
        absolute = total;
        active(byCount, !total);
        active(byTotal, total);
        number.setContentDescription(total ? "目标总点数" : "增加个数");
        shortcuts.removeAllViews();
        if (total) {
            chip(shortcuts, "当前值", () -> fill(Integer.toString(balance)));
            chip(shortcuts, "清零", () -> fill("0"));
        } else {
            for (int n : new int[]{1, 10, 20, 100})
                chip(shortcuts, GameLink.full(n) + "个", () -> fill(Integer.toString(n)));
        }
        fill(total ? totalText : countText);
    }

    private void fill(String value) {
        number.setText(value);
        number.selectAll();
    }

    private int target() {
        int amount;
        try { amount = Integer.parseInt(number.getText().toString()); }
        catch (NumberFormatException error) { throw new IllegalArgumentException("请输入有效的整数"); }
        if (amount < 0) throw new IllegalArgumentException("不能输入负数");
        return absolute ? amount : material.add(balance, variant, amount);
    }

    private void preview() {
        try {
            int value = target();
            result.setTextColor(MINT);
            result.setText((absolute ? "通用点数  " : "增加 " + ui.number(value - balance) + " 点  ·  ")
                    + "合计 " + ui.number(value) + " 点");
        } catch (IllegalArgumentException bad) { error(bad.getMessage()); }
    }

    private void error(String text) {
        result.setTextColor(PINK);
        result.setText(text);
    }
}
