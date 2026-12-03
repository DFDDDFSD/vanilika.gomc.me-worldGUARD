package ru.vanilika.world;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/** Шаблон блоков: stone, oak_stairs[facing=north], 50%stone,50%andesite */
public class BlockPattern {

    private final List<BlockData> datas = new ArrayList<>();
    private final List<Double> weights = new ArrayList<>();
    private double total = 0;

    public static BlockData parseBlock(String s) {
        String t = s.trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty()) return null;
        try {
            return Bukkit.createBlockData(t.contains(":") ? t : "minecraft:" + t);
        } catch (IllegalArgumentException e) {
            Material m = Material.matchMaterial(t);
            if (m != null && m.isBlock()) return m.createBlockData();
            return null;
        }
    }

    /** Разделение по запятым, не считая запятые внутри [ ] */
    public static List<String> splitTop(String s) {
        List<String> out = new ArrayList<>();
        int depth = 0;
        StringBuilder cur = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c == '[') depth++;
            if (c == ']') depth--;
            if (c == ',' && depth == 0) {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString());
        return out;
    }

    public static BlockPattern parse(String s) {
        BlockPattern p = new BlockPattern();
        for (String part : splitTop(s)) {
            double w = 1;
            String b = part.trim();
            int pct = b.indexOf('%');
            if (pct > 0) {
                try {
                    w = Double.parseDouble(b.substring(0, pct));
                    b = b.substring(pct + 1);
                } catch (NumberFormatException e) {
                    return null;
                }
            }
            BlockData d = parseBlock(b);
            if (d == null) return null;
            p.datas.add(d);
            p.weights.add(w);
            p.total += w;
        }
        return p.datas.isEmpty() ? null : p;
    }

    public BlockData next(Random rnd) {
        if (datas.size() == 1) return datas.get(0);
        double roll = rnd.nextDouble() * total;
        double acc = 0;
        for (int i = 0; i < datas.size(); i++) {
            acc += weights.get(i);
            if (roll < acc) return datas.get(i);
        }
        return datas.get(datas.size() - 1);
    }
}
