package dev.fangda.lapiseditor;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static dev.fangda.lapiseditor.Catalog.*;

/** Immutable input, staged edits and a separate export. Never update a save in place. */
final class EditSession {
    static final String LAPIS = "lapis_free", GIL = "gil";
    static final class Row {
        final Entry entry;
        final String key;
        final int original, min, max;
        final int index;
        final boolean editable;

        Row(Entry entry, String key, int original, int min, int max, int index, boolean editable) {
            this.entry = entry;
            this.key = key;
            this.original = original;
            this.min = min;
            this.max = max;
            this.index = index;
            this.editable = editable && min <= max;
        }
    }

    final SaveArchive source;
    final String player;
    final int rank, paid;
    final boolean supportsMaterials;
    final List<Row> items = new ArrayList<>(), equipment = new ArrayList<>(), units = new ArrayList<>();
    final Map<String, Row> all = new LinkedHashMap<>();
    private final Map<String, Integer> changes = new LinkedHashMap<>();

    EditSession(Catalog catalog, SaveArchive source) throws JSONException, IOException {
        this.source = source;
        JSONObject data = source == null ? null : source.campaign();
        JSONObject wallet = data == null ? new JSONObject() : data.getJSONObject("currencies");
        player = data == null ? "" : data.getJSONObject("identity").optString("handle_name", "");
        rank = data == null ? 0 : data.getJSONObject("rank").optInt("level", 0);
        paid = number(wallet, "lapis_paid", 0);
        int free = number(wallet, LAPIS, data == null ? 0 : -1);
        if (free < 0) throw new IOException("找不到免费宝石余额");
        currency(LAPIS, "免费宝石", free, Math.max(free, Integer.MAX_VALUE - paid));
        currency(GIL, "金币", number(wallet, GIL, 0), Integer.MAX_VALUE);

        Map<String, Integer> floor = new HashMap<>();
        Map<String, Integer> positions = new HashMap<>();
        Map<String, Integer> amounts = new HashMap<>();
        if (data != null) {
            JSONArray roster = data.getJSONArray("roster");
            for (int i = 0; i < roster.length(); i++) {
                JSONObject unit = roster.getJSONObject(i);
                String id = unit.getString("master_id");
                String instance = unit.getString("instance_id");
                String key = key(UNIT, instance);
                Entry meta = catalog.entries.get(key(UNIT, id));
                boolean known = meta != null;
                if (!known) meta = new Entry(UNIT, id, "未收录兵员", "", 0, null, "", "");
                int level = number(unit, "level", 1);
                Row row = new Row(meta, key, level, 1, meta.limit, i, known && level > 0
                        && level <= meta.limit && meta.limit > 1);
                if (instance.isEmpty() || all.put(key, row) != null) {
                    throw new IOException("兵员实例编号重复或缺失");
                }
                units.add(row);
                // Normal and shifted forms can share a copy. Different units cannot.
                Map<String, Integer> worn = loadout(unit, "");
                loadout(unit, "shift_").forEach((k, qty) -> worn.merge(k, qty, Math::max));
                worn.forEach((k, qty) -> floor.merge(k, qty, Math::addExact));
            }
            JSONObject bag = data.getJSONObject("inventory");
            JSONArray carry = array(bag, "carry_items");
            for (int i = 0; i < carry.length(); i++) {
                JSONObject it = carry.getJSONObject(i);
                floor.merge(key(ITEM, it.getString("item_id")), number(it, "count", 0), Math::addExact);
            }
            for (String group : new String[]{"items", "equipment"}) {
                JSONArray list = array(bag, group);
                for (int i = 0; i < list.length(); i++) {
                    JSONObject it = list.getJSONObject(i);
                    boolean gear = group.equals("equipment");
                    int kind = gear ? EQUIP : it.optInt("item_type", -1);
                    if (!gear && kind != ITEM && kind != TICKET && kind != MATERIA) continue;
                    String key = key(kind, it.getString("item_id"));
                    if (positions.put(key, i) != null) throw new IOException("同类物品编号重复，无法安全编辑：" + key);
                    amounts.put(key, number(it, "count", 0));
                }
            }
        }
        for (Entry e : catalog.entries.values()) {
            if (e.kind == UNIT) {
                if (source == null) units.add(new Row(e, key(UNIT, e.id), 0, 1, e.limit, -1, false));
                continue;
            }
            String key = key(e.kind, e.id);
            int min = floor.getOrDefault(key, 0);
            int count = amounts.getOrDefault(key, 0);
            // In old saves starter equipment is recorded only on the wearer.
            if (e.kind == EQUIP) count = Math.max(count, min);
            Row row = new Row(e, key, count, min, Math.max(count, e.limit),
                    positions.getOrDefault(key, -1), source != null);
            all.put(key, row);
            (e.kind == EQUIP ? equipment : items).add(row);
        }
        // A 9147 projection lacks this capability. Do not mistake an unreadable balance for zero.
        supportsMaterials = source != null && (!source.isLinked() || data.has("common_points"));
        JSONObject bank = !supportsMaterials ? new JSONObject()
                : source.isLinked() ? data.getJSONObject("common_points") : Enhancement.bank(data, false);
        for (Enhancement material : catalog.enhancements) {
            Entry entry = new Entry(material);
            Row row = new Row(entry, material.key(), number(bank, material.token, 0), 0,
                    entry.limit, -1, supportsMaterials);
            if (all.put(row.key, row) != null) throw new IOException("强化材料编号重复");
            items.add(row);
        }
        // Stable order while editing. Only the "held" filter responds to staged quantities.
        if (source != null) {
            items.sort((a, b) -> Boolean.compare(b.original > 0, a.original > 0));
            equipment.sort((a, b) -> Boolean.compare(b.original > 0, a.original > 0));
        }
    }

