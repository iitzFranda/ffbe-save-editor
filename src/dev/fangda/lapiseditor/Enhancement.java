package dev.fangda.lapiseditor;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.json.JSONException;
import org.json.JSONObject;

/** One editable balance per r54 common material type. Each source is a denomination, not a unit to add. */
final class Enhancement {
    final String token, label, aliases;
    final Catalog.Entry[] variants;
    final int[] gains;

    private Enhancement(Catalog catalog, String token, String label, String tags, int[] ids, int[] gains)
            throws IOException {
        this.token = token;
        this.label = label;
        this.gains = gains;
        this.variants = new Catalog.Entry[ids.length];
        StringBuilder terms = new StringBuilder("强化材料\n").append(label).append('\n').append(tags);
        for (int i = 0; i < ids.length; i++) {
            Catalog.Entry source = catalog.entries.get(Catalog.key(Catalog.UNIT, Integer.toString(ids[i])));
            if (source == null) throw new IOException("缺少强化材料目录，请重新生成目录");
            variants[i] = source;
            terms.append('\n').append(source.search);
        }
        aliases = Catalog.normalize(terms.toString());
    }

    static List<Enhancement> all(Catalog catalog) throws IOException {
        List<Enhancement> materials = new ArrayList<>();
        // Equivalent to the material exchange in exvius_actions_shops.convert_material_units.
        materials.add(new Enhancement(catalog, "jWS57HG3", "极限技经验", "LB\n爆破罐\n极限技罐",
                new int[]{905000102, 905000103, 905000104}, new int[]{100, 3000, 10000}));
        String[] stats = {"生命", "法力", "攻击", "防御", "魔力", "精神"};
        String[] tags = {"HP\n体力", "MP\n魔法值", "ATK", "DEF", "MAG", "SPR"};
        String[] pots = {"LD4UJaf0", "ui34MYgo", "5sNq90o6", "0xgsDY9E", "VSL4Wj9z", "y7Z5AmhC"};
        String[] doors = {"h5s68EtJ", "eu2DXK4I", "8RUQtk4i", "8cj19yhb", "rjK5oB1H", "16NCtrGw"};
        for (int i = 0; i < stats.length; i++) {
            int base = 900000101 + i * 1000;
            materials.add(new Enhancement(catalog, pots[i], stats[i] + "强化", tags[i],
                    new int[]{base, base + 100, base + 200},
                    i == 0 ? new int[]{10, 30, 50} : i == 1 ? new int[]{5, 10, 15} : new int[]{1, 5, 10}));
        }
        for (int i = 0; i < stats.length; i++) {
            int base = 903001101 + i * 100;
            materials.add(new Enhancement(catalog, doors[i], stats[i] + "上限", tags[i],
                    new int[]{base, base + 1},
                    i == 0 ? new int[]{10, 30} : i == 1 ? new int[]{5, 10} : new int[]{1, 5}));
        }
        // Level-one cactuars: base EXP plus the r54 rarity bonus, never an owned unit's EXP.
        materials.add(new Enhancement(catalog, "XeRVw3s2", "兵员经验", "EXP\n仙人掌",
                new int[]{900020101, 900020201, 900020301, 900020401}, new int[]{5000, 10000, 30000, 100000}));
        return materials;
    }

    String key() { return "points/" + token; }

    /** Prefer the largest denomination unless the query identifies a specific one. */
    int variant(String text) {
        String term = Catalog.normalize(text.trim());
        if (!term.isEmpty()) {
            for (int i = 0; i < variants.length; i++)
                if (variants[i].matchRank(term) == 0) return i;
            for (int i = variants.length - 1; i >= 0; i--)
                if (variants[i].search.contains(term)) return i;
        }
        return variants.length - 1;
    }

    int add(int current, int variant, int quantity) {
        if (quantity < 1) throw new IllegalArgumentException("请输入要增加的个数");
        long next = current + (long) gains[variant] * quantity;
        if (next > Integer.MAX_VALUE) throw new IllegalArgumentException("点数超出范围，请减少个数");
        return (int) next;
    }

    /** The ZIP and the restricted link return different views of the same common bank. */
    static JSONObject bank(JSONObject data, boolean create) throws JSONException {
        JSONObject node = data;
        for (String field : new String[]{"exvius_unit_points", "banks", "0"}) {
            if (!node.has(field)) {
                if (!create) return new JSONObject();
                node.put(field, new JSONObject());
            }
            node = node.getJSONObject(field);
        }
        return node;
    }

    void write(JSONObject campaign, int points) throws JSONException {
        JSONObject destination = bank(campaign, true);
        if (destination.opt(token) instanceof String) destination.put(token, Integer.toString(points));
        else destination.put(token, points);
    }
}
