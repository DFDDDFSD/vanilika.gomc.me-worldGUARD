package ru.vanilika.world;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Выделения, буфер обмена, история и пошаговое выполнение крупных правок */
public class EditManager {

    public enum Kind {NORMAL, UNDO, REDO}

    private record Undo(int x, int y, int z, BlockData old) {
    }

    private record Entry(String world, List<Undo> undos) {
    }

    private static class Task {
        final UUID owner;
        final World world;
        final List<Change> changes;
        final Kind kind;
        final String label;
        final List<Undo> inverse = new ArrayList<>();
        final long start = System.currentTimeMillis();
        int idx = 0;

        Task(UUID owner, World world, List<Change> changes, Kind kind, String label) {
            this.owner = owner;
            this.world = world;
            this.changes = changes;
            this.kind = kind;
            this.label = label;
        }
    }

    private final VanilikaWorld plugin;
    private final Map<UUID, Sel> sels = new HashMap<>();
    private final Map<UUID, Clipboard> clips = new HashMap<>();
    private final Map<UUID, Deque<Entry>> undoStacks = new HashMap<>();
    private final Map<UUID, Deque<Entry>> redoStacks = new HashMap<>();
    private final Deque<Task> queue = new ArrayDeque<>();

    public EditManager(VanilikaWorld plugin) {
        this.plugin = plugin;
    }

    public Sel sel(Player p) {
        return sels.computeIfAbsent(p.getUniqueId(), k -> new Sel());
    }

    public Clipboard clip(Player p) {
        return clips.get(p.getUniqueId());
    }

    public void setClip(Player p, Clipboard c) {
        if (c == null) clips.remove(p.getUniqueId());
        else clips.put(p.getUniqueId(), c);
    }

    // ---------- отправка правок ----------

    /** Проверка лимита и регионов, затем постановка в очередь. Возвращает false, если запрещено. */
    public boolean submit(Player p, World w, List<Change> changes, String label, Kind kind) {
        if (changes.isEmpty()) {
            plugin.msg(p, "&7Нечего менять.");
            return false;
        }
        if (kind == Kind.NORMAL && !p.hasPermission("vedit.limit.bypass")) {
            int limit = Perms.limit(p, "vedit.limit.blocks.", plugin.getConfig().getInt("limits.default-blocks", 50000));
            if (changes.size() > limit) {
                plugin.msg(p, "&cСлишком большая правка: &f" + changes.size() + " &cблоков. Ваш лимит: &f" + limit + "&c.");
                return false;
            }
        }
        Box b = Box.of(changes);
        Region foreign = plugin.regions().foreignRegion(p, w, b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ());
        if (foreign != null && kind == Kind.NORMAL) {
            plugin.msg(p, "&cВ области правки чужой регион: &f" + foreign.id + "&c. Вы не можете менять там блоки.");
            return false;
        }
        queue.add(new Task(p.getUniqueId(), w, changes, kind, label));
        if (changes.size() > plugin.getConfig().getInt("blocks-per-tick", 5000)) {
            plugin.msg(p, "&7Выполняю &f" + label + "&7: " + changes.size() + " блоков, это займёт немного времени...");
        }
        return true;
    }

    /** Вызывается каждый тик */
    public void tick() {
        int budget = Math.max(100, plugin.getConfig().getInt("blocks-per-tick", 5000));
        while (budget > 0 && !queue.isEmpty()) {
            Task t = queue.peek();
            while (budget > 0 && t.idx < t.changes.size()) {
                Change c = t.changes.get(t.idx++);
                Block b = t.world.getBlockAt(c.x(), c.y(), c.z());
                BlockData old = b.getBlockData();
                if (!old.equals(c.data())) {
                    t.inverse.add(new Undo(c.x(), c.y(), c.z(), old));
                    b.setBlockData(c.data(), false);
                }
                budget--;
            }
            if (t.idx >= t.changes.size()) {
                queue.poll();
                finish(t);
            }
        }
    }

    private void finish(Task t) {
        List<Undo> inv = t.inverse;
        Collections.reverse(inv);
        int max = Math.max(1, plugin.getConfig().getInt("history-size", 20));
        if (!inv.isEmpty()) {
            Entry e = new Entry(t.world.getName(), inv);
            if (t.kind == Kind.UNDO) push(redoStacks, t.owner, e, max);
            else {
                push(undoStacks, t.owner, e, max);
                if (t.kind == Kind.NORMAL) redoStacks.remove(t.owner);
            }
        }
        Player p = Bukkit.getPlayer(t.owner);
        if (p != null) {
            plugin.msg(p, "&a✔ " + t.label + ": изменено &f" + inv.size() + " &aблоков за &f"
                    + (System.currentTimeMillis() - t.start) + " &aмс.");
        }
    }

    private void push(Map<UUID, Deque<Entry>> map, UUID id, Entry e, int max) {
        Deque<Entry> d = map.computeIfAbsent(id, k -> new ArrayDeque<>());
        d.push(e);
        while (d.size() > max) d.removeLast();
    }

    // ---------- undo / redo ----------

    public void undo(Player p, int times) {
        run(p, times, undoStacks, Kind.UNDO, "Отмена");
    }

    public void redo(Player p, int times) {
        run(p, times, redoStacks, Kind.REDO, "Повтор");
    }

    private void run(Player p, int times, Map<UUID, Deque<Entry>> stacks, Kind kind, String label) {
        Deque<Entry> d = stacks.get(p.getUniqueId());
        if (d == null || d.isEmpty()) {
            plugin.msg(p, "&7Нечего " + (kind == Kind.UNDO ? "отменять" : "повторять") + ".");
            return;
        }
        for (int i = 0; i < times && !d.isEmpty(); i++) {
            Entry e = d.pop();
            World w = Bukkit.getWorld(e.world());
            if (w == null) continue;
            List<Change> ch = new ArrayList<>();
            for (Undo u : e.undos()) ch.add(new Change(u.x(), u.y(), u.z(), u.old()));
            submit(p, w, ch, label, kind);
        }
    }
}
