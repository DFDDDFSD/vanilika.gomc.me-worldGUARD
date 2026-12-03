package ru.vanilika.world;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.IOException;
import java.util.*;

/** Команды редактора: //set, //copy, //paste, //undo ... и /ve <команда> */
public class EditCommands implements TabExecutor {

    public static final List<String> NAMES = List.of("wand", "pos1", "pos2", "sel", "size", "expand", "contract", "shift",
            "set", "replace", "walls", "faces", "sphere", "hsphere", "cyl", "hcyl", "stack", "move", "copy", "cut",
            "paste", "rotate", "flip", "undo", "redo", "clearclipboard", "count", "drain", "schem", "jumpto", "thru", "up");

    private final VanilikaWorld plugin;
    private final EditManager edit;
    private final Random rnd = new Random();

    public EditCommands(VanilikaWorld plugin) {
        this.plugin = plugin;
        this.edit = plugin.edit();
    }

    // ====================== вход ======================

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name;
        String[] a;
        if (command.getName().equalsIgnoreCase("ve")) {
            if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
                help(sender);
                return true;
            }
            name = args[0].toLowerCase(Locale.ROOT);
            a = Arrays.copyOfRange(args, 1, args.length);
        } else {
            name = command.getName().startsWith("/") ? command.getName().substring(1) : command.getName();
            name = name.toLowerCase(Locale.ROOT);
            a = args;
        }
        if (!NAMES.contains(name)) {
            plugin.msg(sender, "&cНеизвестная команда. &7/ve help");
            return true;
        }
        if (!(sender instanceof Player p)) {
            plugin.msg(sender, "&cЭту команду может использовать только игрок.");
            return true;
        }
        if (!p.hasPermission("vedit." + name)) {
            plugin.msg(p, "&cУ вас нет права &fvedit." + name);
            return true;
        }
        try {
            run(p, name, a);
        } catch (NumberFormatException e) {
            plugin.msg(p, "&cОжидалось число.");
        }
        return true;
    }

    private void help(CommandSender s) {
        plugin.msg(s, "&fКоманды редактора (пишите с // или /ve <команда>):");
        plugin.msg(s, "&7Выделение: &fwand, pos1, pos2, sel, size, expand, contract, shift");
        plugin.msg(s, "&7Изменение: &fset, replace, walls, faces, sphere, hsphere, cyl, hcyl, drain, count");
        plugin.msg(s, "&7Копирование: &fcopy, cut, paste, rotate, flip, stack, move, clearclipboard, schem");
        plugin.msg(s, "&7История: &fundo, redo   &7Движение: &fjumpto, thru, up");
    }

    // ====================== помощники ======================

    private Sel need(Player p) {
        Sel s = edit.sel(p);
        if (!s.complete()) {
            plugin.msg(p, "&cСначала выделите область: &f//wand &cили &f//pos1 &cи &f//pos2");
            return null;
        }
        if (!s.world.equals(p.getWorld().getName())) {
            plugin.msg(p, "&cВыделение находится в другом мире.");
            return null;
        }
        return s;
    }

    public void setPos(Player p, int which, int x, int y, int z) {
        Sel s = edit.sel(p);
        String w = p.getWorld().getName();
        if (s.world != null && !s.world.equals(w)) {
            s.p1 = null;
            s.p2 = null;
        }
        s.world = w;
        int[] pos = new int[]{x, y, z};
        if (which == 1) s.p1 = pos;
        else s.p2 = pos;
        String vol = s.complete() ? " &7(объём: &f" + s.box().volume() + "&7)" : "";
        plugin.msg(p, "&dТочка " + which + " &7— &f" + x + ", " + y + ", " + z + vol);
    }

    private int[] facing(Player p) {
        float pitch = p.getLocation().getPitch();
        if (pitch < -67) return new int[]{0, 1, 0};
        if (pitch > 67) return new int[]{0, -1, 0};
        float yaw = (p.getLocation().getYaw() % 360 + 360) % 360;
        if (yaw >= 315 || yaw < 45) return new int[]{0, 0, 1};
        if (yaw < 135) return new int[]{-1, 0, 0};
        if (yaw < 225) return new int[]{0, 0, -1};
        return new int[]{1, 0, 0};
    }

    private int[] dir(Player p, String s) {
        if (s == null || s.equalsIgnoreCase("me")) return facing(p);
        switch (s.toLowerCase(Locale.ROOT)) {
            case "n": case "north": return new int[]{0, 0, -1};
            case "s": case "south": return new int[]{0, 0, 1};
            case "e": case "east": return new int[]{1, 0, 0};
            case "w": case "west": return new int[]{-1, 0, 0};
            case "u": case "up": return new int[]{0, 1, 0};
            case "d": case "down": return new int[]{0, -1, 0};
            default: return null;
        }
    }

    private boolean inWorld(World w, int y) {
        return y >= w.getMinHeight() && y < w.getMaxHeight();
    }

    private Set<Material> mask(String s) {
        Set<Material> out = new HashSet<>();
        for (String part : BlockPattern.splitTop(s)) {
            BlockData d = BlockPattern.parseBlock(part);
            if (d == null) return null;
            out.add(d.getMaterial());
        }
        return out;
    }

    private BlockData air() {
        return Material.AIR.createBlockData();
    }

    private int limit(Player p) {
        if (p.hasPermission("vedit.limit.bypass")) return Integer.MAX_VALUE;
        return Perms.limit(p, "vedit.limit.blocks.", plugin.getConfig().getInt("limits.default-blocks", 50000));
    }

    // ====================== выполнение ======================

    private void run(Player p, String name, String[] a) {
        World w = p.getWorld();
        Location loc = p.getLocation();
        switch (name) {
            case "wand" -> {
                p.getInventory().addItem(plugin.wandItem());
                plugin.msg(p, "&aПалочка выдана: &fЛКМ по блоку — точка 1, ПКМ — точка 2.");
            }
            case "pos1" -> setPos(p, 1, loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
            case "pos2" -> setPos(p, 2, loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
            case "sel" -> {
                Sel s = edit.sel(p);
                s.world = null;
                s.p1 = null;
                s.p2 = null;
                plugin.msg(p, "&7Выделение снято.");
            }
            case "size" -> {
                Sel s = need(p);
                if (s == null) return;
                Box b = s.box();
                plugin.msg(p, "&dРазмер: &f" + (b.maxX() - b.minX() + 1) + " × " + (b.maxY() - b.minY() + 1) + " × "
                        + (b.maxZ() - b.minZ() + 1) + " &7(блоков: &f" + b.volume() + "&7)");
            }
            case "expand", "contract", "shift" -> resize(p, name, a);
            case "set" -> {
                if (a.length < 1) {
                    plugin.msg(p, "&cИспользование: //set <блок>");
                    return;
                }
                BlockPattern pat = BlockPattern.parse(a[0]);
                if (pat == null) {
                    plugin.msg(p, "&cНеизвестный блок: &f" + a[0]);
                    return;
                }
                Sel s = need(p);
                if (s == null) return;
                Box b = s.box();
                if (b.volume() > limit(p)) {
                    plugin.msg(p, "&cВыделение больше вашего лимита блоков.");
                    return;
                }
                List<Change> ch = new ArrayList<>();
                for (int y = b.minY(); y <= b.maxY(); y++)
                    for (int z = b.minZ(); z <= b.maxZ(); z++)
                        for (int x = b.minX(); x <= b.maxX(); x++) ch.add(new Change(x, y, z, pat.next(rnd)));
                edit.submit(p, w, ch, "Заполнение", EditManager.Kind.NORMAL);
            }
            case "replace" -> {
                if (a.length < 2) {
                    plugin.msg(p, "&cИспользование: //replace <что,что> <на что>");
                    return;
                }
                Set<Material> from = mask(a[0]);
                BlockPattern to = BlockPattern.parse(a[1]);
                if (from == null || to == null) {
                    plugin.msg(p, "&cНеизвестный блок в команде.");
                    return;
                }
                Sel s = need(p);
                if (s == null) return;
                Box b = s.box();
                if (b.volume() > limit(p) * 4L) {
                    plugin.msg(p, "&cВыделение слишком большое.");
                    return;
                }
                List<Change> ch = new ArrayList<>();
                for (int y = b.minY(); y <= b.maxY(); y++)
                    for (int z = b.minZ(); z <= b.maxZ(); z++)
                        for (int x = b.minX(); x <= b.maxX(); x++)
                            if (from.contains(w.getBlockAt(x, y, z).getType())) ch.add(new Change(x, y, z, to.next(rnd)));
                edit.submit(p, w, ch, "Замена", EditManager.Kind.NORMAL);
            }
            case "walls", "faces" -> {
                if (a.length < 1) {
                    plugin.msg(p, "&cИспользование: //" + name + " <блок>");
                    return;
                }
                BlockPattern pat = BlockPattern.parse(a[0]);
                if (pat == null) {
                    plugin.msg(p, "&cНеизвестный блок: &f" + a[0]);
                    return;
                }
                Sel s = need(p);
                if (s == null) return;
                Box b = s.box();
                boolean faces = name.equals("faces");
                List<Change> ch = new ArrayList<>();
                for (int y = b.minY(); y <= b.maxY(); y++)
                    for (int z = b.minZ(); z <= b.maxZ(); z++)
                        for (int x = b.minX(); x <= b.maxX(); x++) {
                            boolean wall = x == b.minX() || x == b.maxX() || z == b.minZ() || z == b.maxZ();
                            boolean cap = y == b.minY() || y == b.maxY();
                            if (wall || (faces && cap)) ch.add(new Change(x, y, z, pat.next(rnd)));
                        }
                edit.submit(p, w, ch, faces ? "Грани" : "Стены", EditManager.Kind.NORMAL);
            }
            case "sphere", "hsphere" -> {
                if (a.length < 2) {
                    plugin.msg(p, "&cИспользование: //" + name + " <блок> <радиус>");
                    return;
                }
                BlockPattern pat = BlockPattern.parse(a[0]);
                if (pat == null) {
                    plugin.msg(p, "&cНеизвестный блок: &f" + a[0]);
                    return;
                }
                int r = Integer.parseInt(a[1]);
                if (r < 1 || r > 200) {
                    plugin.msg(p, "&cРадиус от 1 до 200.");
                    return;
                }
                boolean hollow = name.equals("hsphere");
                List<Change> ch = new ArrayList<>();
                int cx = loc.getBlockX(), cy = loc.getBlockY(), cz = loc.getBlockZ();
                for (int dy = -r; dy <= r; dy++)
                    for (int dz = -r; dz <= r; dz++)
                        for (int dx = -r; dx <= r; dx++) {
                            double d = dx * dx + dy * dy + dz * dz;
                            if (d > r * r + 0.5) continue;
                            if (hollow && d <= (r - 1) * (r - 1) + 0.5) continue;
                            if (!inWorld(w, cy + dy)) continue;
                            ch.add(new Change(cx + dx, cy + dy, cz + dz, pat.next(rnd)));
                        }
                edit.submit(p, w, ch, hollow ? "Полая сфера" : "Сфера", EditManager.Kind.NORMAL);
            }
            case "cyl", "hcyl" -> {
                if (a.length < 2) {
                    plugin.msg(p, "&cИспользование: //" + name + " <блок> <радиус> [высота]");
                    return;
                }
                BlockPattern pat = BlockPattern.parse(a[0]);
                if (pat == null) {
                    plugin.msg(p, "&cНеизвестный блок: &f" + a[0]);
                    return;
                }
                int r = Integer.parseInt(a[1]);
                int h = a.length > 2 ? Integer.parseInt(a[2]) : 1;
                if (r < 1 || r > 200 || h < 1 || h > 320) {
                    plugin.msg(p, "&cРадиус от 1 до 200, высота от 1 до 320.");
                    return;
                }
                boolean hollow = name.equals("hcyl");
                List<Change> ch = new ArrayList<>();
                int cx = loc.getBlockX(), cy = loc.getBlockY(), cz = loc.getBlockZ();
                for (int dy = 0; dy < h; dy++)
                    for (int dz = -r; dz <= r; dz++)
                        for (int dx = -r; dx <= r; dx++) {
                            double d = dx * dx + dz * dz;
                            if (d > r * r + 0.5) continue;
                            if (hollow && d <= (r - 1) * (r - 1) + 0.5) continue;
                            if (!inWorld(w, cy + dy)) continue;
                            ch.add(new Change(cx + dx, cy + dy, cz + dz, pat.next(rnd)));
                        }
                edit.submit(p, w, ch, hollow ? "Полый цилиндр" : "Цилиндр", EditManager.Kind.NORMAL);
            }
            case "count" -> {
                if (a.length < 1) {
                    plugin.msg(p, "&cИспользование: //count <блок>");
                    return;
                }
                Set<Material> m = mask(a[0]);
                Sel s = need(p);
                if (m == null || s == null) {
                    if (m == null) plugin.msg(p, "&cНеизвестный блок.");
                    return;
                }
                Box b = s.box();
                long n = 0;
                for (int y = b.minY(); y <= b.maxY(); y++)
                    for (int z = b.minZ(); z <= b.maxZ(); z++)
                        for (int x = b.minX(); x <= b.maxX(); x++)
                            if (m.contains(w.getBlockAt(x, y, z).getType())) n++;
                plugin.msg(p, "&dНайдено блоков: &f" + n);
            }
            case "drain" -> {
                int r = a.length > 0 ? Integer.parseInt(a[0]) : 5;
                if (r < 1 || r > 100) {
                    plugin.msg(p, "&cРадиус от 1 до 100.");
                    return;
                }
                List<Change> ch = new ArrayList<>();
                int cx = loc.getBlockX(), cy = loc.getBlockY(), cz = loc.getBlockZ();
                for (int dy = -r; dy <= r; dy++)
                    for (int dz = -r; dz <= r; dz++)
                        for (int dx = -r; dx <= r; dx++) {
                            if (dx * dx + dy * dy + dz * dz > r * r) continue;
                            if (!inWorld(w, cy + dy)) continue;
                            Block b = w.getBlockAt(cx + dx, cy + dy, cz + dz);
                            Material t = b.getType();
                            if (t == Material.WATER || t == Material.LAVA) {
                                ch.add(new Change(b.getX(), b.getY(), b.getZ(), air()));
                            } else {
                                BlockData d = b.getBlockData();
                                if (d instanceof Waterlogged wl && wl.isWaterlogged()) {
                                    Waterlogged c = (Waterlogged) d.clone();
                                    c.setWaterlogged(false);
                                    ch.add(new Change(b.getX(), b.getY(), b.getZ(), c));
                                }
                            }
                        }
                edit.submit(p, w, ch, "Осушение", EditManager.Kind.NORMAL);
            }
            case "copy", "cut" -> {
                Sel s = need(p);
                if (s == null) return;
                Box b = s.box();
                if (b.volume() > limit(p)) {
                    plugin.msg(p, "&cВыделение больше вашего лимита блоков.");
                    return;
                }
                edit.setClip(p, Clipboard.copy(w, b, loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()));
                plugin.msg(p, "&aСкопировано блоков: &f" + b.volume());
                if (name.equals("cut")) {
                    List<Change> ch = new ArrayList<>();
                    for (int y = b.minY(); y <= b.maxY(); y++)
                        for (int z = b.minZ(); z <= b.maxZ(); z++)
                            for (int x = b.minX(); x <= b.maxX(); x++) ch.add(new Change(x, y, z, air()));
                    edit.submit(p, w, ch, "Вырезание", EditManager.Kind.NORMAL);
                }
            }
            case "paste" -> {
                Clipboard c = edit.clip(p);
                if (c == null) {
                    plugin.msg(p, "&cБуфер обмена пуст. Сначала //copy");
                    return;
                }
                boolean skipAir = a.length > 0 && a[0].equalsIgnoreCase("-a");
                int ox = loc.getBlockX() + c.offX, oy = loc.getBlockY() + c.offY, oz = loc.getBlockZ() + c.offZ;
                List<Change> ch = new ArrayList<>();
                for (int y = 0; y < c.sy; y++)
                    for (int z = 0; z < c.sz; z++)
                        for (int x = 0; x < c.sx; x++) {
                            BlockData d = c.data[c.idx(x, y, z)];
                            if (skipAir && d.getMaterial().isAir()) continue;
                            if (!inWorld(w, oy + y)) continue;
                            ch.add(new Change(ox + x, oy + y, oz + z, d.clone()));
                        }
                edit.submit(p, w, ch, "Вставка", EditManager.Kind.NORMAL);
            }
            case "rotate" -> {
                Clipboard c = edit.clip(p);
                if (c == null) {
                    plugin.msg(p, "&cБуфер обмена пуст.");
                    return;
                }
                int deg = a.length > 0 ? Integer.parseInt(a[0]) : 90;
                if (deg % 90 != 0) {
                    plugin.msg(p, "&cУгол должен быть кратен 90.");
                    return;
                }
                int times = ((deg / 90) % 4 + 4) % 4;
                for (int i = 0; i < times; i++) c.rotate90();
                plugin.msg(p, "&aБуфер повёрнут на &f" + deg + "°&a.");
            }
            case "flip" -> {
                Clipboard c = edit.clip(p);
                if (c == null) {
                    plugin.msg(p, "&cБуфер обмена пуст.");
                    return;
                }
                char axis;
                if (a.length > 0 && !a[0].equalsIgnoreCase("me")) {
                    axis = a[0].toLowerCase(Locale.ROOT).charAt(0);
                } else {
                    int[] f = facing(p);
                    axis = f[0] != 0 ? 'x' : f[2] != 0 ? 'z' : 'y';
                }
                if (axis != 'x' && axis != 'y' && axis != 'z') {
                    plugin.msg(p, "&cОсь: x, y или z.");
                    return;
                }
                c.flip(axis);
                plugin.msg(p, "&aБуфер отражён по оси &f" + axis + "&a.");
            }
            case "clearclipboard" -> {
                edit.setClip(p, null);
                plugin.msg(p, "&7Буфер обмена очищен.");
            }
            case "stack" -> stackOrMove(p, a, true);
            case "move" -> stackOrMove(p, a, false);
            case "undo" -> edit.undo(p, a.length > 0 ? Math.max(1, Integer.parseInt(a[0])) : 1);
            case "redo" -> edit.redo(p, a.length > 0 ? Math.max(1, Integer.parseInt(a[0])) : 1);
            case "schem" -> schem(p, a);
            case "jumpto" -> {
                Block t = p.getTargetBlockExact(300);
                if (t == null) {
                    plugin.msg(p, "&cВы ни на что не смотрите.");
                    return;
                }
                Location l = t.getLocation().add(0.5, 1, 0.5);
                l.setYaw(loc.getYaw());
                l.setPitch(loc.getPitch());
                p.teleport(l);
            }
            case "thru" -> thru(p);
            case "up" -> {
                int n = a.length > 0 ? Integer.parseInt(a[0]) : 1;
                if (n < 1 || n > 300) {
                    plugin.msg(p, "&cОт 1 до 300 блоков.");
                    return;
                }
                Location l = loc.clone().add(0, n, 0);
                if (l.getBlockY() >= w.getMaxHeight()) {
                    plugin.msg(p, "&cСлишком высоко.");
                    return;
                }
                Block under = l.clone().add(0, -1, 0).getBlock();
                if (under.getType().isAir()) under.setType(Material.GLASS, false);
                p.teleport(l);
            }
            default -> plugin.msg(p, "&cНеизвестная команда.");
        }
    }

    // ====================== выделение ======================

    private void resize(Player p, String name, String[] a) {
        Sel s = need(p);
        if (s == null) return;
        Box b = s.box();
        World w = p.getWorld();
        if (name.equals("expand") && a.length > 0 && a[0].equalsIgnoreCase("vert")) {
            s.set(new Box(b.minX(), w.getMinHeight(), b.minZ(), b.maxX(), w.getMaxHeight() - 1, b.maxZ()));
            plugin.msg(p, "&aВыделение расширено на всю высоту.");
            return;
        }
        if (a.length < 1) {
            plugin.msg(p, "&cИспользование: //" + name + " <число> [направление]");
            return;
        }
        int n = Integer.parseInt(a[0]);
        int[] d = dir(p, a.length > 1 ? a[1] : null);
        if (d == null) {
            plugin.msg(p, "&cНаправление: n, s, e, w, u, d или me.");
            return;
        }
        int x1 = b.minX(), y1 = b.minY(), z1 = b.minZ(), x2 = b.maxX(), y2 = b.maxY(), z2 = b.maxZ();
        switch (name) {
            case "expand" -> {
                if (d[0] < 0) x1 -= n; else if (d[0] > 0) x2 += n;
                if (d[1] < 0) y1 -= n; else if (d[1] > 0) y2 += n;
                if (d[2] < 0) z1 -= n; else if (d[2] > 0) z2 += n;
            }
            case "contract" -> {
                if (d[0] < 0) x1 += n; else if (d[0] > 0) x2 -= n;
                if (d[1] < 0) y1 += n; else if (d[1] > 0) y2 -= n;
                if (d[2] < 0) z1 += n; else if (d[2] > 0) z2 -= n;
            }
            default -> {
                x1 += d[0] * n; x2 += d[0] * n;
                y1 += d[1] * n; y2 += d[1] * n;
                z1 += d[2] * n; z2 += d[2] * n;
            }
        }
        if (x1 > x2 || y1 > y2 || z1 > z2) {
            plugin.msg(p, "&cВыделение не может стать пустым.");
            return;
        }
        Box nb = new Box(x1, y1, z1, x2, y2, z2);
        s.set(nb);
        plugin.msg(p, "&aГотово. Объём выделения: &f" + nb.volume());
    }

    // ====================== stack / move ======================

    private void stackOrMove(Player p, String[] a, boolean stack) {
        if (a.length < 1) {
            plugin.msg(p, "&cИспользование: //" + (stack ? "stack" : "move") + " <число> [направление]");
            return;
        }
        Sel s = need(p);
        if (s == null) return;
        int n = Integer.parseInt(a[0]);
        int[] d = dir(p, a.length > 1 ? a[1] : null);
        if (d == null || n < 1) {
            plugin.msg(p, "&cПроверьте число и направление (n, s, e, w, u, d, me).");
            return;
        }
        Box b = s.box();
        if (b.volume() * (stack ? n : 1) > limit(p)) {
            plugin.msg(p, "&cОперация больше вашего лимита блоков.");
            return;
        }
        World w = p.getWorld();
        int size = d[0] != 0 ? b.maxX() - b.minX() + 1 : d[1] != 0 ? b.maxY() - b.minY() + 1 : b.maxZ() - b.minZ() + 1;
        List<Change> base = new ArrayList<>();
        for (int y = b.minY(); y <= b.maxY(); y++)
            for (int z = b.minZ(); z <= b.maxZ(); z++)
                for (int x = b.minX(); x <= b.maxX(); x++) base.add(new Change(x, y, z, w.getBlockAt(x, y, z).getBlockData()));

        List<Change> ch = new ArrayList<>();
        if (stack) {
            for (int i = 1; i <= n; i++) {
                int ox = d[0] * size * i, oy = d[1] * size * i, oz = d[2] * size * i;
                for (Change c : base) {
                    if (!inWorld(w, c.y() + oy)) continue;
                    ch.add(new Change(c.x() + ox, c.y() + oy, c.z() + oz, c.data()));
                }
            }
        } else {
            for (Change c : base) ch.add(new Change(c.x(), c.y(), c.z(), air()));
            for (Change c : base) {
                int ny = c.y() + d[1] * n;
                if (!inWorld(w, ny)) continue;
                ch.add(new Change(c.x() + d[0] * n, ny, c.z() + d[2] * n, c.data()));
            }
            s.set(new Box(b.minX() + d[0] * n, b.minY() + d[1] * n, b.minZ() + d[2] * n,
                    b.maxX() + d[0] * n, b.maxY() + d[1] * n, b.maxZ() + d[2] * n));
        }
        edit.submit(p, w, ch, stack ? "Размножение" : "Перемещение", EditManager.Kind.NORMAL);
    }

    // ====================== схематики ======================

    private File schemFile(String name) {
        String safe = name.replaceAll("[^A-Za-z0-9_\\-]", "");
        return new File(new File(plugin.getDataFolder(), "schematics"), safe + ".vsch");
    }

    private void schem(Player p, String[] a) {
        if (a.length < 1) {
            plugin.msg(p, "&cИспользование: //schem <save|load|list|delete> [имя]");
            return;
        }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "list" -> {
                File[] files = new File(plugin.getDataFolder(), "schematics").listFiles((dir, n) -> n.endsWith(".vsch"));
                if (files == null || files.length == 0) {
                    plugin.msg(p, "&7Схематик нет.");
                    return;
                }
                List<String> names = new ArrayList<>();
                for (File f : files) names.add(f.getName().replace(".vsch", ""));
                Collections.sort(names);
                plugin.msg(p, "&dСхематики: &f" + String.join(", ", names));
            }
            case "save" -> {
                Clipboard c = edit.clip(p);
                if (c == null || a.length < 2) {
                    plugin.msg(p, c == null ? "&cБуфер обмена пуст. Сначала //copy" : "&cИспользование: //schem save <имя>");
                    return;
                }
                try {
                    SchematicIO.save(c, schemFile(a[1]));
                    plugin.msg(p, "&aСхематика сохранена: &f" + a[1]);
                } catch (IOException e) {
                    plugin.msg(p, "&cНе удалось сохранить: " + e.getMessage());
                }
            }
            case "load" -> {
                if (a.length < 2) {
                    plugin.msg(p, "&cИспользование: //schem load <имя>");
                    return;
                }
                File f = schemFile(a[1]);
                if (!f.exists()) {
                    plugin.msg(p, "&cТакой схематики нет.");
                    return;
                }
                try {
                    edit.setClip(p, SchematicIO.load(f));
                    plugin.msg(p, "&aСхематика загружена в буфер. Встаньте и пишите &f//paste");
                } catch (IOException | RuntimeException e) {
                    plugin.msg(p, "&cНе удалось загрузить: " + e.getMessage());
                }
            }
            case "delete" -> {
                if (a.length < 2) {
                    plugin.msg(p, "&cИспользование: //schem delete <имя>");
                    return;
                }
                File f = schemFile(a[1]);
                if (f.exists() && f.delete()) plugin.msg(p, "&7Схематика удалена.");
                else plugin.msg(p, "&cТакой схематики нет.");
            }
            default -> plugin.msg(p, "&cИспользование: //schem <save|load|list|delete> [имя]");
        }
    }

    // ====================== thru ======================

    private void thru(Player p) {
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        boolean seenSolid = false;
        for (int i = 1; i <= 40; i++) {
            Block b = eye.clone().add(dir.clone().multiply(i)).getBlock();
            boolean solid = b.getType().isSolid();
            if (!seenSolid) {
                if (solid) seenSolid = true;
                continue;
            }
            if (!solid && !b.getRelative(0, 1, 0).getType().isSolid()) {
                Block below = b.getRelative(0, -1, 0);
                Location l = (below.getType().isSolid() ? b : below).getLocation().add(0.5, 0, 0.5);
                if (!below.getType().isSolid() && !below.getRelative(0, -1, 0).getType().isSolid()) l = b.getLocation().add(0.5, 0, 0.5);
                l.setYaw(p.getLocation().getYaw());
                l.setPitch(p.getLocation().getPitch());
                p.teleport(l);
                return;
            }
        }
        plugin.msg(p, "&cПроход не найден.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (command.getName().equalsIgnoreCase("ve") && args.length == 1) {
            for (String n : NAMES) if (n.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(n);
            return out;
        }
        String name = command.getName().equalsIgnoreCase("ve") && args.length > 0 ? args[0].toLowerCase(Locale.ROOT)
                : command.getName().replace("/", "");
        int pos = command.getName().equalsIgnoreCase("ve") ? args.length - 1 : args.length;
        if (name.equals("schem") && pos == 1) {
            for (String s : List.of("save", "load", "list", "delete")) out.add(s);
        } else if ((name.equals("expand") || name.equals("contract") || name.equals("shift")
                || name.equals("stack") || name.equals("move")) && pos == 2) {
            out.addAll(List.of("n", "s", "e", "w", "u", "d", "me"));
        } else if (name.equals("flip") && pos == 1) {
            out.addAll(List.of("x", "y", "z", "me"));
        }
        return out;
    }
}
