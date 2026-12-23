package dev.fangda.lapiseditor;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Only master IDs with both a local definition and a display name can be added. */
final class Catalog {
    static final int UNIT = 10, ITEM = 20, EQUIP = 21, MATERIA = 22, TICKET = 23;
    final Map<String, Entry> entries = new LinkedHashMap<>();

    static String key(int kind, String id) { return kind + "/" + id; }

    static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replace("萨菲罗斯", "赛菲罗斯").replace("拉斯韦尔", "拉斯威尔")
                .replace(" ", "");
    }

    static final class Entry {
        final int kind, limit;
        final String id, name, english, detail, icon, search;
        final int[] experience;

        Entry(int kind, String id, String name, String english, int limit,
              int[] experience, String detail, String icon) {
            this.kind = kind;
            this.id = id;
            this.name = name;
            this.english = english;
            this.limit = limit;
            this.experience = experience;
            this.detail = detail;
            this.icon = icon;
            search = normalize(id + "\n" + name + "\n" + english);
        }

        String category() {
            switch (kind) {
                case UNIT: return "兵员";
                case EQUIP: return "装备";
                case MATERIA: return "能力";
                case TICKET: return "重要";
                case ITEM: return "道具";
                default: return "账户";
            }
        }
    }

    private static BufferedReader reader(InputStream input) {
        return new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
    }

    Catalog(InputStream names, InputStream levels) throws IOException {
        Map<String, int[]> curves = new HashMap<>();
        try (BufferedReader xp = reader(levels); BufferedReader rows = reader(names)) {
            String line;
            while ((line = xp.readLine()) != null) {
                String[] values = line.split("\t");
                int[] curve = new int[values.length];
                for (int i = 1; i < curve.length; i++) {
                    curve[i] = Integer.parseInt(values[i]);
                    if (curve[i] < curve[i - 1]) throw new IOException("经验表无效");
                }
                curves.put(values[0], curve);
            }
            while ((line = rows.readLine()) != null) {
                String[] t = line.split("\t", -1);
                if (t.length != 8) throw new IOException("目录格式无效");
                int kind = Integer.parseInt(t[0]);
                int cap = Integer.parseInt(t[4]);
                int[] curve = curves.get(t[5]);
                Entry entry = new Entry(kind, t[1], t[2], t[3], cap, curve, t[6], t[7]);
                if (Integer.parseInt(t[1]) <= 0 || cap < 1 || (kind == UNIT && (curve == null || curve.length <= cap))
                        || entries.put(key(kind, t[1]), entry) != null) {
                    throw new IOException("目录编号或等级范围无效");
                }
            }
            if (entries.isEmpty()) throw new IOException("目录为空");
        }
    }
}
