package dev.fangda.lapiseditor;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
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
import android.view.WindowInsetsController;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class EditorActivity extends Activity {
    private static final int OPEN_SAVE = 10;
    private static final int CREATE_SAVE = 11;
    private static final Uri EXVIUS_SAVES = DocumentsContract.buildDocumentUri(
            "com.android.externalstorage.documents", "primary:Download/Exvius Saves");

    private final ExecutorService files = Executors.newSingleThreadExecutor();
    private int surface;
    private int panel;
    private int text;
    private int muted;
    private int accent;
    private int onAccent;
    private int error;
    private TextView status;
    private TextView currentBalance;
    private LinearLayout editor;
    private EditText amount;
    private Button choose;
    private Button export;
    private SaveArchive archive;
    private Uri source;
    private String sourceName;
    private boolean busy;

    @Override
    public void onCreate(Bundle state) {
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        if (dark) {
            setTheme(android.R.style.Theme_Material_NoActionBar);
        }
        super.onCreate(state);
        surface = dark ? 0xff111719 : 0xfff4f8f7;
        panel = dark ? 0xff1c272b : 0xffe4efed;
        text = dark ? 0xffe6f0ef : 0xff122627;
        muted = dark ? 0xffb8caca : 0xff425d5b;
        accent = dark ? 0xff9bdad2 : 0xff14665f;
        onAccent = dark ? 0xff0d3834 : 0xffffffff;
        error = dark ? 0xffffb4ab : 0xffa12722;

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(surface);
        scroll.setFillViewport(true);
        scroll.setOnApplyWindowInsetsListener((view, windowInsets) -> {
            var insets = windowInsets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom);
            return windowInsets;
        });
        FrameLayout frame = new FrameLayout(this);
        scroll.addView(frame);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(24), dp(34), dp(24), dp(32));
        frame.addView(form, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        form.setFocusableInTouchMode(true);

        TextView title = label("Lapis 存档编辑器", 28, text, true);
        title.setAccessibilityHeading(true);
        add(form, title, 0);
        add(form, label("编辑 FFBE Offline 导出存档中的免费 Lapis，再另存为 ZIP。", 16, muted, false), 10);

        choose = button("选择存档 ZIP", false);
        choose.setOnClickListener(view -> {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/zip")
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(DocumentsContract.EXTRA_INITIAL_URI, EXVIUS_SAVES);
            startActivityForResult(pick, OPEN_SAVE);
        });
        add(form, choose, 26);

        editor = new LinearLayout(this);
        editor.setOrientation(LinearLayout.VERTICAL);
        editor.setPadding(dp(20), dp(20), dp(20), dp(20));
        editor.setBackground(shape(panel, 16));
        editor.setVisibility(View.GONE);
        add(form, editor, 20);
        currentBalance = label("", 24, text, true);
        add(editor, currentBalance, 0);
        TextView newBalance = label("新的免费 Lapis", 14, muted, true);
        add(editor, newBalance, 20);
        amount = new EditText(this);
        amount.setId(View.generateViewId());
        newBalance.setLabelFor(amount.getId());
        amount.setSingleLine();
        amount.setTextColor(text);
        amount.setTextSize(20);
        amount.setMinHeight(dp(56));
        amount.setSelectAllOnFocus(true);
        amount.setInputType(InputType.TYPE_CLASS_NUMBER);
        amount.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            public void onTextChanged(CharSequence value, int start, int before, int count) {
                updateExport();
            }
            public void afterTextChanged(Editable value) {}
        });
        add(editor, amount, 4);

        export = button("导出修改后的 ZIP", true);
        export.setOnClickListener(view -> chooseOutput());
        export.setEnabled(false);
        add(editor, export, 14);

        status = label("先在游戏的 Manage saves 中导出一个存档。", 14, muted, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(form, status, 20);
        setContentView(scroll);
        scroll.post(() -> {
            WindowInsetsController controller = scroll.getWindowInsetsController();
            if (controller != null) {
                int lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(dark ? 0 : lightBars, lightBars);
            }
        });
        form.requestFocus();
        if (state != null && state.getString("source") != null) {
            open(Uri.parse(state.getString("source")), state.getString("amount"));
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (source != null) {
            state.putString("source", source.toString());
            state.putString("amount", amount.getText().toString());
        }
    }

    @Override
    protected void onDestroy() {
        files.shutdown();
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        if (request == OPEN_SAVE) {
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
                // This provider only grants access while the activity is open.
            }
            open(uri, null);
        } else if (request == CREATE_SAVE && archive != null) {
            if (uri.equals(source)) {
                message("请选择新文件，避免覆盖原存档。", true);
                return;
            }
            write(uri);
        }
    }

    private void open(Uri uri, String restoredAmount) {
        setBusy(true);
        message("正在读取并校验存档…", false);
        files.execute(() -> {
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) {
                    throw new IOException("所选文件无法打开");
                }
                SaveArchive loaded = SaveArchive.read(input);
                String name = filename(uri);
                runOnUiThread(() -> {
                    source = uri;
                    sourceName = name;
                    archive = loaded;
                    presentArchive(restoredAmount);
                    setBusy(false);
                });
            } catch (IOException | JSONException | SecurityException exception) {
                reportFileError("无法读取存档", exception);
            }
        });
    }

    private void presentArchive(String restoredAmount) {
        String balance = NumberFormat.getIntegerInstance(Locale.getDefault()).format(archive.balance());
        currentBalance.setText("当前免费 Lapis  " + balance);
        amount.setText(restoredAmount != null ? restoredAmount : Integer.toString(archive.balance()));
        editor.setVisibility(View.VISIBLE);
        message("已打开 " + sourceName, false);
    }

    private void chooseOutput() {
        if (editedBalance() == null) {
            return;
        }
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(amount.getWindowToken(), 0);
        String baseName = sourceName.replaceFirst("(?i)\\.zip$", "");
        Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip")
                .addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_TITLE, baseName + "_lapis.zip")
                .putExtra(DocumentsContract.EXTRA_INITIAL_URI, EXVIUS_SAVES);
        startActivityForResult(create, CREATE_SAVE);
    }

    private void write(Uri uri) {
        Integer requested = editedBalance();
        if (requested == null) {
            message("请输入 0 到 2,147,483,647 之间的整数。", true);
            return;
        }
        SaveArchive selected = archive;
        setBusy(true);
        message("正在生成修改后的 ZIP…", false);
        files.execute(() -> {
            try {
                byte[] bytes = selected.replaceBalance(requested);
                try (OutputStream output = getContentResolver().openOutputStream(uri, "wt")) {
                    if (output == null) {
                        throw new IOException("无法打开所选导出位置");
                    }
                    output.write(bytes);
                }
                String name = filename(uri);
                runOnUiThread(() -> {
                    setBusy(false);
                    message("已导出 " + name + "。回到游戏，选择 Import save 导入。", false);
                });
            } catch (IOException | JSONException | SecurityException exception) {
                reportFileError("无法导出存档", exception);
            }
        });
    }

    private void reportFileError(String action, Exception exception) {
        String detail = exception instanceof JSONException ? "存档数据格式不符合要求" : exception.getMessage();
        runOnUiThread(() -> {
            setBusy(false);
            message(action + "。 " + (detail == null ? "请重试。" : detail), true);
        });
    }

    private String filename(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) {
                return cursor.getString(0);
            }
        }
        return "ExviusSave.zip";
    }

    private Integer editedBalance() {
        try {
            int value = Integer.parseInt(amount.getText().toString());
            return value >= 0 ? value : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private void updateExport() {
        if (export == null) {
            return;
        }
        Integer value = editedBalance();
        export.setEnabled(!busy && archive != null && value != null && value != archive.balance());
        if (!busy && archive != null && amount.length() > 0 && value == null) {
            amount.setError("请输入 0 到 2,147,483,647 之间的整数。");
        }
    }

    private void setBusy(boolean value) {
        busy = value;
        choose.setEnabled(!value);
        amount.setEnabled(!value);
        updateExport();
    }

    private void message(String value, boolean isError) {
        status.setTextColor(isError ? error : muted);
        status.setText(value);
    }

    private TextView label(String value, int size, int color, boolean bold) {
        TextView label = new TextView(this);
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(color);
        if (bold) {
            label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        label.setLineSpacing(dp(2), 1f);
        return label;
    }

    private Button button(String title, boolean primary) {
        Button button = new Button(this);
        button.setText(title);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setMinHeight(dp(50));
        button.setPadding(dp(14), dp(8), dp(14), dp(8));
        button.setStateListAnimator(null);

        int[][] states = {{-android.R.attr.state_enabled}, {}};
        button.setTextColor(new ColorStateList(states, new int[]{muted, primary ? onAccent : accent}));
        GradientDrawable background = shape(primary ? accent : panel, 12);
        if (primary) {
            background.setColor(new ColorStateList(states, new int[]{panel, accent}));
        }
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf(primary ? 0x33ffffff : 0x260e675e), background, null));
        return button;
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private void add(LinearLayout parent, View child, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(top);
        parent.addView(child, params);
    }

    private int dp(int amount) {
        return Math.round(amount * getResources().getDisplayMetrics().density);
    }
}