    private void currency(String field, String label, int amount, int cap) {
        Entry entry = new Entry(0, field, label, "", cap, null, "", "");
        all.put(field, new Row(entry, field, amount, 0, cap, -1, source != null));
    }

    private static int number(JSONObject row, String field, int fallback) throws IOException {
        if (!row.has(field)) return fallback;
        Object value = row.opt(field);
        if (value instanceof Integer || value instanceof Long || value instanceof String) {
            try {
                int result = Integer.parseInt(value.toString());
                if (result >= 0) return result;
            } catch (NumberFormatException ignored) { }
        }
        throw new IOException("无效数值：" + field);
    }

    private static JSONArray array(JSONObject owner, String field) throws JSONException {
        return owner.isNull(field) ? new JSONArray() : owner.getJSONArray(field);
    }

    private static Map<String, Integer> loadout(JSONObject unit, String prefix) throws JSONException {
        Map<String, Integer> counts = new HashMap<>();
        String field = prefix + "equipment";
        if (!unit.isNull(field)) {
            JSONObject gear = unit.getJSONObject(field);
            for (var keys = gear.keys(); keys.hasNext();) {
                String id = gear.optString((String) keys.next());
                if (!id.isEmpty() && !id.equals("0")) counts.merge(key(EQUIP, id), 1, Integer::sum);
            }
        }
        JSONArray slots = array(unit, prefix + "materia");
        for (int i = 0; i < slots.length(); i++) {
            String id = slots.optString(i);
            if (!id.isEmpty() && !id.equals("0")) counts.merge(key(MATERIA, id), 1, Integer::sum);
        }
        return counts;
    }

    int value(Row row) { return changes.getOrDefault(row.key, row.original); }
    boolean changed(Row row) { return changes.containsKey(row.key); }
    int size() { return changes.size(); }
    void clear() { changes.clear(); }
    void revert(Row row) { changes.remove(row.key); }
    List<Row> edited() {
        List<Row> result = new ArrayList<>();
        for (String key : changes.keySet()) result.add(all.get(key));
        return result;
    }

    void set(Row row, int value) {
        if (source == null || row == null || row != all.get(row.key) || !row.editable) {
            throw new IllegalArgumentException("此项只读");
        }
        if (value == row.original) {
            revert(row);
        } else if (value < row.min || value > row.max) {
            throw new IllegalArgumentException("请输入 " + row.min + " 到 " + row.max + " 之间的整数");
        } else {
            changes.put(row.key, value);
        }
    }

    String snapshot() { return new JSONObject(changes).toString(); }

    void restore(String serialized) throws JSONException {
        JSONObject previous = new JSONObject(serialized);
        for (var keys = previous.keys(); keys.hasNext();) {
            String key = (String) keys.next();
            set(all.get(key), previous.getInt(key));
        }
    }

    byte[] export() throws JSONException, IOException {
        if (source == null || size() == 0) throw new IOException("尚未修改存档");
        JSONObject data = source.campaign();
        JSONObject bag = data.getJSONObject("inventory");
        for (Row row : edited()) {
            Entry e = row.entry;
            int amount = value(row);
            if (e.kind == 0) {
                data.getJSONObject("currencies").put(row.key, amount);
            } else if (e.kind == ENHANCEMENT) {
                e.material.write(data, amount);
            } else if (e.kind == UNIT) {
                JSONObject unit = data.getJSONArray("roster").getJSONObject(row.index);
                unit.put("level", amount).put("exp", 0).put("total_exp", e.experience[amount]);
            } else {
                String field = e.kind == EQUIP ? "equipment" : "items";
                if (bag.isNull(field)) bag.put(field, new JSONArray());
                JSONArray list = bag.getJSONArray(field);
                if (row.index >= 0) {
                    list.getJSONObject(row.index).put("count", amount);
                } else {
                    JSONObject item = new JSONObject().put("item_id", Integer.parseInt(e.id)).put("count", amount);
                    if (e.kind != EQUIP) item.put("item_type", e.kind);
                    list.put(item);
                }
            }
        }
        return source.encodeCopy(data);
    }
}
