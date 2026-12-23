package dev.fangda.lapiseditor;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;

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
        assert preview.items.size() == 7657 && preview.equipment.size() == 4447 && preview.units.size() == 3937;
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
}
