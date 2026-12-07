package dev.fangda.lapiseditor;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

final class SaveArchive {
    private static final String MANIFEST = "manifest.json";
    private static final String CAMPAIGN = "campaign.json";
    private static final String FREE_LAPIS = "lapis_free";
    private static final long MAX_EXPANDED_BYTES = 64L * 1024 * 1024;
    private static final int MAX_ENTRIES = 128;

    private final Map<String, byte[]> files;
    private final int balance;

    private SaveArchive(Map<String, byte[]> files, int balance) {
        this.files = files;
        this.balance = balance;
    }

    static SaveArchive read(InputStream source) throws IOException, JSONException {
        Map<String, byte[]> files = new LinkedHashMap<>();
        long total = 0;
        try (ZipInputStream zip = new ZipInputStream(source)) {
            byte[] buffer = new byte[8192];
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (files.size() >= MAX_ENTRIES || files.containsKey(name)) {
                    throw new IOException("ZIP 包含过多或重复的条目");
                }
                ByteArrayOutputStream contents = new ByteArrayOutputStream();
                int count;
                while ((count = zip.read(buffer)) != -1) {
                    total += count;
                    if (total > MAX_EXPANDED_BYTES) {
                        throw new IOException("解包后的存档超过 64 MB");
                    }
                    contents.write(buffer, 0, count);
                }
                files.put(name, contents.toByteArray());
            }
        }

        if (!files.containsKey(CAMPAIGN) || !files.containsKey(MANIFEST)) {
            throw new IOException("请选择游戏导出的存档 ZIP");
        }
        JSONObject manifest = parse(files.get(MANIFEST));
        if (!"exvius-save-1".equals(manifest.optString("format"))
                || !"exvius.offline".equals(manifest.optString("game"))) {
            throw new IOException("不支持此存档格式，请选择 FFBE Offline 的导出 ZIP");
        }
        JSONObject entries = manifest.getJSONObject("entries");
        if (entries.optJSONObject(CAMPAIGN) == null) {
            throw new IOException("存档清单缺少 campaign.json 的校验信息");
        }
        for (var names = entries.keys(); names.hasNext(); ) {
            String name = names.next();
            if (entries.isNull(name)) {
                continue;
            }
            JSONObject metadata = entries.getJSONObject(name);
            byte[] contents = files.get(name);
            if (contents == null || metadata.getLong("length") != contents.length
                    || !sha256(contents).equalsIgnoreCase(metadata.getString("sha256"))) {
                throw new IOException("存档完整性校验失败，请从游戏重新导出");
            }
        }
        JSONObject campaign = parse(files.get(CAMPAIGN));
        if (!(campaign.get("version") instanceof Number)) {
            throw new IOException("存档版本字段无效");
        }
        for (String required : new String[]{"meta", "identity", "rank", "currencies",
                "inventory", "party", "progress"}) {
            campaign.getJSONObject(required);
        }
        campaign.getJSONArray("roster");
        Object amount = campaign.getJSONObject("currencies").get(FREE_LAPIS);
        if (!(amount instanceof Integer || amount instanceof Long)
                || ((Number) amount).longValue() < 0 || ((Number) amount).longValue() > Integer.MAX_VALUE) {
            throw new IOException("免费 Lapis 金额超出支持范围");
        }
        return new SaveArchive(files, ((Number) amount).intValue());
    }

    int balance() {
        return balance;
    }

    byte[] replaceBalance(int amount) throws IOException, JSONException {
        if (amount < 0) {
            throw new IllegalArgumentException("金额必须大于或等于 0");
        }
        JSONObject campaign = parse(files.get(CAMPAIGN));
        campaign.getJSONObject("currencies").put(FREE_LAPIS, amount);
        byte[] campaignBytes = encode(campaign);
        JSONObject manifest = parse(files.get(MANIFEST));
        JSONObject entry = manifest.getJSONObject("entries").getJSONObject(CAMPAIGN);
        entry.put("length", campaignBytes.length);
        entry.put("sha256", sha256(campaignBytes));

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            byte[] manifestBytes = encode(manifest);
            for (Map.Entry<String, byte[]> file : files.entrySet()) {
                String name = file.getKey();
                byte[] contents = file.getValue();
                if (name.equals(CAMPAIGN)) {
                    contents = campaignBytes;
                } else if (name.equals(MANIFEST)) {
                    contents = manifestBytes;
                }
                zip.putNextEntry(new ZipEntry(name));
                zip.write(contents);
                zip.closeEntry();
            }
        }
        return output.toByteArray();
    }

    private static JSONObject parse(byte[] bytes) throws JSONException {
        return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
    }

    private static byte[] encode(JSONObject object) throws JSONException {
        return object.toString(0).getBytes(StandardCharsets.UTF_8);
    }

    private static String sha256(byte[] contents) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(contents);
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                hex.append(Character.forDigit((value & 0xff) >>> 4, 16));
                hex.append(Character.forDigit(value & 0xf, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
