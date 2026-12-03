package ru.vanilika.world;

import org.bukkit.Bukkit;
import org.bukkit.block.data.BlockData;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Сохранение буфера обмена в файл .vsch (схематика Vanilika) */
public final class SchematicIO {

    private static final int MAGIC = 0x56534348; // VSCH

    private SchematicIO() {
    }

    public static void save(Clipboard c, File file) throws IOException {
        Map<String, Integer> palette = new HashMap<>();
        List<String> order = new ArrayList<>();
        int[] idx = new int[c.data.length];
        for (int i = 0; i < c.data.length; i++) {
            String s = c.data[i].getAsString();
            Integer id = palette.get(s);
            if (id == null) {
                id = order.size();
                palette.put(s, id);
                order.add(s);
            }
            idx[i] = id;
        }
        file.getParentFile().mkdirs();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(file.toPath())))) {
            out.writeInt(MAGIC);
            out.writeInt(c.sx);
            out.writeInt(c.sy);
            out.writeInt(c.sz);
            out.writeInt(c.offX);
            out.writeInt(c.offY);
            out.writeInt(c.offZ);
            out.writeInt(order.size());
            for (String s : order) out.writeUTF(s);
            for (int v : idx) out.writeInt(v);
        }
    }

    public static Clipboard load(File file) throws IOException {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(file.toPath())))) {
            if (in.readInt() != MAGIC) throw new IOException("Неверный формат файла");
            Clipboard c = new Clipboard();
            c.sx = in.readInt();
            c.sy = in.readInt();
            c.sz = in.readInt();
            c.offX = in.readInt();
            c.offY = in.readInt();
            c.offZ = in.readInt();
            int n = in.readInt();
            BlockData[] palette = new BlockData[n];
            for (int i = 0; i < n; i++) palette[i] = Bukkit.createBlockData(in.readUTF());
            c.data = new BlockData[c.sx * c.sy * c.sz];
            for (int i = 0; i < c.data.length; i++) c.data[i] = palette[in.readInt()].clone();
            return c;
        }
    }
}
