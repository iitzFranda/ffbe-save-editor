package dev.fangda.lapiseditor;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;
import org.json.JSONObject;

public final class EditorTest {
    static SaveArchive read(String name) throws Exception {
        return SaveArchive.read(new FileInputStream(name));
    }

    static void reject(EditSession s, String key, int amount) {
        try {
            s.set(s.all.get(key), amount);
            throw new AssertionError("Accepted " + key + " = " + amount);
        } catch (IllegalArgumentException expected) { }
    }

    public static void main(String[] args) throws Exception {
        Catalog c;
        try (ZipFile file = new ZipFile("../r54-catalog.zip")) {
            c = new Catalog(file.getInputStream(file.getEntry("catalog.tsv")),
                    file.getInputStream(file.getEntry("levels.tsv")));
            for (var entry : c.entries.values()) {
                assert entry.icon.isEmpty() || file.getEntry("icons/" + entry.icon + ".webp") != null;
            }
        }
        EditSession preview = new EditSession(c, null);
        assert preview.items.size() == 7657 + 14 && preview.equipment.size() == 4447 && preview.units.size() == 3937;
        assert c.enhancements.size() == 14;
        assert preview.items.stream().filter(r -> r.entry.search.contains("罐")).count() == 9;
        assert preview.items.stream().filter(r -> r.entry.material != null && r.entry.search.contains("罐")).count() == 7;
        assert preview.all.get("points/jWS57HG3").entry.matchRank("罐") < preview.all.get("20/105006400").entry.matchRank("罐");
        assert preview.all.get("points/XeRVw3s2").entry.matchRank("金属小仙人掌王")
                < preview.all.get("20/110001900").entry.matchRank("金属小仙人掌王");
        reject(preview, "points/jWS57HG3", 100);
        reject(preview, "20/101000100", 3);
        var fragment = c.entries.get("20/882000325");
        for (String query : new String[]{"萨菲罗斯", "赛菲罗斯", "ONYX WINGS", "８８２０００３２５"}) {
            assert fragment.search.contains(Catalog.normalize(query));
        }
        for (String invalid : new String[]{"Damaged.zip", "Duplicate.zip", "Resource.zip"}) {
            try {
                new EditSession(c, read(invalid));
                throw new AssertionError("Accepted " + invalid);
            } catch (IOException expected) { }
        }
        EditSession empty = new EditSession(c, read("Empty.zip"));
        empty.set(empty.all.get("20/101000100"), 9);
        empty.set(empty.all.get("21/301000200"), 2);
        EditSession filled = new EditSession(c, SaveArchive.read(new ByteArrayInputStream(empty.export())));
        assert filled.all.get("20/101000100").original == 9 && filled.all.get("21/301000200").original == 2;

        SaveArchive original = read("ExviusDemo.zip");
        testMaterials(c, original);
        EditSession s = new EditSession(c, original);
        assert s.units.size() == 4;
        assert s.all.get("21/302000100").original == 3;
        assert s.all.get("22/504010010").min == 1;
        reject(s, "21/302000100", 2);
        reject(s, "20/101000100", 2);
        reject(s, "20/101000100", 1000);
        reject(s, "22/504010010", 0);
        reject(s, "23/180", -1);
        reject(s, "10/10001", 31);
        reject(s, "10/10001", 0);
        reject(s, "10/10003", 121);
        reject(s, "lapis_free", Integer.MAX_VALUE);
        reject(s, "lapis_paid", 1);
        reject(s, "55/180", 99);
        s.set(s.all.get("10/10001"), 12);
        s.set(s.all.get("10/10001"), 2);
        assert s.size() == 0;
        s.set(s.all.get("10/10003"), 120);
        assert SaveArchive.read(new ByteArrayInputStream(s.export())).campaign().getJSONArray("roster")
                .getJSONObject(2).getInt("total_exp") == 70063057;
        s.revert(s.all.get("10/10003"));
        assert s.size() == 0;
        s.set(s.all.get("lapis_free"), 1000000);
        s.set(s.all.get("gil"), 888);
        s.set(s.all.get("20/101000100"), 65);
        s.set(s.all.get("23/180"), 23);
        s.set(s.all.get("22/504010010"), 2);
        s.set(s.all.get("20/250001100"), 4);
        s.set(s.all.get("21/406000100"), 0);
        s.set(s.all.get("21/302000100"), 4);
        s.set(s.all.get("10/10001"), 3);
        assert s.size() == 9;
        assert s.value(s.all.get("10/10004")) == 2;
        var projection = original.campaign();
        for (String key : new String[]{"version", "meta", "party", "progress"}) projection.remove(key);
        var linked = new EditSession(c, SaveArchive.linked(
                projection.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8), "当前存档"));
        linked.restore(s.snapshot());
        assert linked.size() == s.size();
        for (EditSession.Row r : s.edited()) assert linked.value(linked.all.get(r.key)) == s.value(r);
        try {
            linked.export();
            throw new AssertionError("A partial game view was exported as a full ZIP");
        } catch (IOException expected) { }
        Files.writeString(Path.of("changes.json"), linked.snapshot());
        EditSession replay = new EditSession(c, original);
        replay.restore(s.snapshot());
        assert replay.size() == 9;
        byte[] result = replay.export();
        Files.write(Path.of("Edited.zip"), result);
        EditSession reloaded = new EditSession(c, SaveArchive.read(new ByteArrayInputStream(result)));
        for (EditSession.Row r : s.edited()) assert reloaded.all.get(r.key).original == s.value(r);
        assert new EditSession(c, original).all.get("gil").original == 360000;
        s.clear();
        assert s.size() == 0;
        System.out.println("Catalogue, aliases, limits, duplicate instances, undo, restore and reimport OK.");
    }

    static void testMaterials(Catalog c, SaveArchive original) throws Exception {
        EditSession material = new EditSession(c, original);
        var lb = material.all.get("points/jWS57HG3");
        assert lb.editable && lb.original == 0 && lb.entry.kind == Catalog.ENHANCEMENT;
        assert material.items.contains(lb) && !material.units.contains(lb);
        var burst = lb.entry.material;
        assert burst.variant("罐") == 2;
        assert burst.variant("迷你爆破罐") == 0 && burst.variant("爆破罐") == 1;
        for (String term : new String[]{"国王爆破罐", "King Burst Pot", "９０５０００１０４", "LB"}) {
            assert lb.entry.search.contains(Catalog.normalize(term));
            assert burst.variant(term) == 2;
        }
        assert burst.add(91, 0, 1) == 191 && burst.add(91, 1, 1) == 3091;
        try {
            burst.add(50, 2, Integer.MAX_VALUE);
            throw new AssertionError("Overflow allowed");
        } catch (IllegalArgumentException expected) { }
        reject(material, "points/jWS57HG3", -1);
        reject(material, "points/unknown", 1);
        material.set(lb, burst.add(lb.original, 2, 20));
        assert material.value(lb) == 200000;
        material.revert(lb);
        assert material.size() == 0;
        StringBuilder rates = new StringBuilder();
        for (Enhancement type : c.enhancements) {
            var row = material.all.get(type.key());
            for (int i = 0; i < type.variants.length; i++) {
                var v = type.variants[i];
                assert type.variant(v.id) == i && type.variant(v.name) == i;
                assert row.entry.search.contains(Catalog.normalize(v.name));
                rates.append(type.token).append('\t').append(v.id).append('\t').append(type.gains[i]).append('\n');
            }
            material.set(row, type.add(0, type.variants.length - 1, row == lb ? 20 : 1));
        }
        assert material.size() == 14;
        Files.writeString(Path.of("material-rates.tsv"), rates);
        Files.writeString(Path.of("material-changes.json"), material.snapshot());
        Files.write(Path.of("Materials.zip"), material.export());
        EditSession again = new EditSession(c, read("Materials.zip"));
        for (var row : material.edited()) assert again.all.get(row.key).original == material.value(row);
        var projection = original.campaign();
        assert !projection.has("exvius_unit_points");
        EditSession old = new EditSession(c, SaveArchive.linked(projection.toString().getBytes("UTF-8"), "old"));
        assert !old.supportsMaterials;
        reject(old, lb.key, 42);
        old.set(old.all.get("gil"), 11);
        projection.put("common_points", new JSONObject().put("jWS57HG3", 173).put("LD4UJaf0", "49"));
        EditSession linked = new EditSession(c, SaveArchive.linked(projection.toString().getBytes("UTF-8"), "new"));
        assert linked.supportsMaterials;
        assert linked.all.get("points/LD4UJaf0").original == 49;
        linked.set(linked.all.get(lb.key), burst.add(linked.all.get(lb.key).original, 2, 20));
        assert linked.value(linked.all.get(lb.key)) == 200173;
        linked.restore(material.snapshot());
        assert linked.size() == 14;
        assert linked.units.stream().noneMatch(linked::changed);
        var populated = new EditSession(c, read("PointBanks.zip"));
        assert populated.all.get(lb.key).original == 321;
        populated.set(populated.all.get(lb.key), 0);
        Files.write(Path.of("Zeroed.zip"), populated.export());
    }
}
