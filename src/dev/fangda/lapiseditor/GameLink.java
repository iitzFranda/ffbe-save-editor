package dev.fangda.lapiseditor;

import android.content.ContentProviderClient;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.content.pm.Signature;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;

import org.json.JSONException;

import java.io.DataInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/** One read of the companion game. Only the unmodified revision and staged deltas go back. */
final class GameLink {
    private static final String GAME = "com.exvius.offline.zhcn";
    private static final String AUTHORITY = GAME + ".editor";
    private static final String GAME_SHA256 = "8af46eaba7d7bb695b8c7cd2e173e010e13a612575cc3cef17d97a10825982ed";
    private static final String INSTALL = "请先安装支持直连的简中独立版（９１４７ 或更高），进入游戏主页后切到修改器。也可以继续使用本地存档文件。";
    private static final String UNTRUSTED = "应用签名不匹配。请使用同一项目发布的游戏和修改器。";
    static final class Conflict extends IOException {
        Conflict() { super("游戏进度或存档槽已变化，本次没有覆盖存档。重新读取会放弃当前待写入的修改。"); }
    }
    private static final class Busy extends IOException {
        Busy() { super("游戏仍在前台或正在保存。请先回到游戏主页，切到修改器后稍等再试。"); }
    }

    final String token, label;
    final boolean undo;
    final EditSession session;

    private GameLink(String token, String label, boolean undo, EditSession session) {
        this.token = token;
        this.label = label;
        this.undo = undo;
        this.session = session;
    }

    private static void verify(Context context) throws IOException {
        PackageManager pm = context.getPackageManager();
        ProviderInfo provider = pm.resolveContentProvider(AUTHORITY, 0);
        if (provider == null || !GAME.equals(provider.packageName)
                || !"com.exvius.local.EditorProvider".equals(provider.name)) throw new IOException(INSTALL);
        try {
            PackageInfo info = pm.getPackageInfo(GAME, PackageManager.GET_SIGNING_CERTIFICATES);
            if (info.getLongVersionCode() < 9147) throw new IOException(INSTALL);
            Signature[] signatures = info.signingInfo.getApkContentsSigners();
            if (signatures.length != 1) throw new IOException(UNTRUSTED);
            StringBuilder hex = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(signatures[0].toByteArray()))
                hex.append(String.format(Locale.ROOT, "%02x", b & 255));
            if (!GAME_SHA256.contentEquals(hex)) throw new IOException(UNTRUSTED);
        } catch (PackageManager.NameNotFoundException unavailable) { throw new IOException(INSTALL); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    private static Bundle request(Context c, String action, String expected, String changes) throws IOException {
        verify(c);
        Bundle extras = new Bundle();
        extras.putInt("protocol", 1);
        if (changes != null) {
            if (changes.length() > 65536) throw new IOException("修改太多，请分批写入。");
            extras.putString("changes", changes);
        }
        try (ContentProviderClient client = c.getContentResolver().acquireUnstableContentProviderClient(AUTHORITY)) {
            if (client == null) throw new IOException(INSTALL);
            Bundle result = client.call(action, expected, extras);
            if (result == null || result.getInt("protocol") != 1) throw new IOException(INSTALL);
            switch (result.getString("status", "")) {
                case "ok": return result;
                case "busy": throw new Busy();
                case "stale": throw new Conflict();
                case "missing": throw new IOException("未找到当前存档。请先进入简中版游戏并完成首次保存。");
                case "invalid": throw new IOException("存档或修改值未通过游戏校验，请重新读取后检查数量和等级。");
                case "unsupported": throw new IOException("直连版本不匹配，请更新两个应用。");
                default: throw new IOException("无法确认结果，请检查剩余空间并重新读取游戏存档。");
            }
        } catch (RemoteException failure) {
            throw new IOException("与游戏的连接已中断，请重新读取游戏，核对修改是否成功。");
        } catch (SecurityException failure) { throw new IOException(UNTRUSTED); }
    }

    static GameLink read(Context context, Catalog catalog) throws IOException, JSONException {
        // Android may resume this activity before it stops the previous app.
        // Retry only a refused read. Never replay a write or undo after a lost reply.
        Bundle result;
        for (int attempt = 0; ; attempt++) {
            try {
                result = request(context, "read", null, null);
                break;
            } catch (Busy busy) {
                if (attempt == 6) throw busy;
                android.os.SystemClock.sleep(120L * (attempt + 1));
            }
        }
        ParcelFileDescriptor descriptor = result.getParcelable("data");
        if (descriptor == null) throw new IOException("未收到存档数据。");
        try (DataInputStream in = new DataInputStream(new ParcelFileDescriptor.AutoCloseInputStream(descriptor))) {
            int length = result.getInt("length"), slot = result.getInt("slot");
            String token = result.getString("token", "");
            if (slot < 1 || slot > 10 || !token.matches(slot + ":[0-9a-f]{64}")
                    || length <= 0 || length > 64 * 1024 * 1024) throw new IOException("游戏返回的数据格式异常。");
            byte[] fields = new byte[length];
            in.readFully(fields);
            if (in.read() != -1) throw new IOException("游戏返回的数据长度异常。");
            String title = "存档 " + full(slot);
            String label = result.getString("label", "");
            EditSession session = new EditSession(catalog, SaveArchive.linked(fields, label));
            if (label.isEmpty()) label = session.player;
            if (!label.isEmpty()) title += " · " + label;
            return new GameLink(token, title, result.getBoolean("undo"), session);
        }
    }

    static String full(int value) {
        StringBuilder out = new StringBuilder();
        for (char digit : String.valueOf(value).toCharArray()) out.append((char)(digit + 0xfee0));
        return out.toString();
    }

    String submit(Context c, boolean restore) throws IOException {
        if (restore && (!undo || session.size() != 0)) throw new IOException("请重新读取后再撤回。");
        if (session.size() > 1024) throw new IOException("一次最多写入 １０２４ 项，请分批修改。");
        Bundle result = request(c, restore ? "undo" : "apply", token, restore ? null : session.snapshot());
        return result.getString("token", "");
    }

    static Intent launch(Context c) throws IOException {
        verify(c);
        Intent intent = c.getPackageManager().getLaunchIntentForPackage(GAME);
        if (intent == null) throw new IOException(INSTALL);
        return intent;
    }
}
